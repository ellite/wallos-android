package com.wallosapp.core

import java.io.IOException
import java.net.URI
import java.net.URLEncoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/*
 * The web app's logo search, after its endpoints/logos/. Standalone mode asks the
 * services itself; connected mode asks the server, which does it for the app.
 */

/** In the order the web app lists them. [id] is the server's name for each. */
enum class LogoSource(val id: String, val label: String) {
    GOOGLE("google", "Google"),
    SELFHST("selfhst", "selfh.st"),
    DASHBOARD_ICONS("dashboardicons", "Dashboard Icons"),
    DUCKDUCKGO("duckduckgo", "DuckDuckGo"),
    BRAVE("brave", "Brave"),
    ;

    /** An icon collection, searched on the device in both modes. */
    val isCollection get() = this == SELFHST || this == DASHBOARD_ICONS
}

data class LogoHit(val thumbnail: String, val image: String) {
    /** What to try to keep, best first: the picture itself where it is a bitmap. */
    val downloads: List<String>
        get() {
            val path = runCatching { URI(image).path }.getOrNull().orEmpty().lowercase()
            val bitmap = Regex("\\.(png|jpe?g|gif|webp)$").containsMatchIn(path)
            return listOfNotNull(image.takeIf { bitmap }, thumbnail).distinct()
        }
}

/** Fetches a page as text; throws [IOException] for anything but a good answer. */
fun interface Fetch {
    fun get(url: String, headers: Map<String, String>): String
}

private const val ICON_CDN = "https://cdn.jsdelivr.net/gh"
private const val MAX_ICONS = 24

const val SELFHST_INDEX = "$ICON_CDN/selfhst/icons/index.json"
const val DASHBOARD_ICONS_INDEX = "$ICON_CDN/homarr-labs/dashboard-icons/tree.json"

private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")

private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }

private fun parseObject(text: String): JsonObject =
    runCatching { Json.parseToJsonElement(text) as JsonObject }.getOrNull() ?: throw IOException("Not a search answer")

private fun JsonObject.hits(key: String, thumbnail: String, image: String): List<LogoHit> =
    (this[key] as? JsonArray).orEmpty().filterIsInstance<JsonObject>().mapNotNull {
        val full = it.text(image) ?: it.text(thumbnail) ?: return@mapNotNull null
        LogoHit(it.text(thumbnail) ?: full, full)
    }.distinct()

/** What the server's search answers: results, or an error in words. */
fun serverHits(answer: JsonObject): List<LogoHit> {
    answer.text("error")?.let { throw IOException(it) }
    return answer.hits("results", "thumbnail", "image")
}

private fun matches(term: String, text: String): Boolean {
    val query = term.trim().lowercase()
    // "Disney Plus" is filed as "disney-plus".
    return text.lowercase().let { query in it || query.replace(' ', '-') in it }
}

/** Shorter names are the closer matches. */
private fun icons(urls: List<String>) =
    urls.distinct().sortedBy { it.substringAfterLast('/').length }.take(MAX_ICONS).map { LogoHit(it, it) }

fun selfhstHits(index: String, term: String): List<LogoHit> {
    val entries = runCatching { Json.parseToJsonElement(index) as JsonArray }.getOrNull() ?: throw IOException("Not an icon index")
    return icons(
        entries.filterIsInstance<JsonObject>().mapNotNull {
            val slug = it.text("Reference") ?: return@mapNotNull null
            val found = it.text("PNG") == "Yes" && (matches(term, slug) || matches(term, it.text("Name").orEmpty()))
            if (found) "$ICON_CDN/selfhst/icons/png/$slug.png" else null
        },
    )
}

fun dashboardIconHits(index: String, term: String): List<LogoHit> {
    val files = parseObject(index)["png"] as? JsonArray ?: throw IOException("Not an icon index")
    return icons(
        files.filterIsInstance<JsonPrimitive>().mapNotNull {
            val file = it.content
            val slug = file.removeSuffix(".png")
            val found = !slug.endsWith("-light") && !slug.endsWith("-dark") && matches(term, slug)
            if (found) "$ICON_CDN/homarr-labs/dashboard-icons/png/$file" else null
        },
    )
}

private val VQD = Regex("""vqd="?([\d-]+)"?""")

/** Transparent PNGs first, and any picture at all when that finds nothing. */
fun searchDuckDuckGo(term: String, fetch: Fetch): List<LogoHit> {
    fun run(query: String): List<LogoHit> {
        val page = fetch.get("https://duckduckgo.com/?q=${encode(query)}&ia=images", emptyMap())
        val token = VQD.find(page)?.groupValues?.get(1) ?: throw IOException("DuckDuckGo gave no search token")
        val answer = fetch.get(
            "https://duckduckgo.com/i.js?l=us-en&o=json&q=${encode(query)}&vqd=$token&f=${encode(",,transparent,Wide,")}&p=1",
            mapOf("Accept" to "application/json", "Referer" to "https://duckduckgo.com/"),
        )
        return parseObject(answer).hits("results", "thumbnail", "image")
    }
    val logo = "${term.trim()} logo"
    val strict = runCatching { run("$logo filetype:png") }.getOrDefault(emptyList())
    return strict.ifEmpty { run(logo) }.sortedByDescending {
        runCatching { URI(it.image).path }.getOrNull().orEmpty().endsWith(".png", ignoreCase = true)
    }
}

private val BRAVE_IMAGE = Regex("""https://imgs\.search\.brave\.com/[A-Za-z0-9_-]+/rs:fit:[0-9:]+/[^"'\\\s]+""")
private val BRAVE_SIZE = Regex("""/rs:fit:(\d+):(\d+)""")

/** Brave draws its results with scripts, but their addresses are in the page. */
fun searchBrave(term: String, fetch: Fetch): List<LogoHit> {
    val page = fetch.get(
        "https://search.brave.com/images?q=${encode("${term.trim()} logo")}",
        mapOf(
            "Accept" to "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
            "Accept-Language" to "en-US,en;q=0.5",
            "Referer" to "https://search.brave.com/",
        ),
    )
    val found = BRAVE_IMAGE.findAll(page).map { it.value }.distinct().filterNot { url ->
        // Favicons.
        val size = BRAVE_SIZE.find(url)?.groupValues?.drop(1)?.mapNotNull { it.toIntOrNull() }?.maxOrNull() ?: 0
        size in 1..64
    }.take(30).map { LogoHit(it, it) }.toList()
    // A page without results is how it turns down too many searches.
    if (found.isEmpty()) throw IOException("Brave returned no results")
    return found
}

/** Google's images by way of SerpAPI, with the user's own key. */
fun searchGoogle(term: String, key: String, fetch: Fetch): List<LogoHit> {
    val answer = parseObject(
        fetch.get(
            "https://serpapi.com/search.json?engine=google_images&q=${encode("${term.trim()} logo")}" +
                "&api_key=${encode(key)}&safe=active&imgar=w",
            emptyMap(),
        ),
    )
    answer.text("error")?.let { throw IOException(it) }
    return answer.hits("images_results", "thumbnail", "original").take(12)
}

/** Asks for the account behind a SerpAPI key, which costs no search. Throws when it is refused. */
fun checkGoogleKey(key: String, fetch: Fetch) {
    val answer = parseObject(fetch.get("https://serpapi.com/account?api_key=${encode(key)}", emptyMap()))
    answer.text("error")?.let { throw IOException(it) }
}

/** One source's results from the server. */
fun WallosServer.searchLogos(source: LogoSource, term: String): List<LogoHit> =
    serverHits(client.search("api/logos/search_logos.php?source=${source.id}&search=${encode(term.trim())}"))

fun WallosServer.googleSearchConfigured(): Boolean =
    (client.call("api/logos/get_search_settings.php")["google_configured"] as? JsonPrimitive)?.contentOrNull == "true"

/** An empty key removes it. The server checks a new one with SerpAPI. */
fun WallosServer.setGoogleSearchKey(key: String) {
    // The form's api_key is SerpAPI's, so ours goes in the header.
    client.callKeyed("api/logos/set_google_search_key.php", mapOf("api_key" to key))
}
