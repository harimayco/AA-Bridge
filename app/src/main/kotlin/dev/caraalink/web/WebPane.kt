package dev.caraalink.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The car-side web pane: the page, a control row that is always part of the layout, and a keyboard
 * that appears when the page asks for text.
 *
 * The controls used to float over the whole screen from the presentation's root, and on a real
 * head unit they did not appear at all. They are now an ordinary child of this pane, in normal
 * layout flow, so they are measured by the same parent that already draws the page -- if the page
 * is on screen, the controls are on screen. That costs a strip of height and is worth it.
 *
 * Lifetime is deliberately short: a WebView keeps a renderer process alive whether or not it is
 * drawing, so this is created when the pane opens and destroyed when it closes.
 */
@SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
class WebPane(
    context: Context,
    val target: WebTarget,
    private val onClose: () -> Unit,
    private val onRatio: (Float) -> Unit,
    private val onFullWeb: () -> Unit,
) : LinearLayout(context) {

    private val web = WebView(context)
    private val logger = dev.caraalink.diagnostics.DiagnosticLogger(context, "web-pane")
    private var keyboard: CarKeyboard? = null
    private var lastAdSeenAt = 0L
    private var lastAdSkipAt = 0L

    /**
     * The only JavaScript bridge in the app, and it carries nothing: no arguments, no return
     * value, no data channel. Three signals out of the page -- "an editable got focus", "an ad is
     * playing", "the skip button was clicked" -- so the app can react and the log can say what
     * happened. The worst a hostile page can do is raise our keyboard or write a log line.
     */
    private inner class PageSignal {
        @JavascriptInterface
        fun editable(focused: Boolean) {
            post { if (focused) showKeyboard() else hideKeyboard() }
        }

        @JavascriptInterface
        fun adSeen() {
            val now = android.os.SystemClock.uptimeMillis()
            if (now - lastAdSeenAt < 10_000) return
            lastAdSeenAt = now
            logger.log("ad: playing, no skip button yet")
        }

        @JavascriptInterface
        fun adSkipped() {
            val now = android.os.SystemClock.uptimeMillis()
            if (now - lastAdSkipAt < 2_000) return
            lastAdSkipAt = now
            logger.log("ad: skip clicked")
        }
    }

    init {
        orientation = VERTICAL
        setBackgroundColor(Color.BLACK)
        WebProfile.apply(web)
        web.addJavascriptInterface(PageSignal(), "AaBridgeHud")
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
                if (dev.caraalink.settings.AppSettings.webSkipAds(context)) installAdSkipper()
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
        addView(web, LayoutParams(MATCH_PARENT, 0, 1f))
        addView(buildControls(), LayoutParams(MATCH_PARENT, dp(CONTROLS_DP)))
        web.loadUrl(target.url)
        logger.log("open ${target.title} ${target.url}")
    }

    private fun buildControls(): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#141B19"))
            setPadding(dp(4), 0, dp(4), 0)
        }
        row.addView(
            ImageView(context).apply { setImageResource(target.iconRes) },
            LinearLayout.LayoutParams(dp(22), dp(22)).apply { setMargins(0, 0, dp(4), 0) },
        )
        row.addView(button("◀") { goBack() })
        row.addView(button("⌨") { toggleKeyboard() })
        row.addView(button("½") { onRatio(0.5f) })
        row.addView(button("WEB+") { onRatio(0.3f) })
        row.addView(button("⛶") { onFullWeb() })
        // Pushes close to the far edge, so the destructive button is never next to the others.
        row.addView(TextView(context), LinearLayout.LayoutParams(0, 1, 1f))
        row.addView(button("✕") { onClose() })
        return row
    }

    private fun button(label: String, onClick: () -> Unit): TextView = TextView(context).apply {
        text = label
        textSize = 13f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        isClickable = true
        setPadding(dp(2), 0, dp(2), 0)
        background = keyBackground()
        layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply { setMargins(dp(1), 0, dp(1), 0) }
        setOnClickListener { onClick() }
    }

    private fun keyBackground(): StateListDrawable = StateListDrawable().apply {
        addState(
            intArrayOf(android.R.attr.state_pressed),
            round(Color.parseColor("#3F5B57"), dp(8).toFloat()),
        )
        addState(intArrayOf(), round(Color.parseColor("#22302C"), dp(8).toFloat()))
    }

    private fun round(color: Int, radius: Float) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(color)
        cornerRadius = radius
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

    /**
     * Clicks YouTube's Skip button as soon as it exists.
     *
     * No permanent timer: the observer fires on the page's own mutations, work is coalesced to at
     * most one check every 300 ms, and once the real player is found the observer moves onto it.
     * It cannot remove an ad -- only press the button YouTube already put there.
     */
    private fun installAdSkipper() {
        web.evaluateJavascript(
            """
            (function(){
              if (window.__aaBridgeSkipAds) return;
              window.__aaBridgeSkipAds = true;

              var SKIP = ['.ytp-ad-skip-button', '.ytp-ad-skip-button-modern',
                          '.ytp-skip-ad-button', '.videoAdUiSkipButton'];
              var join = SKIP.join(',');
              var timer = 0, clickedAt = 0, seenAt = 0, watcher = null, onPlayer = false;

              function signal(fn){ try { fn(); } catch (e) {} }

              function player(){
                return document.querySelector('#movie_player')
                    || document.querySelector('ytm-player')
                    || document.querySelector('.html5-video-player');
              }

              function adShowing(){
                return !!document.querySelector('.ad-showing') || !!document.querySelector(join);
              }

              function clickSkip(){
                for (var i = 0; i < SKIP.length; i++) {
                  var b = document.querySelector(SKIP[i]);
                  if (b) {
                    b.click();
                    clickedAt = Date.now();
                    signal(function(){ AaBridgeHud.adSkipped(); });
                    return true;
                  }
                }
                return false;
              }

              function check(){
                if (!adShowing()) return;
                if (!clickSkip()) {
                  if (Date.now() - seenAt > 10000) {
                    seenAt = Date.now();
                    signal(function(){ AaBridgeHud.adSeen(); });
                  }
                  return;
                }
                setTimeout(function(){
                  if (adShowing() && Date.now() - clickedAt > 800) clickSkip();
                }, 900);
              }

              function schedule(){
                if (!onPlayer) {
                  var p = player();
                  if (p) attach();
                }
                if (timer) return;
                timer = setTimeout(function(){ timer = 0; check(); }, 300);
              }

              function attach(){
                var p = player();
                if (watcher) watcher.disconnect();
                watcher = new MutationObserver(schedule);
                if (p) {
                  watcher.observe(p, {childList: true, subtree: true, attributes: true, attributeFilter: ['class']});
                  onPlayer = true;
                } else {
                  watcher.observe(document.documentElement, {childList: true, subtree: true});
                }
              }

              attach();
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
        web.requestFocus()
        showKeyboard()
    }

    private fun showKeyboard() {
        if (keyboard != null) return
        val kb = CarKeyboard(context) { code, meta -> sendKey(code, meta) }
        val h = if (height > 0) minOf(dp(220), height / 2) else dp(200)
        // Between the page and the control row, so typing never covers either.
        addView(kb, 1, LayoutParams(MATCH_PARENT, h))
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

    fun destroy() {
        logger.log("destroy ${target.title}")
        runCatching {
            (web.parent as? android.view.ViewGroup)?.removeView(web)
            web.stopLoading()
            web.destroy()
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object {
        const val CONTROLS_DP = 46
    }
}
