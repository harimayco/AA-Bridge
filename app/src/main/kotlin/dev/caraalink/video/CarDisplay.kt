package dev.caraalink.video

import android.app.Presentation
import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.hardware.display.VirtualDisplayConfig
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import dev.caraalink.diagnostics.DiagnosticLogger
import android.view.MotionEvent
import android.view.Surface
import android.view.WindowManager

/**
 * Owns what the car sees. One private virtual display (never seen by DeX)
 * renders into the encoder's surface and shows Android Auto or a status screen.
 * All work happens on the main thread.
 */
class CarDisplay(
    private val context: Context,
    private val onOpenAa: () -> Unit,
) {
    enum class Mode { STATUS, AA }

    private val main = Handler(Looper.getMainLooper())
    private val logger = DiagnosticLogger(context, "car-display")
    private var carDisplay: VirtualDisplay? = null
    /** Refresh rate the current virtual display was created with, so a later fps change recreates it. */
    private var displayRefreshRate = 0
    private var presentation: Presentation? = null
    @Volatile var mode = Mode.STATUS
        private set
    /** Last status screen shown; stays put while Android Auto is on screen. */
    @Volatile var screen = CarScreen.STARTING
        private set
    private var touchDownAt = 0L

    /**
     * Point the car display at a (new) encoder surface of [w]x[h].
     *
     * The virtual display is created at the encoder's own frame rate (30 Hz for the usual
     * CarbitLink config) instead of the phone's default 60 Hz: Android Auto only sends 30 fps, so a
     * 60 Hz display made SurfaceFlinger composite -- and the encoder ingest -- twice as many frames
     * as ever changed, which is pure wasted work on a phone that is also decoding AA. Confirmed in
     * logs: mirror encoded counts reached 60 fps while AA delivered 30. The refresh-rate builder
     * API is Android 14+; older versions keep the default rate.
     */
    fun attach(surface: Surface, w: Int, h: Int, fps: Int = 30) = main.post {
        val dpi = (minOf(w, h) / 720f * 213).toInt().coerceIn(120, 320)
        val existing = carDisplay
        if (existing != null && displayRefreshRate == fps) {
            existing.resize(w, h, dpi)
            existing.surface = surface
        } else {
            existing?.release()
            val dm = context.getSystemService(DisplayManager::class.java)
            carDisplay = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val config = VirtualDisplayConfig.Builder("CarAALink", w, h, dpi)
                    .setSurface(surface)
                    .setFlags(0)
                    .setRequestedRefreshRate(fps.toFloat())
                    .build()
                dm.createVirtualDisplay(config)
            } else {
                @Suppress("DEPRECATION")
                dm.createVirtualDisplay("CarAALink", w, h, dpi, surface, 0)
            }
            displayRefreshRate = fps
            if (carDisplay == null) {
                logger.log("createVirtualDisplay returned null -- the car gets no picture")
            } else {
                logger.log("virtual display ${w}x$h refresh=${fps}Hz")
            }
        }
        showCurrent()
    }

    fun showStatus(screen: CarScreen) = main.post {
        this.screen = screen
        mode = Mode.STATUS
        showCurrent()
    }

    /**
     * Shows a live Android Auto session at [videoWidth]x[videoHeight] (the
     * resolution actually negotiated with the phone -- see
     * AaServiceDiscovery.configFromSettings()). [onSurface]/[onTouch] wire
     * the decoder and touch forwarding; the caller (CarSession) owns the
     * actual AaSessionProbe/AaVideoDecoder/AaAudioPlayer.
     */
    fun showAa(
        videoWidth: Int,
        videoHeight: Int,
        widthMargin: Int = 0,
        heightMargin: Int = 0,
        onSurface: (Surface?) -> Unit,
        onTouch: (pointers: List<Triple<Int, Int, Int>>, actionIndex: Int, action: Int) -> Unit,
    ) = main.post {
        aaVideoSize = videoWidth to videoHeight
        aaMargin = widthMargin to heightMargin
        aaOnSurface = onSurface
        aaOnTouch = onTouch
        mode = Mode.AA
        showCurrent()
    }

    private var aaVideoSize: Pair<Int, Int>? = null
    private var aaMargin: Pair<Int, Int> = 0 to 0
    private var aaOnSurface: ((Surface?) -> Unit)? = null
    private var aaOnTouch: ((pointers: List<Triple<Int, Int, Int>>, actionIndex: Int, action: Int) -> Unit)? = null

    /** Kept here, not in the presentation, so a rebuilt presentation reopens the same page. */
    private var webTarget: dev.caraalink.web.WebTarget? = null

    /** Opens the web pane beside AA. Does not rebuild the presentation, so AA keeps its surface. */
    fun openWeb(target: dev.caraalink.web.WebTarget) = main.post {
        webTarget = target
        val aa = presentation as? AaCarPresentation
        if (aa != null) aa.showWeb(target) else showCurrent()
        logger.log("web split: ${target.title}")
    }

    fun closeWeb() = main.post {
        webTarget = null
        (presentation as? AaCarPresentation)?.showWeb(null)
    }

    /**
     * A media key from the steering wheel. True when the web pane took it; false means Android Auto
     * should get it. Called on the main thread, and never blocks on the page.
     */
    fun webMediaKey(code: Int): Boolean =
        (presentation as? AaCarPresentation)?.webMediaKey(code) ?: false

    /** Reloads the pane, so a sign-in done on the phone shows up on the car's screen. */
    fun reloadWeb() = main.post { (presentation as? AaCarPresentation)?.reloadWeb() }

    /** The AA surface already on screen, for a reconnect that must not rebuild the presentation. */
    fun currentAaSurface(): android.view.Surface? =
        (presentation as? AaCarPresentation)?.aaSurface()

    fun updateAaVideo(width: Int, height: Int, widthMargin: Int, heightMargin: Int) {
        (presentation as? AaCarPresentation)?.updateAaVideo(width, height, widthMargin, heightMargin)
    }

    private fun showCurrent() {
        val display = carDisplay?.display ?: return
        presentation?.dismiss()
        presentation = try {
            when {
                mode == Mode.AA && aaVideoSize != null -> aaPresentation(display)
                else -> {
                    mode = Mode.STATUS
                    CarStatusPresentation(context, display, screen, onOpenAa)
                }
            }.also { it.show() }
        } catch (e: WindowManager.InvalidDisplayException) {
            logger.log("presentation failed: $e")
            null
        }
    }

    private fun aaPresentation(display: Display): Presentation {
        val (w, h) = aaVideoSize!!
        val (wm, hm) = aaMargin
        return AaCarPresentation(
            context, display, w, h, wm, hm,
            onSurface = { s -> aaOnSurface?.invoke(s) },
            onTouch = { pointers, actionIndex, action -> aaOnTouch?.invoke(pointers, actionIndex, action) },
            initialWeb = webTarget,
            onWebClosed = { webTarget = null },
            onRequestWeb = { target -> openWeb(target) },
        )
    }

    /** Car touch in car-display pixels, delivered to whatever is on screen. */
    fun touch(action: Int, x: Float, y: Float) = main.post {
        val view = presentation?.window?.decorView ?: return@post
        val now = SystemClock.uptimeMillis()
        if (action == MotionEvent.ACTION_DOWN) touchDownAt = now
        // dispatchTouchEvent wants coordinates in this view's own space. The decor view is not
        // always at (0,0) on the display -- a window inset shifts it -- and an offset that is
        // invisible on a 64dp button lands on the wrong row of a keyboard.
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        if (!loggedTouchGeometry) {
            loggedTouchGeometry = true
            logger.log(
                "touch geometry: decor=${view.width}x${view.height} " +
                    "at (${location[0]},${location[1]})",
            )
        }
        val ev = MotionEvent.obtain(
            touchDownAt,
            now,
            action,
            x - location[0],
            y - location[1],
            0,
        )
        view.dispatchTouchEvent(ev)
        ev.recycle()
    }

    private var loggedTouchGeometry = false

    /** Draws the current screen again, so a still picture still gives the encoder a fresh frame. */
    fun redraw() = main.post { presentation?.window?.decorView?.invalidate() }

    fun release() = main.post {
        webTarget = null
        presentation?.dismiss()
        presentation = null
        carDisplay?.release()
        carDisplay = null
        displayRefreshRate = 0
    }
}
