package dev.caraalink.web

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * One floating bar for everything the split can do, instead of a control strip on every pane.
 *
 * It folds itself away after a few seconds and leaves a small tab behind: on a head unit the
 * content is the point, and a permanent row of buttons steals a band of a screen that is already
 * short. Every action here also exists as a gesture (drag the divider) so nothing is only
 * reachable through the bar.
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
    private val handle = TextView(context)
    private val handler = Handler(Looper.getMainLooper())
    private val autoHide = Runnable { collapse() }
    private var expanded = false

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        elevation = dp(8).toFloat()

        pill.orientation = HORIZONTAL
        pill.gravity = Gravity.CENTER_VERTICAL
        pill.setPadding(dp(6), dp(5), dp(6), dp(5))
        pill.background = round(Color.parseColor("#E6101010"), dp(22).toFloat())

        val back = button("◀") { onBack() }
        // Long press for reload keeps the bar to one row of buttons; nothing else uses it.
        back.setOnLongClickListener { onReload(); arm(); true }
        badge.layoutParams = LayoutParams(dp(26), dp(26)).apply { setMargins(0, 0, dp(6), 0) }
        pill.addView(badge)
        pill.addView(back)
        pill.addView(button("⌨") { onKeyboard() })
        pill.addView(dividerLine())
        pill.addView(button("AA+") { onRatio(0.7f) })
        pill.addView(button("½") { onRatio(0.5f) })
        pill.addView(button("WEB+") { onRatio(0.3f) })
        pill.addView(button("⛶") { onFullWeb() })
        pill.addView(dividerLine())
        pill.addView(button("✕") { onClose() })

        handle.text = "▴"
        handle.textSize = 13f
        handle.setTextColor(Color.parseColor("#B9C6C4"))
        handle.gravity = Gravity.CENTER
        handle.isClickable = true
        handle.background = round(Color.parseColor("#99000000"), dp(10).toFloat())
        handle.setOnClickListener { if (expanded) collapse() else expand() }

        addView(pill, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        addView(handle, LayoutParams(dp(56), dp(22)))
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

    fun arm() {
        handler.removeCallbacks(autoHide)
        if (expanded) handler.postDelayed(autoHide, 5000)
    }

    fun expand() {
        expanded = true
        pill.visibility = VISIBLE
        handle.text = "▾"
        arm()
    }

    fun collapse() {
        expanded = false
        handler.removeCallbacks(autoHide)
        pill.visibility = GONE
        handle.text = "▴"
    }

    private fun button(label: String, onClick: () -> Unit): TextView = TextView(context).apply {
        text = label
        textSize = 14f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        isClickable = true
        setPadding(dp(6), 0, dp(6), 0)
        background = keyBackground()
        layoutParams = LayoutParams(dp(46), dp(40)).apply { setMargins(dp(2), 0, dp(2), 0) }
        setOnClickListener {
            onClick()
            arm()
        }
    }

    private fun dividerLine() = TextView(context).apply {
        text = ""
        background = round(Color.parseColor("#33FFFFFF"), dp(1).toFloat())
        layoutParams = LayoutParams(dp(1), dp(26)).apply { setMargins(dp(4), 0, dp(4), 0) }
    }

    private fun keyBackground(): StateListDrawable = StateListDrawable().apply {
        addState(
            intArrayOf(android.R.attr.state_pressed),
            round(Color.parseColor("#3F5B57"), dp(8).toFloat()),
        )
        addState(intArrayOf(), round(Color.parseColor("#1B2422"), dp(8).toFloat()))
    }

    private fun round(color: Int, radius: Float) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(color)
        cornerRadius = radius
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
