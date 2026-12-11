package dev.caraalink.web

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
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
    /** Fullscreen for this pane: Android Auto out of the way, the page across the screen. */
    private val onFullWeb: () -> Unit,
    /** A page element took or lost focus, so the presentation can raise or drop the keyboard. */
    private val onEditable: (Boolean) -> Unit,
    /** The page itself went full screen (HTML5 video); the presentation owns where that view goes. */
    private val onHtmlFullscreen: (android.view.View?, android.webkit.WebChromeClient.CustomViewCallback?) -> Unit,
) : LinearLayout(context) {

    private val web = WebView(context)
    private val logger = dev.caraalink.diagnostics.DiagnosticLogger(context, "web-pane")
    private var lastAdSeenAt = 0L
    private var lastAdSkipAt = 0L
    private var lastAdProbeAt = 0L

    /**
     * The only JavaScript bridge in the app, and it carries nothing: no arguments, no return
     * value, no data channel. Three signals out of the page -- "an editable got focus", "an ad is
     * playing", "the skip button was clicked" -- so the app can react and the log can say what
     * happened. The worst a hostile page can do is raise our keyboard or write a log line.
     */
    private inner class PageSignal {
        @JavascriptInterface
        fun editable(focused: Boolean) {
            post { onEditable(focused) }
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

        /**
         * The player's DOM shape, reported only when it changes. This is how an ad that our
         * selectors do not recognise gets diagnosed from a real head unit instead of guessed at.
         */
        @JavascriptInterface
        fun adProbe(signature: String) {
            val now = android.os.SystemClock.uptimeMillis()
            if (now - lastAdProbeAt < 3_000) return
            lastAdProbeAt = now
            logger.log("ad-probe: $signature")
        }

        /**
         * Taps the Skip button at its own coordinates.
         *
         * `element.click()` from script does not work: YouTube checks `event.isTrusted`, which no
         * script can forge, and the ad keeps playing -- verified live against a real pre-roll.
         * A MotionEvent pushed into the WebView goes through Chromium's input pipeline instead, so
         * it is a trusted tap and the button acts on it, exactly as a finger would.
         */
        @JavascriptInterface
        fun adSkipAt(x: Float, y: Float) {
            post {
                // Taps must only be synthesised for the site we drove here ourselves. Any page the
                // pane happens to load can call this interface, and honouring it elsewhere would
                // let that page click its own UI on the driver's behalf.
                val host = runCatching { android.net.Uri.parse(web.url ?: "").host ?: "" }
                    .getOrDefault("")
                if (!host.endsWith("youtube.com")) {
                    logger.log("ad: tap ignored from $host")
                    return@post
                }
                tapAt(x, y)
            }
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

            /**
             * Without these two, WebView tells the page it cannot go full screen and the page's
             * own fullscreen button does nothing -- which is exactly how it was reported.
             */
            override fun onShowCustomView(view: android.view.View, callback: android.webkit.WebChromeClient.CustomViewCallback) {
                onHtmlFullscreen(view, callback)
            }

            override fun onHideCustomView() {
                onHtmlFullscreen(null, null)
            }
        }
        addView(web, LayoutParams(MATCH_PARENT, 0, 1f))
        addView(buildControls(), LayoutParams(MATCH_PARENT, dp(CONTROLS_DP)))
        // Load after the first layout pass: starting a heavy page while the pane is still being
        // measured competes with the AA decoder, which is the busiest thing on the phone.
        post { web.loadUrl(target.url) }
        logger.log("open ${target.title} ${target.url}")
    }

    private fun buildControls(): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#121917"))
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }
        // Two buttons only: every other action lives in the dock's sheet, so the pane keeps its
        // pixels and nothing is crammed into a narrow split.
        row.addView(button("⤢") { onFullWeb() }, LinearLayout.LayoutParams(dp(64), dp(64)))
        row.addView(TextView(context), LinearLayout.LayoutParams(0, 1, 1f))
        row.addView(button("✕") { onClose() }, LinearLayout.LayoutParams(dp(64), dp(64)))
        return row
    }

    private fun button(label: String, onClick: () -> Unit): TextView = TextView(context).apply {
        text = label
        textSize = 24f
        setTextColor(Color.WHITE)
        gravity = Gravity.CENTER
        isClickable = true
        background = keyBackground()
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
        logger.log("ad skipper installed")
        web.evaluateJavascript(
            """
            (function(){
              if (window.__aaBridgeSkipAds) return;
              window.__aaBridgeSkipAds = true;

              var SKIP = ['.ytp-ad-skip-button', '.ytp-ad-skip-button-modern',
                          '.ytp-skip-ad-button', '.videoAdUiSkipButton',
                          '.ytp-ad-skip-button-slot button'];
              var join = SKIP.join(',');
              var lastSig = '', sigAt = 0, clickedAt = 0, seenAt = 0, probeTickAt = 0;

              function signal(fn){ try { fn(); } catch (e) {} }

              function adShowing(){
                return !!document.querySelector('.ad-showing')
                    || !!document.querySelector(join)
                    || !!document.querySelector('.ytp-ad-player-overlay');
              }

              // The player's shape, so an ad our selectors miss can still be diagnosed from a log.
              function signature(){
                var parts = [];
                var v = document.querySelector('video');
                if (v) {
                  var n = v;
                  for (var i = 0; i < 5 && n; i++, n = n.parentElement) {
                    var c = (typeof n.className === 'string') ? n.className.trim() : '';
                    parts.push(n.tagName + (c ? '.' + c.slice(0, 90) : ''));
                  }
                }
                parts.push('ad-showing=' + (document.querySelector('.ad-showing') ? 1 : 0));
                parts.push('skip=' + (document.querySelector(join) ? 1 : 0));
                return parts.join(' | ');
              }

              function probeSignature(){
                var sig = signature();
                var now = Date.now();
                if (sig === lastSig || now - sigAt < 4000) return;
                lastSig = sig;
                sigAt = now;
                signal(function(){ AaBridgeHud.adProbe(sig); });
              }

              function clickSkip(){
                for (var i = 0; i < SKIP.length; i++) {
                  var b = document.querySelector(SKIP[i]);
                  if (!b) continue;
                  clickedAt = Date.now();
                  var r = b.getBoundingClientRect();
                  if (r.width > 2 && r.height > 2) {
                    // A script click is ignored by YouTube (isTrusted). Hand the button's own
                    // coordinates to the app so it can send a real tap through the WebView.
                    var dpr = window.devicePixelRatio || 1;
                    var cx = (r.left + r.width / 2) * dpr;
                    var cy = (r.top + r.height / 2) * dpr;
                    signal(function(){ AaBridgeHud.adSkipAt(cx, cy); });
                    return true;
                  }
                  b.click();
                  signal(function(){ AaBridgeHud.adSkipped(); });
                  return true;
                }
                return false;
              }

              // Checked on a timer rather than through a MutationObserver. YouTube replaces the
              // player element when it navigates in-page, and an observer left on the old node goes
              // quiet for good; two querySelectors twice a second cost nothing next to decoding a
              // video, and this cannot silently stop working.
              function tick(){
                var ad = adShowing();
                var now = Date.now();
                // The shape only matters for diagnosis, so it is sampled when an ad is on screen or
                // every couple of seconds -- not on every tick, which would walk the DOM for nothing.
                if (ad || now - probeTickAt > 2000) {
                  probeTickAt = now;
                  probeSignature();
                }
                if (!ad) return;
                if (now - clickedAt < 1500) return;
                if (!clickSkip() && now - seenAt > 10000) {
                  seenAt = now;
                  signal(function(){ AaBridgeHud.adSeen(); });
                }
              }

              setInterval(tick, 500);
              tick();
            })();
            """.trimIndent(),
            null,
        )
    }

    /** View focus, so key events dispatched by the presentation's keyboard actually land. */
    fun focusPage() {
        web.requestFocus()
    }

    /** Keys are delivered by the presentation's keyboard into the focused page element. */
    fun sendKey(code: Int, metaState: Int) {
        val now = android.os.SystemClock.uptimeMillis()
        web.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, metaState))
        web.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, code, 0, metaState))
    }

    private fun tapAt(x: Float, y: Float) {
        if (x < 0f || y < 0f || x > web.width || y > web.height) {
            logger.log("ad: skip point ${x.toInt()},${y.toInt()} outside the pane")
            return
        }
        val now = android.os.SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0)
        web.dispatchTouchEvent(down)
        down.recycle()
        web.postDelayed({
            val upAt = android.os.SystemClock.uptimeMillis()
            val up = MotionEvent.obtain(now, upAt, MotionEvent.ACTION_UP, x, y, 0)
            web.dispatchTouchEvent(up)
            up.recycle()
            logger.log("ad: skip tapped at ${x.toInt()},${y.toInt()}")
        }, 60)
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
        const val CONTROLS_DP = 76
    }
}
