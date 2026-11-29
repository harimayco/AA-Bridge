package dev.caraalink.wireless

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import dev.caraalink.link.SocketTransport
import java.io.IOException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Finding the car when the phone is the access point.
 *
 * This is the one case where the car cannot be discovered the usual way. Android gives no
 * public API to list the clients of a hotspot (`WifiManager` has no such call; the ones that
 * exist are `@hide`), so "Nearby cars" is legitimately empty here. The car is a plain DHCP
 * client of ours, and the only thing left is to look for it on the network we hand out.
 *
 * So: ask mDNS first (cheap and exact -- CarbitLink advertises `_EasyConn._tcp` on its own
 * Wi-Fi transport), and if nothing answers, probe our own /24 for the two ports a phone-link
 * client listens on. Whatever answers gets CarbitLink's "connect back to me" hello
 * ([CarHello]): the phone cannot start the car's mirror protocol by itself, the car has to open
 * the three ports the session is already listening on.
 *
 * Every step logs real numbers (interface, address, host, port, timing), because the open
 * question -- does this head unit dial the gateway, answer a hello, or neither -- can only be
 * settled from a drive log.
 */
object HotspotDiscovery {

    /** CarbitLink's "respond and connect back" port, and the one a phone-link client listens on. */
    const val HELLO_PORT = CarHello.PORT

    /** The PXC control port: a head unit that runs the server side has this open too. */
    const val PXC_PORT = 10922

    /** Short on purpose: on a local /24 an open port answers in single-digit milliseconds. */
    const val CONNECT_TIMEOUT_MS = 350

    private const val SCAN_THREADS = 32
    private const val MDNS_TIMEOUT_MS = 5_000L
    private const val SCAN_BUDGET_MS = 20_000L

    /** An interface we hand addresses out on, and the address we hold on it. */
    data class LocalNetwork(val iface: String, val address: Inet4Address) {
        val host: String get() = address.hostAddress.orEmpty()
    }

    /**
     * Every private IPv4 address we hold on a real interface. Wi-Fi Direct, loopback and mobile
     * data are excluded: none of them is where a hotspot client would appear, and sweeping a
     * carrier network would be both useless and rude.
     */
    fun localNetworks(): List<LocalNetwork> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .filterNot { iface -> EXCLUDED_PREFIXES.any { prefix -> iface.name.startsWith(prefix) } }
            .flatMap { iface ->
                iface.inetAddresses.toList().filterIsInstance<Inet4Address>()
                    .filter { SocketTransport.isPrivateAddress(it) }
                    .map { LocalNetwork(iface.name, it) }
            }
    }.getOrDefault(emptyList())

    /** The address a hotspot client has to aim at; what the waiting screen shows the driver. */
    fun hotspotAddress(networks: List<LocalNetwork> = localNetworks()): String? = networks.firstOrNull()?.host

    /**
     * Every usable host in [address]'s own /24, minus our own address. A /24 window regardless
     * of the real prefix keeps the sweep bounded even where a /16 is handed out.
     */
    fun hostsToScan(address: Inet4Address): List<String> {
        val b = address.address
        val prefix = "${b[0].toInt() and 0xFF}.${b[1].toInt() and 0xFF}.${b[2].toInt() and 0xFF}"
        val own = b[3].toInt() and 0xFF
        return (1..254).filter { it != own }.map { "$prefix.$it" }
    }

    /** True if something accepts a TCP connection on [host]:[port] within [timeoutMs]. */
    fun isOpen(host: String, port: Int, timeoutMs: Int = CONNECT_TIMEOUT_MS): Boolean = try {
        Socket().use { it.connect(InetSocketAddress(host, port), timeoutMs) }
        true
    } catch (_: IOException) {
        false
    }

    /**
     * Sweeps [network] for a phone-link client, returning the first host that answered and the
     * port it answered on. Bounded: 254 hosts, two ports, [CONNECT_TIMEOUT_MS] each,
     * [SCAN_THREADS] at a time.
     */
    fun sweep(network: LocalNetwork, log: (String) -> Unit): Pair<String, Int>? {
        val started = System.currentTimeMillis()
        val hosts = hostsToScan(network.address)
        val pool = Executors.newFixedThreadPool(SCAN_THREADS) { r ->
            Thread(r, "hotspot-sweep").apply { isDaemon = true }
        }
        try {
            val tasks = hosts.map { host ->
                Callable<Pair<String, Int>?> {
                    // The hello port first: an answer there means the car is waiting to be asked.
                    when {
                        isOpen(host, HELLO_PORT) -> host to HELLO_PORT
                        isOpen(host, PXC_PORT) -> host to PXC_PORT
                        else -> null
                    }
                }
            }
            // Not every future finishes inside the budget, and a cancelled or failed one has no
            // result: only the ones that did are answers.
            val answers = pool.invokeAll(tasks, SCAN_BUDGET_MS, TimeUnit.MILLISECONDS)
                .mapNotNull { future -> runCatching { future.get() }.getOrNull() }
            val elapsed = System.currentTimeMillis() - started
            log(
                "hotspot sweep ${network.iface}/${network.host}: ${hosts.size} hosts, " +
                    "${answers.size} answered in ${elapsed}ms" +
                    if (answers.isEmpty()) " (nothing on $HELLO_PORT/$PXC_PORT)" else "",
            )
            return answers.firstOrNull()
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            return null
        } finally {
            pool.shutdownNow()
        }
    }

    /**
     * Full sequence for a hotspot session: mDNS, then the sweep, then CarbitLink's hello.
     * [cancelled] aborts once the session stopped. Returns the car's address once it has been
     * asked to connect back, or null.
     */
    fun findAndGreet(
        log: (String) -> Unit,
        mdnsLookup: (timeoutMs: Long) -> String?,
        networks: List<LocalNetwork> = localNetworks(),
        cancelled: () -> Boolean = { false },
    ): String? {
        if (networks.isEmpty()) {
            log("hotspot: no private IPv4 interface -- is the hotspot actually on?")
            return null
        }
        networks.forEach { log("hotspot: local ${it.iface} ${it.host}") }

        var target = if (cancelled()) null else mdnsLookup(MDNS_TIMEOUT_MS)
        if (target != null) log("hotspot: mDNS found the car at $target")

        if (target == null && !cancelled()) {
            for (network in networks) {
                target = sweep(network, log)?.first ?: continue
                break
            }
        }
        if (target == null) {
            log("hotspot: the car did not turn up -- leave its phone-link page open and try again")
            return null
        }
        if (!cancelled()) greet(target, networks.firstOrNull()?.address, log, cancelled)
        return target
    }

    /** Sends the "connect back to me" hello; the car then dials the ports the session listens on. */
    fun greet(car: String, local: Inet4Address?, log: (String) -> Unit, cancelled: () -> Boolean = { false }): Boolean {
        val answered = CarHello.send(car, local, CarHello.CARBITLINK_PACKAGE, cancelled = cancelled)
        log("hotspot: hello to $car answered=$answered")
        return answered
    }

    /**
     * Blocks up to [timeoutMs] looking for CarbitLink's `_EasyConn._tcp` advertisement, which is
     * how its own Wi-Fi transport finds the other side. Returns the first resolved address, or
     * null. Never throws: NSD is unreliable on some OEM ROMs, and this is only a shortcut.
     */
    fun mdnsLookup(context: Context, timeoutMs: Long, log: (String) -> Unit): String? {
        val nsd = context.getSystemService(NsdManager::class.java) ?: return null
        val found = CountDownLatch(1)
        val reported = AtomicBoolean(false)
        var host: String? = null

        fun finish(value: String?) = if (reported.compareAndSet(false, true)) {
            host = value
            found.countDown()
        } else Unit

        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = log("mDNS: looking for $serviceType")
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) =
                log("mDNS: start failed $errorCode").also { finish(null) }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onServiceLost(service: NsdServiceInfo) = Unit
            override fun onServiceFound(service: NsdServiceInfo) {
                @Suppress("DEPRECATION")
                nsd.resolveService(service, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(service: NsdServiceInfo, errorCode: Int) =
                        log("mDNS: resolve failed $errorCode")
                    override fun onServiceResolved(service: NsdServiceInfo) {
                        val address = service.host?.hostAddress ?: return
                        log("mDNS: '${service.serviceName}' at $address:${service.port}")
                        finish(address)
                    }
                })
            }
        }

        if (runCatching { nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }.isFailure) {
            log("mDNS: discovery unavailable")
            return null
        }
        runCatching { found.await(timeoutMs, TimeUnit.MILLISECONDS) }
        runCatching { nsd.stopServiceDiscovery(listener) }
        if (host == null) log("mDNS: no $SERVICE_TYPE within ${timeoutMs}ms")
        return host
    }

    private const val SERVICE_TYPE = "_EasyConn._tcp."

    /** Interfaces a car can never appear on: Wi-Fi Direct, loopback and mobile data. */
    private val EXCLUDED_PREFIXES = listOf("p2p", "lo", "rmnet", "dummy", "tun", "ccmni", "clat")
}
