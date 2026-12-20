package com.wallosapp.android.data

import com.wallosapp.core.googleUsage
import android.content.Context
import com.wallosapp.core.DASHBOARD_ICONS_INDEX
import com.wallosapp.core.Fetch
import com.wallosapp.core.LogoHit
import com.wallosapp.core.LogoSource
import com.wallosapp.core.SELFHST_INDEX
import com.wallosapp.core.checkGoogleKey
import com.wallosapp.core.dashboardIconHits
import com.wallosapp.core.searchBrave
import com.wallosapp.core.searchDuckDuckGo
import com.wallosapp.core.searchGoogle
import com.wallosapp.core.selfhstHits
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val MAX_BYTES = 5 * 1024 * 1024
private const val CACHE_MILLIS = 24L * 60 * 60 * 1000
/** The engines turn down callers that do not look like a browser. */
private const val BROWSER = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"

/**
 * The logo search done on the device. The icon indexes are downloaded and searched
 * here; the web engines are sent what is typed.
 */
class IconSearch(context: Context) {
    private val cache = context.cacheDir
    /** Repeats are common, the engines limit them and Google's are counted. */
    private val answers = ConcurrentHashMap<String, List<LogoHit>>()

    private val web = Fetch { url, headers -> fetch(url, mapOf("User-Agent" to BROWSER) + headers).decodeToString() }

    suspend fun search(source: LogoSource, term: String, googleKey: String = ""): List<LogoHit> = withContext(Dispatchers.IO) {
        val key = "${source.id} ${term.trim().lowercase()}"
        answers[key] ?: run {
            fun ask() = when (source) {
                LogoSource.SELFHST -> selfhstHits(index("selfhst", SELFHST_INDEX), term)
                LogoSource.DASHBOARD_ICONS -> dashboardIconHits(index("dashboard-icons", DASHBOARD_ICONS_INDEX), term)
                LogoSource.DUCKDUCKGO -> searchDuckDuckGo(term, web)
                LogoSource.BRAVE -> searchBrave(term, web)
                LogoSource.GOOGLE -> searchGoogle(term, googleKey, web)
            }
            // Once more after a pause, as the web app does.
            val found = try {
                ask()
            } catch (error: IOException) {
                delay(600)
                ask()
            }
            found.also { if (it.isNotEmpty()) answers[key] = it }
        }
    }

    suspend fun usage(googleKey: String) = withContext(Dispatchers.IO) { googleUsage(googleKey, web) }

    suspend fun checkKey(googleKey: String) = withContext(Dispatchers.IO) { checkGoogleKey(googleKey, web) }

    /** The first of these addresses that answers. */
    suspend fun download(urls: List<String>, usable: (ByteArray) -> String?): String? = withContext(Dispatchers.IO) {
        urls.firstNotNullOfOrNull { url ->
            runCatching { usable(fetch(url, mapOf("User-Agent" to BROWSER))) }.getOrNull()
        }
    }

    private fun index(name: String, url: String): String {
        val file = File(cache, "icon-index-$name.json")
        if (file.isFile && System.currentTimeMillis() - file.lastModified() < CACHE_MILLIS) return file.readText()
        return try {
            fetch(url, mapOf("User-Agent" to "Wallos")).decodeToString().also(file::writeText)
        } catch (error: IOException) {
            // A stale index is better than none.
            if (file.isFile) file.readText() else throw error
        }
    }

    private fun fetch(url: String, headers: Map<String, String>): ByteArray {
        // Addresses come from search results: nothing but https.
        val connection = URL(url).openConnection() as? HttpsURLConnection ?: throw IOException("Not https")
        connection.connectTimeout = 15_000
        connection.readTimeout = 20_000
        headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
        try {
            if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
            val bytes = connection.inputStream.use { it.readUpTo(MAX_BYTES + 1) }
            if (bytes.size > MAX_BYTES) throw IOException("Too large")
            return bytes
        } finally {
            connection.disconnect()
        }
    }

    private fun java.io.InputStream.readUpTo(limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (out.size() < limit) {
            val read = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}
