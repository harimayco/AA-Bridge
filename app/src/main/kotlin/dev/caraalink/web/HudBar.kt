package dev.caraalink.web

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * One floating bar for everything the split can do, instead of a control strip on every pane.
 *
 * It stays on screen until the driver hides it. An earlier version folded itself away after five
 * seconds and left a small tab behind; on a head unit that reads as "there is no control at all",
 * which is exactly how it was reported. Predictability beats reclaiming a strip of a short screen.
 */
class HudBar(context: Context) : LinearLayout(context) {

    var onBack: () -> Unit = {}
    var onReload: () -> Unit = {}
    var onKeyboard: () -> Unit = {}
    var onRatio: (Float) -> Unit = {}
    var onFullWeb: () -> Unit = {}
    var onClose: () -> Unit = {}

    private val pill = LinearLayout(context)
    private val badge = ImageView(context)
    private val tab = TextView(context)
    private var expanded = false

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        elevation = dp(10).toFloat()

        pill.orientation = HORIZONTAL
        pill.gravity = Gravity.CENTER_VERTICAL
        pill.setPadding(dp(6), dp(5), dp(6), dp(5))
        pill.background = round(Color.parseColor("#EE0B0F0E"), dp(22).toFloat())

        val back = button("◀") { onBack() }
        // Long press for reload keeps the bar to one row of buttons; nothing else uses it.
        back.setOnLongClickListener { onReload(); true }
        badge.layoutParams = LayoutParams(dp(26), dp(26)).apply { setMargins(0, 0, dp(6), 0) }
        pill.addView(badge)
        pill.addView(back)
        pill.addView(button("⌨") { onKeyboard() })
        pill.addView(separator())
        pill.addView(button("AA+") { onRatio(0.7f) })
        pill.addView(button("½") { onRatio(0.5f) })
        pill.addView(button("WEB+") { onRatio(0.3f) })
        pill.addView(button("⛶") { onFullWeb() })
        pill.addView(separator())
        pill.addView(button("✕") { onClose() })

        tab.text = TAB_HIDDEN
        tab.textSize = 12f
        tab.setTextColor(Color.parseColor("#D8E4E1"))
        tab.gravity = Gravity.CENTER
        tab.isClickable = true
        tab.setPadding(dp(14), dp(2), dp(14), dp(2))
        tab.background = round(Color.parseColor("#CC0B0F0E"), dp(11).toFloat())
        tab.setOnClickListener { if (expanded) collapse() else expand() }

        addView(pill, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        addView(tab, LayoutParams(WRAP_CONTENT, dp(28)).apply { topMargin = dp(4) })
        visibility = GONE
    }

    /** Which site is open, shown as its own mark so the bar is never ambiguous. */
    fun setTarget(iconRes: Int) {
        badge.setImageResource(iconRes)
    }

    /** Called when a web pane opens (show) or closes (hide). */
    fun setAvailable(available: Boolean) {
        if (!available) {
            collapse()
            visibility = GONE
            return
        }
        visibility = VISIBLE
        expand()
    }

    fun expand() {
        expanded = true
        pill.visibility = VISIBLE
        // The word matters more than the caret: a chevron alone was not read as a control.
        tab.text = TAB_SHOWN
    }

    fun collapse() {
        expanded = false
        pill.visibility = GONE
        tab.text = TAB_HIDDEN
    }

    private fun button(label: String, onClick: () -> Unit): TextView = TextView(context).apply {
        text = label
        textSize = 14f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        isClickable = true
        setPadding(dp(6), 0, dp(6), 0)
        background = keyBackground()
        layoutParams = LayoutParams(dp(48), dp(42)).apply { setMargins(dp(2), 0, dp(2), 0) }
        setOnClickListener { onClick() }
    }

    private fun separator() = TextView(context).apply {
        text = ""
        background = round(Color.parseColor("#33FFFFFF"), dp(1).toFloat())
        layoutParams = LayoutParams(dp(1), dp(26)).apply { setMargins(dp(4), 0, dp(4), 0) }
    }

    private fun keyBackground(): StateListDrawable = StateListDrawable().apply {
        addState(
            intArrayOf(android.R.attr.state_pressed),
            round(Color.parseColor("#3F5B57"), dp(9).toFloat()),
        )
        addState(intArrayOf(), round(Color.parseColor("#22302C"), dp(9).toFloat()))
    }

    private fun round(color: Int, radius: Float) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(color)
        cornerRadius = radius
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object {
        const val TAB_SHOWN = "▾ hide"
        const val TAB_HIDDEN = "▴ controls"
    }
}
