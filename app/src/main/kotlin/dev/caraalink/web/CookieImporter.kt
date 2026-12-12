package dev.caraalink.web

import android.webkit.CookieManager
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Feeds a pasted cookie export into the app's WebView cookie jar.
 *
 * Why this exists: logging in on the car screen means typing a password with a remote control, and
 * a site whose login flow refuses embedded browsers has no form to type into at all. An export taken
 * from a desktop extension can be pasted into the phone instead -- and because every WebView in this
 * app shares one cookie jar, the car pane is signed in the moment the phone is.
 *
 * What it is deliberately not: a way around an account. These are the owner's own session cookies.
 * The pasted text is never written to prefs or a file, no cookie value is ever logged, and the field
 * is cleared as soon as it is used.
 *
 * Accepted shapes, which is what the common extensions emit:
 *  - `[ { "name": …, "value": …, "domain": …, "path": … }, … ]`
 *  - `{ "cookies": [ … ] }`
 *  - a single cookie object
 */
object CookieImporter {

    /** One cookie from an export, plus the two strings the jar actually needs. */
    data class Cookie(
        val name: String,
        val value: String,
        val domain: String,
        val path: String,
        val secure: Boolean,
        val httpOnly: Boolean,
        /** Seconds since the epoch; 0 means "session cookie, no expiry". */
        val expiresAtSeconds: Long,
    ) {
        /**
         * The `Set-Cookie` value this becomes.
         *
         * `HttpOnly` is honoured: the jar stores it and the page's JavaScript still cannot read it,
         * which is exactly the point of the flag.
         */
        fun header(): String = buildString {
            append(name).append('=').append(value)
            append("; Domain=").append(domain)
            append("; Path=").append(path)
            if (secure) append("; Secure")
            if (httpOnly) append("; HttpOnly")
            if (expiresAtSeconds > 0) {
                append("; Expires=").append(
                    DateTimeFormatter.RFC_1123_DATE_TIME.format(
                        Instant.ofEpochSecond(expiresAtSeconds).atZone(ZoneOffset.UTC),
                    ),
                )
            }
        }

        /**
         * The URL the jar must be handed for this cookie to be accepted.
         *
         * A leading dot is a domain-match marker, not part of the host, and the scheme has to be
         * https for a secure cookie to be stored at all on a modern WebView.
         */
        fun url(): String = "https://" + domain.removePrefix(".") + path
    }

    data class Result(val imported: Int, val skipped: Int, val domains: List<String>)

    /** Parses an export. Never throws: junk in, empty list out. */
    fun parseCookies(json: String): List<Cookie> {
        val array = entries(json.trim()) ?: return emptyList()
        val cookies = ArrayList<Cookie>(array.length())
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            cookie(o)?.let { cookies += it }
        }
        return cookies
    }

    /**
     * Applies an export to [cookieManager], which defaults to the one every WebView here shares.
     * [Result] carries counts and domains only, so it is safe to log.
     */
    fun apply(json: String, cookieManager: CookieManager = CookieManager.getInstance()): Result {
        val cookies = parseCookies(json)
        if (cookies.isEmpty()) return Result(0, 0, emptyList())
        var imported = 0
        val domains = LinkedHashSet<String>()
        for (cookie in cookies) {
            // setCookie returns nothing useful on any Android version this app runs on: the jar
            // takes it or throws. The flush below is what makes it visible to a page.
            val accepted = runCatching { cookieManager.setCookie(cookie.url(), cookie.header()) }.isSuccess
            if (accepted) {
                imported++
                domains += cookie.domain.removePrefix(".")
            }
        }
        runCatching { cookieManager.flush() }
        return Result(imported, cookies.size - imported, domains.toList())
    }

    private fun entries(text: String): JSONArray? {
        if (text.isEmpty()) return null
        if (text.startsWith("[")) return runCatching { JSONArray(text) }.getOrNull()
        val obj = runCatching { JSONObject(text) }.getOrNull() ?: return null
        obj.optJSONArray("cookies")?.let { return it }
        // A single cookie, pasted on its own.
        if (obj.has("name") && obj.has("value")) return JSONArray().put(obj)
        return null
    }

    private fun cookie(o: JSONObject): Cookie? {
        val name = o.optString("name")
        val value = o.optString("value")
        if (name.isEmpty()) return null
        val domain = o.optString("domain").ifEmpty { o.optString("host") }
        if (domain.isEmpty()) return null
        val path = o.optString("path").ifEmpty { "/" }
        val expires = when {
            o.has("expirationDate") -> o.optDouble("expirationDate", 0.0).toLong()
            o.has("expires") -> o.optDouble("expires", 0.0).toLong()
            o.has("expiry") -> o.optLong("expiry", 0)
            else -> 0L
        }
        // Extensions disagree on seconds vs milliseconds. Anything past the year 5138 in seconds is
        // milliseconds, so the unit is read from the magnitude rather than guessed per extension.
        val seconds = if (expires > 100_000_000_000L) expires / 1000 else expires
        if (seconds > 0 && seconds * 1000 < System.currentTimeMillis()) return null
        return Cookie(
            name = name,
            value = value,
            domain = domain,
            path = path,
            secure = o.optBoolean("secure", true),
            httpOnly = o.optBoolean("httpOnly", false),
            expiresAtSeconds = seconds,
        )
    }
}
