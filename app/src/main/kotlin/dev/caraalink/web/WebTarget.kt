package dev.caraalink.web

/**
 * The web pages a car-side split may show.
 *
 * Kept as an enum rather than a free URL string so the pane can never be pointed somewhere a caller
 * invented at runtime, and so every entry has a name and a mark for the dock's tiles and the bar.
 *
 * Two of them are known to be difficult and are logged rather than promised: Netflix's web player
 * insists on DRM and an approved browser, and Vidio may want a sign-in. The pane reports the final
 * URL and title of every page it finishes loading, so "it does not work" can be read from the log
 * instead of guessed at.
 */
enum class WebTarget(val url: String, val title: String, val iconRes: Int) {
    YOUTUBE("https://m.youtube.com", "YouTube", dev.caraalink.R.drawable.ic_web_youtube),
    NETFLIX("https://www.netflix.com/browse", "Netflix", dev.caraalink.R.drawable.ic_web_netflix),
    TV("https://tv-digital-id.local/", "TV Live ID", dev.caraalink.R.drawable.ic_web_tv),
    VIDIO("https://www.vidio.com", "Vidio", dev.caraalink.R.drawable.ic_web_vidio),
}
