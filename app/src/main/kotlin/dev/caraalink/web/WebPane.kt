package dev.caraalink.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.KeyEvent
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout

/**
 * The car-side web pane: one WebView, and a keyboard that appears when the page asks for text.
 *
 * Lifetime is deliberately short. A WebView costs tens of megabytes and keeps a renderer
 * process alive whether or not it is drawing, so this is created when the pane opens and
 * destroyed when it closes -- there is no dormant instance sitting in the background.
 *
 * Controls live in the HUD bar, not here, so there is exactly one place on screen that can change
 * the layout. This class exposes the actions the bar calls.
 */
@SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
class WebPane(
    context: Context,
    val target: WebTarget,
    private val onClose: () -> Unit,
) : FrameLayout(context) {

    private val web = WebView(context)
    private val logger = dev.caraalink.diagnostics.DiagnosticLogger(context, "web-pane")
    private var keyboard: CarKeyboard? = null

    /**
     * The only JavaScript bridge in the app, and it carries nothing: two void methods telling us
     * "an editable got focus" / "it lost focus". Inbound-only, no data, no return value, so a
     * hostile page cannot use it to reach anything -- the worst it can do is raise our keyboard.
     *
     * Without it the alternative is polling for focus every few hundred milliseconds, which is
     * exactly the kind of timer this project does not want running on a phone already decoding AA.
     */
    private inner class FocusSignal {
        @JavascriptInterface
        fun editable(focused: Boolean) {
            post { if (focused) showKeyboard() else hideKeyboard() }
        }
    }

    init {
        setBackgroundColor(Color.BLACK)
        WebProfile.apply(web)
        web.addJavascriptInterface(FocusSignal(), "AaBridgeHud")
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

            override fun onPageFinished(view: WebView, url: String) {
                installFocusWatcher()
            }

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
        web.loadUrl(target.url)
        logger.log("open ${target.title} ${target.url}")
    }

    /**
     * Kept as a document-level capture listener so it survives YouTube's in-page navigation
     * (it never leaves the document), and guarded so a page reload does not stack listeners.
     */
    private fun installFocusWatcher() {
        web.evaluateJavascript(
            """
            (function(){
              if (window.__aaBridgeFocus) return;
              window.__aaBridgeFocus = true;
              function isEditable(t){
                return !!t && (t.tagName === 'INPUT' || t.tagName === 'TEXTAREA' || t.isContentEditable === true);
              }
              document.addEventListener('focusin', function(e){
                try { AaBridgeHud.editable(isEditable(e.target)); } catch (x) {}
              }, true);
              document.addEventListener('focusout', function(){
                try { AaBridgeHud.editable(false); } catch (x) {}
              }, true);
            })();
            """.trimIndent(),
            null,
        )
    }

    fun goBack() {
        if (web.canGoBack()) web.goBack()
    }

    fun reload() {
        web.reload()
    }

    fun toggleKeyboard() {
        if (keyboard != null) {
            hideKeyboard()
            return
        }
        // The page may not have focus in the DOM yet; view focus is what lets key events land.
        web.requestFocus()
        showKeyboard()
    }

    private fun showKeyboard() {
        if (keyboard != null) return
        val kb = CarKeyboard(context) { code, meta -> sendKey(code, meta) }
        val height = minOf(dp(250), (height * 0.55f).toInt().coerceAtLeast(dp(140)))
        addView(
            kb,
            LayoutParams(MATCH_PARENT, height, Gravity.BOTTOM).apply { bottomMargin = dp(64) },
        )
        keyboard = kb
    }

    private fun hideKeyboard() {
        val kb = keyboard ?: return
        removeView(kb)
        keyboard = null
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
