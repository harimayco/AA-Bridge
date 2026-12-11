package dev.caraalink.aa

/**
 * The size the split leaves for Android Auto, in the head unit's own pixels.
 *
 * AA negotiates its video resolution once per handshake and then never changes it, so making AA
 * lay itself out for a narrower pane means tearing the session down and reconnecting. This object
 * is what the handshake reads to pick a resolution that matches the pane instead of the whole
 * screen, and what keeps a reconnect from firing when a drag changed nothing that matters.
 */
object AaSplitTarget {

    @Volatile
    private var paneWidth = 0

    @Volatile
    private var paneHeight = 0

    /**
     * The resolution last handed to Android Auto. Comparing resolutions rather than pixels is the
     * difference between "the pane got a little wider" and "AA has to restart": several different
     * widths all resolve to the same 720x1280, and reconnecting for those was six black screens a
     * minute while dragging.
     */
    @Volatile
    private var lastResolution: AaServiceDiscovery.AaResolution? = null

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

    /**
     * Records the pane and reports whether Android Auto's resolution would actually change.
     *
     * True only then, so a settle that resolves to the same resolution costs nothing.
     */
    fun shouldApply(
        resolution: AaServiceDiscovery.AaResolution,
        width: Int,
        height: Int,
    ): Boolean {
        paneWidth = width
        paneHeight = height
        if (resolution == lastResolution) return false
        lastResolution = resolution
        reconnects += 1
        return true
    }

    /** Back to a full-screen session: the next handshake must use the whole panel again. */
    fun clear() {
        paneWidth = 0
        paneHeight = 0
        lastResolution = null
        lastPortraitLayout = null
    }
}
