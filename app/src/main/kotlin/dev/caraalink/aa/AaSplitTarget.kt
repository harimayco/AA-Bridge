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
     *
     * This is only set once a handshake actually establishes (see [confirmApplied]). Marking it at
     * decision time meant one failed reconnect latched the new shape as "applied" and no later
     * settle ever tried again.
     */
    @Volatile
    private var lastResolution: AaServiceDiscovery.AaResolution? = null

    /** Shape last handed to Android Auto, so a resize can be judged against what it already has. */
    @Volatile
    private var lastAspect = 0f

    /** A reconnect that has been decided but has not established yet. */
    @Volatile
    private var pendingResolution: AaServiceDiscovery.AaResolution? = null

    @Volatile
    private var pendingAspect = 0f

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

    fun appliedResolution(): AaServiceDiscovery.AaResolution? = lastResolution

    fun appliedAspect(): Float = lastAspect

    fun pendingResolution(): AaServiceDiscovery.AaResolution? = pendingResolution

    fun pendingAspect(): Float = pendingAspect

    /**
     * Records the pane and reports whether Android Auto's resolution would actually change.
     *
     * True only then, so a settle that resolves to the same resolution costs nothing. A true here
     * only *reserves* the new shape as pending; it becomes the applied one in [confirmApplied]
     * when the handshake establishes, and [abandonPending] forgets it if every attempt fails.
     */
    @Synchronized
    fun shouldApply(
        resolution: AaServiceDiscovery.AaResolution,
        width: Int,
        height: Int,
    ): Boolean {
        val aspect = width.toFloat() / height.coerceAtLeast(1)
        // Judge against what is already in play: the pending reconnect if there is one, else the
        // last established shape. A second settle for the shape already being negotiated is a skip.
        val effectiveResolution = pendingResolution ?: lastResolution
        val effectiveAspect = if (pendingResolution != null) pendingAspect else lastAspect
        val classChanged = resolution != effectiveResolution
        // The margins that shape Android Auto to the pane are negotiated in the same handshake, so a
        // pane whose shape drifted far enough needs one reconnect to render at the new shape. Below
        // this threshold the picture is simply rescaled, and the bars are too small to matter.
        // 20% (was 8%): during a drag the pane aspect walks through many small drifts, and a
        // reconnect per 8% step was several black screens a minute (31 Dec logs). Same-class
        // drifts under this are rescaled live by the presentation instead.
        val drifted = effectiveAspect > 0f &&
            kotlin.math.abs(aspect - effectiveAspect) / effectiveAspect > ASPECT_DRIFT
        paneWidth = width
        paneHeight = height
        if (!classChanged && !drifted) return false
        pendingResolution = resolution
        pendingAspect = aspect
        reconnects += 1
        return true
    }

    /**
     * The handshake established at [resolution]: it becomes the applied shape. Uses the pane's
     * current aspect, which may have moved within the same resolution class while negotiating.
     * A stale confirmation (a newer pending shape has superseded this one) is ignored.
     */
    @Synchronized
    fun confirmApplied(resolution: AaServiceDiscovery.AaResolution) {
        if (pendingResolution != resolution) return
        lastResolution = resolution
        lastAspect = if (paneHeight > 0) paneWidth.toFloat() / paneHeight else pendingAspect
        pendingResolution = null
        pendingAspect = 0f
    }

    /**
     * Every reconnect attempt failed: forget the pending shape and the previously applied one, so
     * the next settle (any drag, reopen, or preset) is free to trigger a fresh reconnect instead
     * of being told this shape is already in effect. The pane dimensions stay recorded, so the
     * full open path still negotiates for the split.
     */
    @Synchronized
    fun abandonPending() {
        pendingResolution = null
        pendingAspect = 0f
        lastResolution = null
        lastAspect = 0f
    }

    /** Back to a full-screen session: the next handshake must use the whole panel again. */
    @Synchronized
    fun clear() {
        paneWidth = 0
        paneHeight = 0
        lastResolution = null
        lastAspect = 0f
        pendingResolution = null
        pendingAspect = 0f
        lastPortraitLayout = null
    }

    private const val ASPECT_DRIFT = 0.20f
}
