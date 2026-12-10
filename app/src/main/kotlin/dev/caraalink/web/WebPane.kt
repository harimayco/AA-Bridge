package dev.caraalink.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The car-side web pane: one WebView, a small strip of controls, and an optional keyboard.
 *
 * Lifetime is deliberately short. A WebView costs tens of megabytes and keeps a renderer
 * process alive whether or not it is drawing, so this is created when the pane opens and
 * destroyed when it closes -- there is no dormant instance sitting in the background.
 */
@SuppressLint("SetJavaScriptEnabled")
class WebPane(
    context: Context,
    val target: WebTarget,
    private val onClose: () -> Unit,
) : FrameLayout(context) {

    private val web = WebView(context)
    private val logger = dev.caraalink.diagnostics.DiagnosticLogger(context, "web-pane")
    private var keyboard: CarKeyboard? = null

    init {
        setBackgroundColor(Color.BLACK)
        WebProfile.apply(web)
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val scheme = request.url.scheme?.lowercase()
                // Only the web. `intent:`, `market:`, `tel:` and friends would throw the user out
                // of the car screen into a phone app they cannot see while driving.
                if (scheme != "http" && scheme != "https") {
                    logger.log("blocked ${request.url}")
                    return true
                }
                return false
            }

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                TvIndex.serve(context, request.url)

            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                logger.log("render process gone (crashed=${detail?.didCrash()})")
                onClose()
                return true
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest) {
                request.deny()
            }
        }
        addView(web, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        addView(buildBar(), LayoutParams(MATCH_PARENT, dp(44), Gravity.BOTTOM))
        web.loadUrl(target.url)
        logger.log("open ${target.title} ${target.url}")
    }

    private fun buildBar(): View {
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#E6000000"))
            setPadding(dp(6), 0, dp(6), 0)
        }
        bar.addView(control("◀") { if (web.canGoBack()) web.goBack() }, weight(1f))
        bar.addView(control("⟳") { web.reload() }, weight(1f))
        bar.addView(control("⌨") { toggleKeyboard() }, weight(1f))
        bar.addView(
            TextView(context).apply {
                text = target.title
                setTextColor(Color.parseColor("#B9C6C4"))
                textSize = 13f
                gravity = Gravity.CENTER
            },
            weight(3f),
        )
        bar.addView(control("✕") { onClose() }, weight(1f))
        return bar
    }

    private fun control(label: String, onClick: () -> Unit): TextView = TextView(context).apply {
        text = label
        textSize = 17f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        isClickable = true
        setOnClickListener { onClick() }
    }

    private fun weight(w: Float) = LinearLayout.LayoutParams(0, MATCH_PARENT, w)

    /**
     * Shown on demand rather than kept around: it is five rows of views the AA pane would
     * otherwise have to keep measuring for the whole trip.
     */
    private fun toggleKeyboard() {
        val existing = keyboard
        if (existing != null) {
            removeView(existing)
            keyboard = null
            return
        }
        val kb = CarKeyboard(context) { code, meta -> sendKey(code, meta) }
        val lp = LayoutParams(MATCH_PARENT, dp(230), Gravity.BOTTOM).apply { bottomMargin = dp(44) }
        addView(kb, lp)
        keyboard = kb
        // Key events go to whatever the page has focused; without view focus the WebView drops them.
        web.requestFocus()
    }

    private fun sendKey(code: Int, metaState: Int) {
        val now = android.os.SystemClock.uptimeMillis()
        web.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, metaState))
        web.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0, metaState))
    }

    fun pause() {
        web.onPause()
    }

    fun resume() {
        web.onResume()
    }

    fun destroy() {
        logger.log("destroy ${target.title}")
        runCatching {
            (web.parent as? android.view.ViewGroup)?.removeView(web)
            web.stopLoading()
            web.destroy()
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
}
