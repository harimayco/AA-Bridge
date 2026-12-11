package dev.caraalink.aa

import kotlin.math.abs

/**
 * The size the split leaves for Android Auto, in the head unit's own pixels.
 *
 * AA negotiates its video resolution once per handshake and then never changes it, so making AA
 * lay itself out for a narrower pane means tearing the session down and reconnecting. This object
 * is what the handshake reads to pick a resolution that matches the pane instead of the whole
 * screen, and what keeps a reconnect from firing on every pixel of a drag.
 */
object AaSplitTarget {

    @Volatile
    private var paneWidth = 0

    @Volatile
    private var paneHeight = 0

    @Volatile
    private var lastRequestedWidth = 0

    @Volatile
    private var lastRequestedHeight = 0

    @Volatile
    var reconnects: Int = 0
        private set

    /**
     * The orientation last negotiated for a split pane. Kept so the portrait/landscape choice can
     * have hysteresis: near the crossover ratio both shapes are almost equally wrong, and flipping
     * on every pixel around it would relayout Android Auto and reconnect for nothing.
     */
    @Volatile
    var lastPortraitLayout: Boolean? = null

    val active: Boolean get() = paneWidth > 0 && paneHeight > 0

    fun width(): Int = paneWidth

    fun height(): Int = paneHeight

    /** True only when the pane really moved, so a settle that changed nothing cannot loop. */
    fun shouldReconnect(width: Int, height: Int): Boolean {
        if (width < 1 || height < 1) return false
        if (abs(width - lastRequestedWidth) < 16 && abs(height - lastRequestedHeight) < 16) return false
        lastRequestedWidth = width
        lastRequestedHeight = height
        paneWidth = width
        paneHeight = height
        reconnects += 1
        return true
    }

    /** Back to a full-screen session: the next handshake must use the whole panel again. */
    fun clear() {
        if (paneWidth == 0 && paneHeight == 0) return
        paneWidth = 0
        paneHeight = 0
        // Forget the last request too, so reopening the same split reconnects instead of being
        // mistaken for "nothing changed".
        lastRequestedWidth = 0
        lastRequestedHeight = 0
    }
}
