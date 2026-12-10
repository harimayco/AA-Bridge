package dev.caraalink.web

import android.content.Context
import android.view.ViewGroup

/**
 * Left pane (Android Auto), a fixed divider, right pane (the web view).
 *
 * Hand-laid-out rather than a weighted `LinearLayout` on purpose. Dragging the divider changes
 * one float and asks for a single layout pass; a weighted LinearLayout re-measures both
 * children -- including the AA `TextureView` inside the left pane -- on every move event, which
 * is exactly the per-frame work that turns a video pane into a stuttering one.
 *
 * Children are positional and exactly three, so a slot can be swapped without the divider
 * changing index: 0 = AA pane, 1 = divider, 2 = web host.
 */
class SplitLayout(context: Context) : ViewGroup(context) {

    /** Share of the usable width given to the AA pane. */
    var fraction: Float = 0.55f
        set(value) {
            val clamped = value.coerceIn(MIN_FRACTION, MAX_FRACTION)
            if (clamped != field) {
                field = clamped
                requestLayout()
            }
        }

    var webVisible: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (childCount >= 3) {
                val v = if (value) VISIBLE else GONE
                getChildAt(1).visibility = v
                getChildAt(2).visibility = v
            }
            requestLayout()
        }

    private val dividerWidth: Int

    init {
        val density = resources.displayMetrics.density
        dividerWidth = (DIVIDER_DP * density).toInt().coerceAtLeast(1)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val aa = getChildAt(0)
        val divider = getChildAt(1)
        val web = getChildAt(2)
        if (webVisible && web != null) {
            val usable = (w - dividerWidth).coerceAtLeast(2)
            val aaW = (usable * fraction).toInt().coerceIn(1, usable - 1)
            val webW = usable - aaW
            aa.measure(exactly(aaW), exactly(h))
            divider?.measure(exactly(dividerWidth), exactly(h))
            web.measure(exactly(webW), exactly(h))
        } else {
            aa.measure(exactly(w), exactly(h))
            divider?.measure(exactly(0), exactly(h))
            web?.measure(exactly(0), exactly(h))
        }
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val h = b - t
        val aa = getChildAt(0)
        val divider = getChildAt(1)
        val web = getChildAt(2)
        if (webVisible && web != null) {
            val aaW = aa.measuredWidth
            aa.layout(0, 0, aaW, h)
            divider?.layout(aaW, 0, aaW + dividerWidth, h)
            val webX = aaW + dividerWidth
            web.layout(webX, 0, webX + web.measuredWidth, h)
        } else {
            aa.layout(0, 0, r - l, h)
            divider?.layout(0, 0, 0, 0)
            web?.layout(0, 0, 0, 0)
        }
    }

    private fun exactly(size: Int) =
        MeasureSpec.makeMeasureSpec(size.coerceAtLeast(0), MeasureSpec.EXACTLY)

    companion object {
        const val DIVIDER_DP = 14
        private const val MIN_FRACTION = 0.25f
        private const val MAX_FRACTION = 0.75f
    }
}
