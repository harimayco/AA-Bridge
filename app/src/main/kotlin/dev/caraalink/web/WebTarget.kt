package dev.caraalink.web

/**
 * The one web page a car-side split may show.
 *
 * Kept as an enum rather than a free URL string so the pane can never be pointed somewhere a
 * caller invented at runtime, and so every entry has a name to put on the Android Auto tile.
 */
enum class WebTarget(val url: String, val title: String) {
    YOUTUBE("https://m.youtube.com", "YouTube"),
    TV("https://tv-digital-id.local/", "TV Live ID"),
}
