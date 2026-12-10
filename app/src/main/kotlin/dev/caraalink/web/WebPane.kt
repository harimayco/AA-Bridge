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
    private var lastAdSeenAt = 0L
    private var lastAdSkipAt = 0L

    /**
     * The only JavaScript bridge in the app, and it carries nothing: no arguments, no return
     * value, no data channel. Three signals out of the page -- "an editable got focus", "an ad is
     * playing", "the skip button was clicked" -- so the app can react and the log can say what
     * happened. The worst a hostile page can do is raise our keyboard or write a log line.
     *
     * Without it the alternative is polling the page every few hundred milliseconds, which is
     * exactly the kind of timer this project does not want running on a phone already decoding AA.
     */
    private inner class FocusSignal {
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

    /**
     * Clicks YouTube's Skip button as soon as it exists.
     *
     * No permanent timer: the observer fires on the page's own mutations, and work is coalesced to
     * at most one check every 300 ms. Once the real player element is found the observer moves onto
     * it, so the rest of the page stops being watched.
     *
     * It cannot remove an ad -- it only presses the button YouTube already put there. If the site
     * rejects the synthetic click, the log says "ad: playing, no skip button yet" and nothing else
     * happens; that is the honest failure mode, and the setting exists to turn it off.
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
                // One retry a moment later: the first click can land before the button is armed.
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
                  // No player in the DOM yet. Class changes are irrelevant until it exists, so
                  // only additions are watched; the observer moves onto the player when it lands.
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
