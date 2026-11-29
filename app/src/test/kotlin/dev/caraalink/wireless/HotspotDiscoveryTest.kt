package dev.caraalink.wireless

import java.net.Inet4Address
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hotspot path cannot be fully tested without a car, but its bounded, pure parts can: which
 * hosts get swept, and which failures are reported as "nothing answered" versus "asked, waiting".
 */
class HotspotDiscoveryTest {

    private fun v4(text: String) = InetAddress.getByName(text) as Inet4Address

    @Test
    fun sweepsOnlyItsOwnSlash24AndNeverItself() {
        val hosts = HotspotDiscovery.hostsToScan(v4("192.168.43.1"))

        assertEquals(253, hosts.size)
        assertFalse("the phone's own address is not a candidate", "192.168.43.1" in hosts)
        assertTrue("192.168.43.2" in hosts)
        assertTrue("192.168.43.254" in hosts)
        assertFalse("192.168.44.2" in hosts)
        assertFalse("192.168.43.0" in hosts)
        assertFalse("192.168.43.255" in hosts)
    }

    @Test
    fun aDifferentLastOctetStillSweepsTheSameSlash24() {
        // Some OEM hotspots hand the phone a host address that is not .1 (e.g. Huawei .3).
        val hosts = HotspotDiscovery.hostsToScan(v4("172.20.10.3"))

        assertEquals(253, hosts.size)
        assertFalse("172.20.10.3" in hosts)
        assertTrue("172.20.10.1" in hosts)
        assertTrue("172.20.10.254" in hosts)
    }

    @Test
    fun nothingListeningMeansNoHostAnswered() {
        // Port 1 on a guaranteed-dead local address: the sweep must report absence, not throw.
        assertFalse(HotspotDiscovery.isOpen("127.0.0.1", 1, timeoutMs = 100))
        assertNull(HotspotDiscovery.hotspotAddress(emptyList()))
    }

    @Test
    fun anEmptyNetworkListIsReportedInsteadOfHanging() {
        var logged = ""
        val target = HotspotDiscovery.findAndGreet(
            log = { logged = it },
            mdnsLookup = { throw AssertionError("must not look up mDNS without an interface") },
            networks = emptyList(),
        )

        assertNull(target)
        // Matching on log prose is brittle; these two tokens are what the diagnostic has to name.
        assertTrue("log should name the missing interface: $logged", logged.contains("IPv4"))
        assertTrue("log should blame the hotspot: $logged", logged.contains("hotspot"))
    }

    @Test
    fun aCarFoundByMdnsIsGreetedWithoutSweeping() {
        val lines = mutableListOf<String>()
        val target = HotspotDiscovery.findAndGreet(
            log = { lines += it },
            // The sweep would take 20s; reaching it here means mDNS was ignored.
            mdnsLookup = { "192.168.43.99" },
            networks = listOf(HotspotDiscovery.LocalNetwork("wlan1", v4("192.168.43.1"))),
            cancelled = { false },
        )

        assertEquals("192.168.43.99", target)
        assertTrue("mDNS hit is logged", lines.any { it.contains("mDNS found the car") })
    }

    @Test
    fun stoppingCancelsDiscoveryImmediately() {
        val target = HotspotDiscovery.findAndGreet(
            log = { },
            mdnsLookup = { throw AssertionError("must not look up mDNS after the session stopped") },
            networks = listOf(HotspotDiscovery.LocalNetwork("wlan1", v4("192.168.43.1"))),
            cancelled = { true },
        )

        assertNull(target)
    }

    @Test
    fun hotspotStatusStartsIdleSoTheWaitingScreenShowsNoStaleFailure() {
        assertEquals(HotspotStatus.IDLE, dev.caraalink.connection.ConnectionSnapshot().hotspotStatus)
        assertNull(dev.caraalink.connection.ConnectionSnapshot().hotspotAddress)
    }
}
