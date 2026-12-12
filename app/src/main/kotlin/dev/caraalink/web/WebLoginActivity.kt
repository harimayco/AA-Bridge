package dev.caraalink.web

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import dev.caraalink.diagnostics.DiagnosticLogger

/**
 * Sign-in on the phone, for the session the car pane will use.
 *
 * A WebView's cookies live in the app's data directory, not in the instance, so whatever is signed
 * in here is already signed in on the car's screen -- there is no token to copy and no account to
 * export. This exists because typing an email and password with a remote control is miserable.
 *
 * It is also where a cookie export can be pasted, for the sites whose login flow refuses an embedded
 * browser outright. That text is used once and discarded: it is never written to prefs or a file, and
 * only counts and domains are ever logged.
 */
class WebLoginActivity : AppCompatActivity() {

    private lateinit var web: WebView
    private lateinit var target: WebTarget
    private val logger by lazy { DiagnosticLogger(this, "web-login") }

    companion object {
        const val EXTRA_TARGET = "target"

        fun intent(context: Context, target: WebTarget): Intent =
            Intent(context, WebLoginActivity::class.java).putExtra(EXTRA_TARGET, target.name)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        target = runCatching { WebTarget.valueOf(intent.getStringExtra(EXTRA_TARGET).orEmpty()) }
            .getOrDefault(WebTarget.YOUTUBE)
        title = getString(dev.caraalink.R.string.web_login_title, target.title)

        web = WebView(this)
        WebProfile.apply(web)
        // A sign-in flow redirects through other hosts (Google's account pages, a consent step).
        // This is the one screen where third-party cookies have to work; the car pane keeps them off.
        runCatching { CookieManager.getInstance().setAcceptThirdPartyCookies(web, true) }
        web.webViewClient = WebViewClient()
        web.loadUrl(target.loginUrl)
        logger.log("login screen: ${target.title}")

        val hint = TextView(this).apply {
            text = getString(dev.caraalink.R.string.web_login_hint_site, target.title)
            setTextColor(Color.parseColor("#B9C6C4"))
            textSize = 13f
            setPadding(24, 16, 24, 8)
        }
        val import = Button(this).apply {
            text = getString(dev.caraalink.R.string.web_login_import)
            setOnClickListener { showImportDialog() }
        }
        val done = Button(this).apply {
            text = getString(dev.caraalink.R.string.web_login_done)
            setOnClickListener {
                // A sign-in a moment ago is already in the shared jar; the pane just has to reload.
                WebLauncherBus.reload()
                finish()
            }
        }
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(24, 0, 24, 16)
            addView(import, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { setMargins(0, 0, 12, 0) })
            addView(done, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        }
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#E6000000"))
            addView(hint)
            addView(buttons)
        }
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        root.addView(web, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(bottom, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
        setContentView(root)
    }

    /**
     * The paste box.
     *
     * Deliberately a dialog on the phone rather than anything on the car screen: the car has no
     * clipboard, and a cookie export is hundreds of characters that nobody will type by hand.
     */
    private fun showImportDialog() {
        val input = EditText(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.MONOSPACE
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            hint = getString(dev.caraalink.R.string.web_login_cookie_hint)
            minLines = 6
            gravity = Gravity.TOP or Gravity.START
        }
        val scroll = ScrollView(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(input, ViewGroup.LayoutParams(MATCH_PARENT, dp(260)))
        }
        AlertDialog.Builder(this)
            .setTitle(dev.caraalink.R.string.web_login_import)
            .setMessage(dev.caraalink.R.string.web_login_import_help)
            .setView(scroll)
            .setPositiveButton(dev.caraalink.R.string.web_login_save) { _, _ ->
                applyCookies(input.text.toString())
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun applyCookies(json: String) {
        if (json.isBlank()) return
        val result = CookieImporter.apply(json)
        if (result.imported == 0) {
            logger.log("import: nothing usable in the pasted text")
            Toast.makeText(this, getString(dev.caraalink.R.string.web_login_import_failed), Toast.LENGTH_LONG)
                .show()
            return
        }
        // Counts and domains only. Cookie values are credentials and never reach the log.
        logger.log("cookies imported=${result.imported} skipped=${result.skipped} domains=${result.domains}")
        Toast.makeText(
            this,
            getString(
                dev.caraalink.R.string.web_login_import_done,
                result.imported,
                result.domains.joinToString(", "),
            ),
            Toast.LENGTH_LONG,
        ).show()
        web.reload()
        WebLauncherBus.reload()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    @Deprecated("The base implementation is the fallback; going back inside the page is the point.")
    override fun onBackPressed() {
        if (this::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        runCatching {
            (web.parent as? ViewGroup)?.removeView(web)
            web.destroy()
        }
        super.onDestroy()
    }
}
