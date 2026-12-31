package dev.caraalink.link

import android.content.Context

import android.hardware.usb.UsbAccessory
import android.util.Log
import dev.caraalink.aa.AndroidAutoServer
import dev.caraalink.connection.ConnectionPhase
import dev.caraalink.connection.ConnectionStateHolder

import dev.caraalink.diagnostics.DiagnosticLogger
import dev.caraalink.usb.UsbAccessoryConnection
import dev.caraalink.video.CarDisplay
import dev.caraalink.video.CarScreen
import dev.caraalink.video.CarVideoEncoder
import org.json.JSONObject
import java.util.ArrayDeque

/**
 * One connection to the head unit: ADB transport, PXC control, mirror
 * control/data, H.264 encoder and what's on the car screen.
 */
class CarSession(
    private val context: Context,
    private val accessory: UsbAccessory?,
    /** Wireless sessions hand the running Android Auto session to the next car link instead of closing it. */
    private val keepAndroidAuto: Boolean = false,
    /** Accept the car over the phone's hotspot / a joined Wi-Fi network too, not just Wi-Fi Direct. */
    private val allowLanPeers: Boolean = false,
    private val onEnded: (String) -> Unit,
) : MirrorHost {

    private val logger = DiagnosticLogger(context, "car-session")
    private var transport: CarTransport? = null
    private var config: CaptureConfig? = null
    private var lastBitRate: Int = -1
    private var encoder: CarVideoEncoder? = null
    /** MM-Link alpha: the CarDisplay renders into this instead of the H.264 encoder. */
    private var mmlReader: android.media.ImageReader? = null
    private var mmlMode = false
    private var pxc: PxcChannel? = null
    private val features = CarFeatures(context)
    private val display = CarDisplay(context, onOpenAa = { openAndroidAuto() })
    private val mediaButtons = dev.caraalink.aa.AaMediaButtons(context, logger) { onMediaKey(it) }

    init {
        // A session always starts full-panel. A split target left over from the previous session
        // would otherwise be negotiated again -- portrait AA on a landscape panel, centred with bars.
        dev.caraalink.aa.AaSplitTarget.clear()
        // Steering-wheel buttons do not travel over CarbitLink (its link carries touch only); they
        // arrive over Bluetooth, if the phone is paired with the unit. One session for the whole
        // car session, released below so it never takes buttons from other apps while idle.
        if (dev.caraalink.settings.AppSettings.aaMediaButtons(context)) mediaButtons.start()
        // The YouTube / TV / Netflix / Vidio tiles in the dock are separate views in this same
        // process; this is the only route they have to the presentation on the car's screen.
        dev.caraalink.web.WebLauncherBus.attach(
            onOpen = { target -> display.openWeb(target) },
            onReload = { display.reloadWeb() },
        )
    }

    /** The driver left Android Auto on purpose; stay on Closed until they tap to reopen. */
    private fun closeAa() {
        aaWatchdog.removeCallbacksAndMessages(null)
        dev.caraalink.aa.AaSessionProbe.active?.stop()
        display.showStatus(CarScreen.CLOSED)
    }

    @Volatile private var released = false

    private val frameLock = Any()
    @Volatile private var dataStream: MirrorStream? = null
    private var codecConfig: ByteArray? = null
    private var configSent = false
    private val pullQueue = ArrayDeque<ByteArray>()
    private var framesSent = 0L
    private var framesEncoded = 0L
    private var frameRequests = 0L
    private var pendingRequests = 0
    private var waitingForKey = true

    fun start(): Boolean {
        val accessory = accessory ?: return false
        val conn = UsbAccessoryConnection.open(context, accessory) ?: run {
            logger.log("openAccessory() returned null")
            return false
        }
        logger.log("Opened accessory ${accessory.manufacturer}/${accessory.model}")
        ConnectionStateHolder.update {
            it.copy(phase = ConnectionPhase.ATTACHED, accessoryManufacturer = accessory.manufacturer,
                accessoryModel = accessory.model, lastError = null)
        }
        features.start()
        transport = if (accessory.manufacturer == QdTransport.MANUFACTURER) {
            QdTransport(conn, logger, this, ::onTransportClosed).also { it.start() }
        } else {
            AdbTransport(conn, logger, channels(), ::onTransportClosed).also { it.start() }
        }
        return true
    }

    /** The same channels over the car's Wi-Fi Direct TCP connections; the car shows up on its first CLIENT_INFO. */
    fun startWireless() {
        features.start()
        transport = SocketTransport(logger, channels(), ::onTransportClosed, allowLanPeers).also { it.start() }
    }

    /**
     * MM-Link alpha: no CarbitLink control channel asks for a configuration, so one is made up
     * (1024x600 landscape, the common Display Audio size). The display is rendered into an
     * ImageReader the RFB server pulls frames from; the AA/web/touch code above is unchanged.
     */
    fun startMml(width: Int, height: Int, fps: Int = 30, bitRateKbps: Int = 4000): android.media.ImageReader {
        mmlMode = true
        val reader = android.media.ImageReader.newInstance(width, height, android.graphics.PixelFormat.RGBA_8888, 2)
        mmlReader = reader
        onCaptureConfig(
            CaptureConfig(
                width = width, height = height, wantFps = fps, wantEncoder = 1,
                bitRate = bitRateKbps * 1000, orientation = 0, displayId = 0,
                supportExtendProtocol = 0, align = 1,
            ),
        )
        return reader
    }

    private fun channels(): (String) -> AdbTransport.StreamHandler? {
        val pxc = PxcChannel(logger, { info -> onClientInfo(info) }, features::replyBody).also { this.pxc = it }
        val ctrl = MirrorControlChannel(logger, this, context)
        val data = MirrorDataChannel(logger, this)
        return { service ->
            when (service) {
                "tcp:10922" -> pxc
                "tcp:10921" -> ctrl
                "tcp:10920" -> data
                else -> null
            }
        }
    }

    private fun onTransportClosed(reason: String) {
        Log.i(TAG, "transport closed: $reason")
        release()
        ConnectionStateHolder.update { it.copy(phase = ConnectionPhase.ERROR, lastError = reason) }
        onEnded(reason)
    }

    fun stop() {
        transport?.stop("stopped by user") ?: release()
    }

    private fun release() {
        released = true
        reconnectGeneration += 1
        main.removeCallbacks(reconnectStartRunnable)
        mediaButtons.release()
        aaWatchdog.removeCallbacksAndMessages(null)
        dev.caraalink.web.WebLauncherBus.detach()
        pollThread?.interrupt()
        pollThread = null
        AndroidAutoServer.cancelNeedsTap(context)
        ConnectionStateHolder.update { it.copy(aaNotResponding = false) }
        dev.caraalink.aa.AaReconnectBus.onVideoSettingsChanged = null
        dev.caraalink.aa.AaReconnectBus.onSplitSettled = null
        dev.caraalink.aa.AaSplitTarget.clear()
        // Closing an Android Auto connection mid-handshake wedges its server ("Already connected" later).
        // Final teardown is the one place that still closes at once; every other stop takes the
        // probe's handshake grace so a burst of restarts cannot abort it at 50 ms.
        if (!keepAndroidAuto) dev.caraalink.aa.AaSessionProbe.active?.stop(force = true)
        pendingSplitSettle?.let { main.removeCallbacks(it) }
        pendingSplitSettle = null
        pendingUiConfigFallback?.let { main.removeCallbacks(it) }
        pendingUiConfigFallback = null
        pendingUiConfigResolution = null
        aaDecoder?.stop()
        aaDecoder = null
        android.os.Handler(android.os.Looper.getMainLooper()).post { features.stop() }
        encoder?.release()
        encoder = null
        runCatching { mmlReader?.close() }
        mmlReader = null
        mmlMode = false
        display.release()
        synchronized(frameLock) { dataStream = null; pullQueue.clear() }
    }

    private fun onClientInfo(info: JSONObject) {
        logger.log("Head unit: ${info.optString("HUName")} screenType=${info.optInt("screenType")} " +
            "mirror=${info.optBoolean("supportScreenMirroring")} touch=${info.optBoolean("supportScreenTouch")}")
        ConnectionStateHolder.update {
            val attached = if (it.phase == ConnectionPhase.DISCONNECTED || it.phase == ConnectionPhase.ERROR) ConnectionPhase.ATTACHED else it.phase
            it.copy(carName = info.optString("carBrand").ifBlank { null }, phase = attached, lastError = null)
        }
    }

    // --- car home screen actions ---

    private var aaDecoder: dev.caraalink.aa.AaVideoDecoder? = null

    /**
     * True while the web pane owns the whole panel, so there is no Android Auto pane to shape.
     * Kept so the collapse is logged once instead of on every settle.
     */
    private var aaPaneHidden = false

    /** The one split settle currently counting down its quiet window; a new settle replaces it. */
    private var pendingSplitSettle: Runnable? = null

    /** Runtime UI-config update awaiting its ack; its timeout falls back to a reconnect. */
    private var pendingUiConfigFallback: Runnable? = null
    private var pendingUiConfigResolution: dev.caraalink.aa.AaServiceDiscovery.AaResolution? = null

    /** Current stuck-server poll interval; doubles per failed cycle (see [nextStuckPollDelayMs]). */
    private var stuckPollDelayMs = NOT_RESPONDING_RETRY_MS

    /**
     * Starts the real AA receiver (dev.caraalink.aa.AaSessionProbe -- the
     * old AaTlsReceiver above this comment used to be wired here, but it's
     * a dead end that never got past a raw TLS handshake; superseded) and
     * shows its decoded video + live touch on the car's own screen, at
     * whatever resolution Settings > Video actually negotiates. Audio plays
     * on the *phone's* speaker -- CarbitLink's own wire protocol doesn't
     * carry audio to the car at all yet (not implemented anywhere, mirroring
     * included), so that's a separate, later piece of work.
     */
    // `active` is null between an old probe stopping and the new one starting on the thread
    // below, so two calls could race through; this flag closes that gap.
    @Volatile private var openingAa = false

    private fun openAndroidAuto() {
        if (released) return
        if (dev.caraalink.aa.AaSessionProbe.active != null) {
            showAaSurface()
            return
        }
        synchronized(this) {
            if (openingAa) {
                logger.log("openAndroidAuto: already opening -- ignoring concurrent call")
                return
            }
            openingAa = true
        }
        // A retry keeps the restart steps up; Starting hid them while the server stayed stuck.
        if (!showingNotResponding()) display.showStatus(CarScreen.STARTING)
        logger.log("openAndroidAuto: checking 127.0.0.1:5277 before starting")
        Thread({
            if (!AndroidAutoServer.isRunning()) {
                logger.log("openAndroidAuto: server not listening -- waiting for the driver to start it")
                openingAa = false
                main.post {
                    if (released) return@post
                    display.showStatus(CarScreen.WAITING)
                    AndroidAutoServer.notifyNeedsTap(context)
                    startServerPoll(SERVER_POLL_MS)
                }
                return@Thread
            }
            // Gearhead tears down the previous session for ~2s after an exit; don't race it.
            Thread.sleep(2000)
            if (!mayAutoOpenAa(released, display.screen)) {
                logger.log("openAndroidAuto: unplugged or closed while starting -- not opening")
                openingAa = false
                return@Thread
            }
            logger.log("openAndroidAuto: starting AA session probe")
            val probe = dev.caraalink.aa.AaSessionProbe(context)
            probe.onEstablished = {
                AndroidAutoServer.cancelNeedsTap(context)
                // A split shape may be waiting on this handshake (the surface-null reconnect path
                // lands here); confirming it here is what stops the next settle re-triggering.
                dev.caraalink.aa.AaSplitTarget.pendingResolution()?.let {
                    dev.caraalink.aa.AaSplitTarget.confirmApplied(it)
                }
            }
            probe.onGaveUp = { main.post { onAaNotResponding() } }
            probe.onAnswered = {
                stuckPollDelayMs = NOT_RESPONDING_RETRY_MS
                ConnectionStateHolder.update { it.copy(aaNotResponding = false) }
                // Only now is there a session worth showing; before the server answers,
                // the surface would sit on "Starting" while retries silently fail.
                main.post {
                    if (!released && dev.caraalink.aa.AaSessionProbe.active === probe) showAaSurface()
                }
            }
            probe.start()
            openingAa = false
        }, "AA-server-check").start()
    }

    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    @Volatile private var pollThread: Thread? = null

    /**
     * Reconnect pacing, made cancellable. Each request bumps [reconnectGeneration]; the delayed
     * start and the gave-up retry carry the generation they were scheduled under and do nothing
     * once superseded. Before this they were anonymous postDelayed lambdas that could not be
     * cancelled, so two settles in quick succession started two probes -- the second killing the
     * first mid-handshake -- and an old probe's retry could tear down its replacement.
     */
    private var reconnectGeneration = 0
    private var reconnectStartGeneration = 0
    private var reconnectStartAttempt = 1
    private val reconnectStartRunnable = Runnable {
        if (!released && reconnectStartGeneration == reconnectGeneration) {
            startReconnectProbe(reconnectStartGeneration, reconnectStartAttempt)
        }
    }

    /**
     * Reconnects AA without touching what is on the car's screen.
     *
     * AA resolves its video size once per handshake, so a split resize needs a new session. The
     * full [openAndroidAuto] path is wrong for that: it shows the Starting page and rebuilds the
     * presentation, which takes the web pane with it and reloads the page. Here the presentation
     * stays, the AA surface is reused and only the decoder is replaced -- so the only thing that
     * changes is the picture inside the AA pane.
     */
    private fun reconnectAaKeepingDisplay(attempt: Int = 1) {
        val generation = ++reconnectGeneration
        reconnectStartGeneration = generation
        reconnectStartAttempt = attempt
        aaWatchdog.removeCallbacks(aaWatchdogTick)
        dev.caraalink.aa.AaSessionProbe.active?.stop()
        // The decoder deliberately survives: its last frame stays on screen through the
        // reconnect instead of a black gap (see attachFirstFrameDecoder for the size
        // guard on reuse). release()/onSurface(null) still stop it for real.
        // Gearhead holds the previous session for ~2s after it goes away (31 Dec alpha6
        // logs: starting at 0.8s into that window and retrying 5x in 8s left the server
        // deaf for minutes, while alpha3/4's patient 2.6s + 5s-timeout attempt simply
        // worked), so the proven wait stays -- with one silent retry (see
        // startReconnectProbe) for the cases where teardown runs long. A newer settle
        // supersedes this start (generation check in the runnable).
        main.removeCallbacks(reconnectStartRunnable)
        main.postDelayed(reconnectStartRunnable, RECONNECT_START_DELAY_MS)
    }

    /** The delayed half of [reconnectAaKeepingDisplay]: starts the probe for [generation]. */
    private fun startReconnectProbe(generation: Int, attempt: Int) {
        if (released || generation != reconnectGeneration) return
        val surface = display.currentAaSurface()
        if (surface == null) {
            // Nothing on screen to decode into yet; the normal open path is the right one. Its
            // onEstablished confirms any pending split shape.
            openAndroidAuto()
            return
        }
        val config = dev.caraalink.aa.AaServiceDiscovery.configFromSettings(context)
        display.updateAaVideo(
            config.resolution.width,
            config.resolution.height,
            config.widthMargin,
            config.heightMargin,
        )
        // Patient reconnect probe: full 5 s version wait, one silent retry. (Alpha5's
        // 1.2 s timeout x5 rapid-fire attempts are what wedged gearhead for minutes in
        // the 31 Dec alpha6 logs -- each aborted attempt is another unclean death for
        // a server that is still tearing the old session down.)
        val probe = dev.caraalink.aa.AaSessionProbe(
            context,
            dev.caraalink.aa.AaSessionProbe.Config(
                versionTimeoutMs = 5_000,
                silentRetries = 1,
                retryDelayMs = 1_000,
            ),
        )
        probe.onEstablished = {
            AndroidAutoServer.cancelNeedsTap(context)
            if (generation == reconnectGeneration) {
                dev.caraalink.aa.AaSplitTarget.confirmApplied(config.resolution)
            }
        }
        probe.onGaveUp = {
            main.post {
                if (released || generation != reconnectGeneration) return@post
                // Retry quietly. The full "not responding" page would dismiss the presentation
                // and take the web pane with it, which looks exactly like a hang.
                if (attempt < 4) {
                    logger.log("AA reconnect attempt $attempt gave up -- retrying")
                    main.postDelayed({
                        if (!released && generation == reconnectGeneration) {
                            reconnectAaKeepingDisplay(attempt + 1)
                        }
                    }, 2_500)
                } else {
                    logger.log("AA reconnect gave up after $attempt attempts")
                    // Forget the pending shape so the next settle can trigger a fresh reconnect
                    // instead of being told this size is already in effect.
                    dev.caraalink.aa.AaSplitTarget.abandonPending()
                    onAaNotResponding()
                }
            }
        }
        probe.onAnswered = { stuckPollDelayMs = NOT_RESPONDING_RETRY_MS }
        probe.start()
        // The decoder is created on the first frame rather than here. A probe attempt that then
        // fails would otherwise leave a codec holding the surface, and the next attempt's
        // configure() threw IllegalArgumentException straight into the main thread.
        attachFirstFrameDecoder(probe, surface, config.resolution.width, config.resolution.height)
        aaWatchdog.postDelayed(aaWatchdogTick, AA_WATCHDOG_CHECK_MS)
        logger.log(
            "AA reconnect probe started at ${config.resolution.width}x${config.resolution.height} " +
                "(attempt $attempt)",
        )
    }

    /**
     * Creates the decoder when the first frame actually arrives, and never lets a codec failure
     * reach the main thread.
     *
     * Creating it before the session is up left a codec holding the AA surface after a failed
     * probe, and the next attempt's `configure()` threw `IllegalArgumentException` on the main
     * thread -- that was the crash in 1.5.5. Both entry points go through here now.
     */
    private fun attachFirstFrameDecoder(
        probe: dev.caraalink.aa.AaSessionProbe?,
        surface: android.view.Surface,
        width: Int,
        height: Int,
    ) {
        probe?.attachVideoSink { ts, nal ->
            // A decoder retained across a reconnect keeps its last frame on screen until
            // the new stream's first keyframe replaces it -- but only at the same size;
            // a different negotiated resolution needs a fresh codec.
            val existing = aaDecoder
            if (existing != null && (existing.width != width || existing.height != height)) {
                logger.log("retained decoder ${existing.width}x${existing.height} != ${width}x$height -- recreating")
                existing.stop()
                aaDecoder = null
            }
            val current = aaDecoder
            if (current != null) {
                current.feed(ts, nal)
            } else {
                val fresh = dev.caraalink.aa.AaVideoDecoder(width, height)
                if (runCatching { fresh.start(surface) }.isFailure) {
                    logger.log("AA decoder could not attach to the surface -- dropping frames")
                } else {
                    aaDecoder = fresh
                    fresh.feed(ts, nal)
                }
            }
        }
    }

    private fun showingNotResponding() =
        display.mode == CarDisplay.Mode.STATUS && display.screen == CarScreen.NOT_RESPONDING

    /** Server listening but every handshake failed: tell the driver, keep retrying. */
    private fun onAaNotResponding() {
        if (!mayAutoOpenAa(released, display.screen)) return
        logger.log("AA handshake retries used up -- server not responding")
        // Showing it again rebuilds the screen, a flicker on every retry.
        if (!showingNotResponding()) display.showStatus(CarScreen.NOT_RESPONDING)
        ConnectionStateHolder.update { it.copy(aaNotResponding = true) }
        AndroidAutoServer.notifyNeedsTap(context, notResponding = true)
        // Back off instead of polling a deaf server every 5 s forever: 5 -> 10 -> 20 -> 40 -> 60 s.
        // A version answer resets the ladder ([stuckPollDelayMs] is restored in onAnswered).
        startServerPoll(stuckPollDelayMs)
        stuckPollDelayMs = nextStuckPollDelayMs(stuckPollDelayMs)
    }

    /** While the car waits on the server, check it off the main thread and reopen Android Auto once it's up. */
    private fun startServerPoll(intervalMs: Long) {
        if (released || pollThread?.isAlive == true) return
        pollThread = Thread({
            try {
                while (true) {
                    Thread.sleep(intervalMs)
                    val screen = display.screen
                    val waiting = screen == CarScreen.WAITING || screen == CarScreen.NOT_RESPONDING
                    if (display.mode != CarDisplay.Mode.STATUS || !waiting) return@Thread
                    if (AndroidAutoServer.shouldAutoOpen(screen, AndroidAutoServer.isRunning())) {
                        main.post {
                            if (!released && display.mode == CarDisplay.Mode.STATUS &&
                                AndroidAutoServer.shouldAutoOpen(display.screen, true)
                            ) reconnectAaKeepingDisplay()
                        }
                        return@Thread
                    }
                }
            } catch (_: InterruptedException) {
            }
        }, "AA-server-poll").also { it.isDaemon = true; it.start() }
    }

    /**
     * Auto-recovery for a frozen (not disconnected) AA session: the TCP
     * socket can stay open with no data ever arriving again (head unit
     * reboot on the AA side, a wedged gearhead service, etc.) without
     * throwing anything AaSessionProbe's own reconnect logic would catch --
     * that logic only fires on an actual socket/TLS error. This pings a
     * session whose video went quiet and, if [aaStalled] says it's dead while
     * the car is actually showing the AA screen, tears down and restarts the
     * whole session instead of leaving a dead picture up indefinitely.
     */
    private val aaWatchdog = android.os.Handler(android.os.Looper.getMainLooper())
    // Confirmed from a real log: when gearhead's own head-unit-server is
    // wedged/recovering, a fixed 10s stall timeout fires faster than it can
    // actually come back -- every restarted probe's FIRST attempt alone (TLS
    // handshake against an unresponsive peer) was eating most of that 10s,
    // so the watchdog kept killing and replacing the probe (always logging
    // "attempt 1/8", never getting to attempt 2) every ~10-15s for 42
    // straight seconds before one attempt happened to land. That's a worse,
    // self-inflicted version of "have to restart head unit server" -- back
    // off the stall threshold on each consecutive watchdog-triggered restart
    // instead of hammering it at the same fixed interval forever.
    private var watchdogRestartStreak = 0
    private var helpedMarked = false
    private var inactiveSince = 0L
    private var statsAt = Triple(0L, 0L, 0L)

    /** One line per watchdog tick so a drive log shows the rate at every stage. */
    private fun logStats() {
        val (req, sent, enc) = statsAt
        logger.log("stats 5s: requests=${frameRequests - req} sent=${framesSent - sent} encoded=${framesEncoded - enc} " +
            "queued=${pullQueue.size} pending=$pendingRequests | ${dev.caraalink.diagnostics.PerfStats.summary()}")
        statsAt = Triple(frameRequests, framesSent, framesEncoded)
    }

    private val aaWatchdogTick = object : Runnable {
        override fun run() {
            logStats()
            val probe = dev.caraalink.aa.AaSessionProbe.active
            if (!helpedMarked && display.mode == CarDisplay.Mode.AA && probe?.hasReceivedVideo == true) {
                helpedMarked = true
                dev.caraalink.settings.AppSettings.setSupportHelped(context)
            }
            if (display.mode == CarDisplay.Mode.AA) {
                if (probe == null) {
                    // Session ended on its own (AA's Exit sends SHUTDOWN_REQUEST); don't leave a frozen frame up.
                    logger.log("AA watchdog: session ended on its own -- showing Closed")
                    watchdogRestartStreak = 0
                    display.showStatus(CarScreen.CLOSED)
                } else {
                    val staleMs = System.currentTimeMillis() - probe.lastVideoFrameAt
                    if (probe.isConnectionActive) inactiveSince = 0L
                    if (probe.hasReceivedVideo && !probe.isConnectionActive) {
                        // The probe owns reconnect backoff, but if it lasts this long the server is gone:
                        // fall back to the Waiting flow instead of leaving the last frame frozen.
                        val now = System.currentTimeMillis()
                        if (inactiveSince == 0L) inactiveSince = now
                        if (lostServer(connectionActive = false, inactiveForMs = now - inactiveSince)) {
                            logger.log("AA watchdog: no connection for ${now - inactiveSince}ms -- server lost")
                            inactiveSince = 0L
                            probe.stop()
                            if (mayAutoOpenAa(released, display.screen)) openAndroidAuto()
                            return
                        }
                        aaWatchdog.postDelayed(this, AA_WATCHDOG_CHECK_MS)
                        return
                    }
                    if (!probe.hasReceivedVideo) {
                        val startupMs = staleMs
                        if (startupMs > AA_WATCHDOG_STARTUP_MS) {
                            // The server accepts but never answers ("goes deaf"); say so instead of a black screen.
                            logger.log("AA watchdog: no video after ${startupMs}ms startup grace -- not responding")
                            dev.caraalink.diagnostics.PerfStats.aaReconnects++
                            probe.stop()
                            onAaNotResponding()
                            return
                        }
                        aaWatchdog.postDelayed(this, AA_WATCHDOG_CHECK_MS)
                        return
                    }
                    val stallThreshold = (AA_WATCHDOG_STALL_MS * (1 shl watchdogRestartStreak.coerceAtMost(3)))
                        .coerceAtMost(AA_WATCHDOG_STALL_MAX_MS)
                    // Read before the ping goes out: its answer counts on the next tick.
                    val silentMs = System.currentTimeMillis() - probe.lastMessageAt
                    if (staleMs >= AA_WATCHDOG_CHECK_MS) probe.ping()
                    if (aaStalled(silentMs, staleMs, stallThreshold)) {
                        logger.log("AA watchdog: no video frame in ${staleMs}ms, silent for ${silentMs}ms (threshold ${stallThreshold}ms, " +
                            "streak $watchdogRestartStreak) -- restarting session")
                        dev.caraalink.diagnostics.PerfStats.aaReconnects++
                        watchdogRestartStreak++
                        probe.stop()
                        if (mayAutoOpenAa(released, display.screen)) openAndroidAuto()
                    } else if (staleMs < AA_WATCHDOG_CHECK_MS) {
                        // A frame actually arrived since the last tick -- the
                        // session is genuinely healthy again, not just early
                        // in its grace window. Reset the backoff.
                        watchdogRestartStreak = 0
                    }
                }
            }
            aaWatchdog.postDelayed(this, AA_WATCHDOG_CHECK_MS)
        }
    }

    /**
     * One queued settle: each new settle replaces the pending one, and only the last shape
     * standing for [SPLIT_SETTLE_DEBOUNCE_MS] reaches the reconnect decision. Bursts of
     * settles during a slow drag used to tear AA down repeatedly (31 Dec logs). The stuck
     * poll's success now enters through the same generation-guarded reconnect path instead
     * of opening AA directly, so exactly one reconnect is ever queued.
     */
    private fun scheduleSplitSettled(
        width: Int,
        height: Int,
        visible: Boolean,
        action: (Int, Int, Boolean) -> Unit,
    ) {
        pendingSplitSettle?.let { main.removeCallbacks(it) }
        val settle = Runnable {
            pendingSplitSettle = null
            if (!released) action(width, height, visible)
        }
        pendingSplitSettle = settle
        main.postDelayed(settle, SPLIT_SETTLE_DEBOUNCE_MS)
    }

    private fun showAaSurface() {
        aaWatchdog.removeCallbacks(aaWatchdogTick)
        aaWatchdog.postDelayed(aaWatchdogTick, AA_WATCHDOG_CHECK_MS)
        // No mid-session resolution/DPI renegotiation exists in AA (confirmed,
        // see roadmap.md) -- the only way to apply a changed video setting is
        // a full reconnect, so arm the bus SettingsActivity signals through.
        dev.caraalink.aa.AaReconnectBus.onVideoSettingsChanged = {
            logger.log("AA video settings changed -- reconnecting session")
            // A tick before the reopen would take the stopped session for an exit and stay on Closed.
            aaWatchdog.removeCallbacks(aaWatchdogTick)
            dev.caraalink.aa.AaSessionProbe.active?.stop()
            // A warm restart needs a moment for gearhead to tear down the old session.
            aaWatchdog.postDelayed({ if (mayAutoOpenAa(released, display.screen)) openAndroidAuto() }, 1500)
        }
        // The split settled on a new pane size, or was closed (0,0). AA cannot renegotiate its
        // resolution mid-session, so the session reconnects once per settled layout -- never per
        // drag frame, and never twice for the same size.
        val splitSettledNow: (Int, Int, Boolean) -> Unit = { width, height, visible ->
            if (width <= 0 || height <= 0) {
                if (dev.caraalink.aa.AaSplitTarget.active) {
                    dev.caraalink.aa.AaSplitTarget.clear()
                    aaPaneHidden = false
                    logger.log("split closed -- reconnecting AA at full panel")
                    reconnectAaKeepingDisplay()
                } else {
                    logger.log("split closed -- ignored (no active split target)")
                }
            } else if (!visible) {
                // The web page took the whole panel ("web full screen"), which leaves AA a single
                // pixel wide. Renegotiating for that is what broke the session: the log shows
                // "split settled 1x592 -> 720x1280", then EOF, then auto-reconnects that never came
                // back. A pane this small cannot show AA, so leave the running session alone.
                if (!aaPaneHidden) {
                    aaPaneHidden = true
                    logger.log("AA pane collapsed to ${width}x$height -- keeping the current session")
                }
            } else {
                aaPaneHidden = false
                val desired = dev.caraalink.aa.AaServiceDiscovery.resolutionForPane(context, width, height)
                val appliedBefore = dev.caraalink.aa.AaSplitTarget.pendingResolution()
                    ?: dev.caraalink.aa.AaSplitTarget.appliedResolution()
                val aspectBefore = if (dev.caraalink.aa.AaSplitTarget.pendingResolution() != null) {
                    dev.caraalink.aa.AaSplitTarget.pendingAspect()
                } else {
                    dev.caraalink.aa.AaSplitTarget.appliedAspect()
                }
                val aspectNow = width.toFloat() / height.coerceAtLeast(1)
                val driftPct = if (aspectBefore > 0f) {
                    kotlin.math.abs(aspectNow - aspectBefore) / aspectBefore * 100f
                } else {
                    0f
                }
                if (dev.caraalink.aa.AaSplitTarget.shouldApply(desired, width, height)) {
                    val probe = dev.caraalink.aa.AaSessionProbe.active
                    val margins = dev.caraalink.aa.AaServiceDiscovery.marginsForPane(context, desired, width, height)
                    val marginsChanged = probe != null &&
                        (margins.first != probe.currentWidthMargin || margins.second != probe.currentHeightMargin)
                    if (probe != null &&
                        probe.negotiatedResolution == desired && marginsChanged &&
                        probe.updateUiConfig(margins.first, margins.second)
                    ) {
                        // Same encoded size, new content rect: ask the phone to re-lay-out
                        // in place. No ack within UI_CONFIG_ACK_TIMEOUT_MS and the queued
                        // fallback below reconnects exactly as before.
                        pendingUiConfigResolution = desired
                        probe.onUiConfigAck = {
                            main.post {
                                pendingUiConfigFallback?.let { main.removeCallbacks(it) }
                                pendingUiConfigFallback = null
                                pendingUiConfigResolution?.let { dev.caraalink.aa.AaSplitTarget.confirmApplied(it) }
                                pendingUiConfigResolution = null
                                logger.log("UPDATE_UI_CONFIG acknowledged -- resize applied without reconnect")
                            }
                        }
                        pendingUiConfigFallback?.let { main.removeCallbacks(it) }
                        val fallback = Runnable {
                            pendingUiConfigFallback = null
                            pendingUiConfigResolution = null
                            if (!released) {
                                logger.log("split settled ${width}x$height -> UPDATE_UI_CONFIG unacknowledged -- reconnecting AA")
                                reconnectAaKeepingDisplay()
                            }
                        }
                        pendingUiConfigFallback = fallback
                        main.postDelayed(fallback, UI_CONFIG_ACK_TIMEOUT_MS)
                        logger.log(
                            "split settled ${width}x$height -> ${desired.width}x${desired.height} " +
                                "margins=${margins.first}x${margins.second} -- UPDATE_UI_CONFIG sent",
                        )
                    } else {
                        logger.log(
                            "split settled ${width}x$height -> ${desired.width}x${desired.height} " +
                                "-- reconnecting AA (#${dev.caraalink.aa.AaSplitTarget.reconnects})",
                        )
                        reconnectAaKeepingDisplay()
                    }
                } else {
                    // Logged so a missing reconnect can be told apart from a skipped one.
                    logger.log(
                        "split settled ${width}x$height -> ${desired.width}x${desired.height} " +
                            "decision=skip applied=$appliedBefore drift=${String.format("%.1f", driftPct)}%",
                    )
                }
            }
        }
        dev.caraalink.aa.AaReconnectBus.onSplitSettled = { w, h, v -> scheduleSplitSettled(w, h, v, splitSettledNow) }
        val config = dev.caraalink.aa.AaServiceDiscovery.configFromSettings(context)
        val fillMode = dev.caraalink.settings.AppSettings.aaFillMode(context)
        logger.log(
            "AA config: resolution=${config.resolution.width}x${config.resolution.height} " +
                "fps=${config.frameRate} density=${config.density} " +
                "widthMargin=${config.widthMargin} heightMargin=${config.heightMargin} " +
                "autoCrop=${dev.caraalink.settings.AppSettings.aaAutoCrop(context)} fillMode=$fillMode " +
                "carScreen=${dev.caraalink.link.CarScreenInfo.width}x${dev.caraalink.link.CarScreenInfo.height}",
        )
        // A restart dismisses the old presentation while staying in AA; only a real exit
        // (showStatus sets mode away from AA first) should stop the probe in onSurface(null).
        val myProbe = dev.caraalink.aa.AaSessionProbe.active
        display.showAa(
            videoWidth = config.resolution.width,
            videoHeight = config.resolution.height,
            widthMargin = config.widthMargin,
            heightMargin = config.heightMargin,
            onSurface = { surface ->
                if (surface != null) {
                    attachFirstFrameDecoder(
                        myProbe, surface, config.resolution.width, config.resolution.height,
                    )
                } else {
                    // End the session for real when leaving AA, not on a restart's teardown.
                    if (display.mode != dev.caraalink.video.CarDisplay.Mode.AA &&
                        dev.caraalink.aa.AaSessionProbe.active === myProbe
                    ) {
                        myProbe?.stop()
                    }
                    aaDecoder?.stop()
                    aaDecoder = null
                }
            },
            onTouch = { pointers, actionIndex, action ->
                dev.caraalink.aa.AaSessionProbe.active?.sendTouch(pointers, actionIndex, action)
            },
        )
    }

    // --- MirrorHost ---

    override fun onCaptureConfig(config: CaptureConfig) {
        val previous = this.config
        this.config = config
        CarScreenInfo.update(config.width, config.height)
        val fps = if (config.wantFps > 0) config.wantFps else 30
        // The car's own request, as CarbitLink sends it; the setting only covers a car that asks for none.
        val bitRate = if (config.bitRate > 0) config.bitRate else dev.caraalink.settings.AppSettings.videoBitrateKbps(context) * 1000
        // The dongle re-sends this CONFIG_CAPTURE control message on its own
        // periodically -- not just on an actual resolution/orientation change
        // -- confirmed from a real log: it showed up twice (~9s apart) during
        // a single unbroken AA session with nothing touched on either end.
        // Tearing down and reallocating the encoder/display on every one of
        // those stomped the surface AA's own video was actively streaming
        // into (BufferQueue abandoned, frames dropped), which is the visible
        // glitch/artifacting the owner reported -- and happened right before
        // that AA session died outright. Skip the rebuild when nothing the
        // encoder actually cares about changed.
        if (encoder != null && previous == config && bitRate == lastBitRate) {
            logger.log("CONFIG_CAPTURE repeated with no change -- not rebuilding encoder")
            return
        }
        lastBitRate = bitRate
        if (mmlMode) {
            val surface = mmlReader?.surface ?: return
            display.attach(surface, config.width, config.height, fps)
            if (!autoLaunchedAa) {
                autoLaunchedAa = true
                openAndroidAuto()
            }
            return
        }
        encoder?.release()
        val enc = CarVideoEncoder(config.encodeWidth, config.encodeHeight, fps, bitRate, ::onEncodedFrame, logger::log)
        try {
            enc.start()
        } catch (e: Exception) {
            logger.log("encoder start failed: $e")
            return
        }
        synchronized(frameLock) {
            codecConfig = null
            configSent = false
            pullQueue.clear()
        }
        encoder = enc
        display.attach(enc.inputSurface, config.encodeWidth, config.encodeHeight, fps)
        // First point the car display exists; once per session, since every CONFIG_CAPTURE lands here.
        if (!autoLaunchedAa) {
            autoLaunchedAa = true
            // Deliberately no support page here. Upstream put a donation page between the
            // driver and Android Auto on a seven-day timer, which is an interruption while
            // someone is sitting in a car waiting to drive. The ask still exists on the
            // phone, where it interrupts nothing.
            openAndroidAuto()
        }
    }

    @Volatile private var autoLaunchedAa = false

    override fun onStartVideo(): Boolean {
        encoder?.requestKeyFrame()
        return encoder != null
    }

    override fun onTouch(action: Int, x: Int, y: Int) {
        val c = config ?: return
        val w = encoder?.width ?: c.width
        val h = encoder?.height ?: c.height
        // Car coordinates are in its own screen size; the encoder/output may be a few pixels smaller.
        val fx = x * w.toFloat() / c.width
        val fy = y * h.toFloat() / c.height
        display.touch(action, fx, fy)
    }

    override fun onKey(key: Int) {
        logger.log("car key $key")
        if (key == MirrorControlChannel.KEY_HOME || key == MirrorControlChannel.KEY_BACK) closeAa()
    }

    /**
     * A key from the steering wheel, arriving over Bluetooth rather than over CarbitLink.
     *
     * The pane the driver is looking at wins: with the web panel open, Next has to move the video he
     * is watching, so it is tapped in the page itself. Otherwise the key goes to Android Auto, where
     * it reaches whichever music app is playing. Neither side can make this choice alone -- Android
     * Auto only knows about its own media, and the page only knows about itself.
     */
    private fun onMediaKey(code: Int) {
        if (display.webMediaKey(code)) {
            logger.log("media key $code -> web pane")
            return
        }
        val probe = dev.caraalink.aa.AaSessionProbe.active
        if (probe == null) {
            logger.log("media key $code ignored: no Android Auto session")
            return
        }
        logger.log("media key $code -> Android Auto")
        probe.sendKey(code)
    }

    override fun onDataStreamOpen(stream: MirrorStream) {
        synchronized(frameLock) {
            dataStream = stream
            configSent = false
            waitingForKey = true
            pendingRequests = 0
            pullQueue.clear()
        }
        logger.log("data stream open; encoded so far=$framesEncoded, requesting keyframe")
        ConnectionStateHolder.update { it.copy(phase = ConnectionPhase.STREAMING) }
        encoder?.requestKeyFrame()
        display.redraw()
    }

    override fun onDataStreamClosed(stream: MirrorStream) {
        synchronized(frameLock) { if (dataStream === stream) dataStream = null }
        logger.log("data stream closed; requests=$frameRequests sent=$framesSent encoded=$framesEncoded")
    }

    override fun onFrameRequested(stream: MirrorStream) {
        frameRequests++
        if (frameRequests <= 3 || frameRequests % 100 == 0L) logger.log("frame request #$frameRequests (queued=${pullQueue.size})")
        synchronized(frameLock) {
            // CarbitLink waits up to 200 ms for the encoder instead of answering "none",
            // so hold the request and answer when the next frame lands.
            val next = pullQueue.poll()
            if (next == null) {
                pendingRequests++
                scheduleStarvationCheck(stream)
                return
            }
            sendFrameLocked(stream, next)
        }
    }

    private val watchdog = android.os.Handler(android.os.Looper.getMainLooper())

    /** If the encoder stalls, answer with an empty frame as CarbitLink does; replaying an old one jumps the picture back. */
    private fun scheduleStarvationCheck(stream: MirrorStream) {
        val sentBefore = framesSent
        watchdog.postDelayed({
            synchronized(frameLock) {
                // Anything sent since this request means the encoder is alive and the request will be answered.
                if (framesSent == sentBefore && pendingRequests > 0 && dataStream === stream) {
                    pendingRequests--
                    stream.write(MirrorDataChannel.NO_FRAME)
                    // A still screen gives the encoder nothing, so a waiting car never got a keyframe.
                    display.redraw()
                }
            }
        }, ENCODER_STALL_MS)
    }

    /** Caller holds [frameLock]. Codec config always precedes the first frame. */
    private fun sendFrameLocked(stream: MirrorStream, frame: ByteArray) {
        val cfg = codecConfig
        if (!configSent && cfg != null) {
            stream.write(MirrorDataChannel.frame(cfg) + MirrorDataChannel.frame(frame))
            configSent = true
        } else {
            stream.write(MirrorDataChannel.frame(frame))
        }
        framesSent++
        if (framesSent <= 3 || framesSent % 300 == 0L) logger.log("frame sent #$framesSent (${frame.size} bytes)")
    }

    private fun onEncodedFrame(data: ByteArray, isConfig: Boolean, isKey: Boolean) {
        framesEncoded++
        if (!isConfig) dev.caraalink.diagnostics.PerfStats.recordMirrorFrame(data.size)
        if (framesEncoded <= 2) logger.log("encoder output #$framesEncoded config=$isConfig key=$isKey ${data.size} bytes")
        val pull = (config?.wantFps ?: 0) == 0
        synchronized(frameLock) {
            if (isConfig) {
                codecConfig = data
                configSent = false
                return
            }
            val stream = dataStream ?: return
            // The car's decoder needs to start on a keyframe, and to restart on one after a dropped frame.
            if (waitingForKey) {
                if (!isKey) {
                    dev.caraalink.diagnostics.PerfStats.mirrorFramesDropped++
                    encoder?.requestKeyFrame()
                    return
                }
                waitingForKey = false
            }
            if (pull) {
                if (pendingRequests > 0) {
                    pendingRequests--
                    sendFrameLocked(stream, data)
                    return
                }
                if (pullQueue.size >= MAX_PULL_QUEUE) {
                    // Every later P-frame references this dropped one, so hold them all until a keyframe.
                    if (!isKey) { waitingForKey = true; encoder?.requestKeyFrame(); return }
                    dev.caraalink.diagnostics.PerfStats.mirrorFramesDropped += pullQueue.size
                    pullQueue.clear()
                }
                pullQueue.add(data)
                return
            }
            if (stream.backlogAgeMs() > MAX_PUSH_LAG_MS) {
                if (!isKey) { waitingForKey = true; encoder?.requestKeyFrame(); return }
                stream.clearBacklog()
            }
            sendFrameLocked(stream, data)
        }
    }

    companion object {
        private const val TAG = "CarSession"
        private const val APPSTATUS_BACKGROUND = 0x20030
        private const val MAX_PULL_QUEUE = 2
        private const val ENCODER_STALL_MS = 200L
        /** A frame queued longer than this means the car fell behind: skip ahead to a fresh keyframe. */
        private const val MAX_PUSH_LAG_MS = 150L
        private const val AA_WATCHDOG_CHECK_MS = 5_000L
        private const val AA_WATCHDOG_STALL_MS = 10_000L
        private const val AA_WATCHDOG_STARTUP_MS = 60_000L
        private const val AA_WATCHDOG_STALL_MAX_MS = 60_000L
        private const val AA_VIDEO_STALL_MS = 90_000L
        private const val SERVER_POLL_MS = 2_000L
        private const val NOT_RESPONDING_RETRY_MS = 5_000L
        private const val STUCK_POLL_MAX_MS = 60_000L
        private const val SPLIT_SETTLE_DEBOUNCE_MS = 900L
        private const val RECONNECT_START_DELAY_MS = 2_600L
        private const val UI_CONFIG_ACK_TIMEOUT_MS = 1_500L

        /** Next stuck-server poll interval: double each time, capped. Pure, so it is testable. */
        internal fun nextStuckPollDelayMs(currentMs: Long): Long =
            (currentMs * 2).coerceAtMost(STUCK_POLL_MAX_MS)

        private const val LOST_SERVER_MS = 30_000L

        /** Automatic reopens (restarts, retries, polls) must not undo an unplug or a deliberate exit. */
        internal fun mayAutoOpenAa(released: Boolean, screen: CarScreen): Boolean =
            !released && screen != CarScreen.CLOSED && screen != CarScreen.SUPPORT

        /** A still screen is fine while Android Auto answers pings; its clock still redraws every minute. */
        internal fun aaStalled(silentMs: Long, videoStaleMs: Long, silentLimitMs: Long): Boolean =
            silentMs > silentLimitMs || videoStaleMs > AA_VIDEO_STALL_MS

        /** Reconnect backoff that long means Android Auto's server is gone, not just restarting. */
        internal fun lostServer(connectionActive: Boolean, inactiveForMs: Long): Boolean =
            !connectionActive && inactiveForMs >= LOST_SERVER_MS

        // AA's head unit server never answers again after a connection we close, so probe by bind, not connect.
        internal fun isListening(port: Int): Boolean = runCatching {
            java.net.ServerSocket(port, 1, java.net.InetAddress.getByName("127.0.0.1")).close()
            false
        }.getOrElse { it is java.net.BindException }
    }
}
