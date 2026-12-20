package com.wallosapp.core

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The server's providers, numbered as it numbers them. */
enum class RateProvider(val id: Int, val label: String, val needsKey: Boolean) {
    FIXER(0, "Fixer.io", true),
    APILAYER(1, "APILayer.com", true),
    FRANKFURTER(2, "Frankfurter", false),
    ALLRATESTODAY(3, "AllRatesToday", false);

    companion object {
        fun fromId(id: Int?) = entries.firstOrNull { it.id == id }
    }
}

class RateException(message: String?) : Exception(message)

data class HttpAnswer(val status: Int, val body: String, val usage: Usage? = null)

fun httpGet(url: String, headers: Map<String, String>): HttpAnswer {
    val connection = URI(url).toURL().openConnection() as HttpURLConnection
    return try {
        // A key must not follow a redirect somewhere else.
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.setRequestProperty("User-Agent", "Wallos-Android")
        headers.forEach(connection::setRequestProperty)
        val status = connection.responseCode
        val stream = if (status < 400) connection.inputStream else connection.errorStream
        val usage = usageFromLimits(
            connection.getHeaderField("x-ratelimit-limit-month"), connection.getHeaderField("x-ratelimit-remaining-month"),
        )
        HttpAnswer(status, stream?.use { it.readNBytesCompat(1024 * 1024) }.orEmpty(), usage)
    } finally {
        connection.disconnect()
    }
}

private fun java.io.InputStream.readNBytesCompat(limit: Int): String {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (out.size() < limit) {
        val count = read(buffer)
        if (count < 0) break
        out.write(buffer, 0, count)
    }
    return out.toString("UTF-8")
}

/**
 * Today's rates as units per one [base], for those of [codes] the provider
 * prices. Blocking. Only currency codes, and a key if there is one, are sent.
 */
fun fetchRates(
    provider: RateProvider,
    base: String,
    codes: List<String>,
    key: String = "",
    onUsage: (Usage) -> Unit = {},
    get: (String, Map<String, String>) -> HttpAnswer = ::httpGet,
): Map<String, Double> {
    val code = Regex("^[A-Za-z]{3}$")
    // One malformed code would get the whole request refused.
    var asked = codes.map { it.uppercase() }.filter(code::matches).distinct()
    val main = base.uppercase()
    if (!code.matches(main) || asked.isEmpty()) throw RateException(null)
    fun encode(text: String) = URLEncoder.encode(text, "UTF-8")

    fun request(url: String, headers: Map<String, String> = emptyMap()): Pair<Int, Any?> = try {
        val answer = get(url, headers)
        answer.usage?.let(onUsage)
        answer.status to runCatching { Json.parseToJsonElement(answer.body) }.getOrNull()
    } catch (error: IOException) {
        throw RateException(null)
    }

    fun reason(body: Any?): String? {
        val json = body as? JsonObject ?: return null
        val error = json["error"] as? JsonObject
        return ((json["message"] ?: error?.get("info")) as? JsonPrimitive)?.content
    }

    fun table(rates: Any?): Map<String, Double> = (rates as? JsonObject).orEmpty()
        .mapNotNull { (name, value) -> (value as? JsonPrimitive)?.content?.toDoubleOrNull()?.let { name.uppercase() to it } }
        .toMap()

    val rates: Map<String, Double> = when (provider) {
        RateProvider.FRANKFURTER -> {
            fun url() = "https://api.frankfurter.dev/v2/rates?base=$main&quotes=" + encode(asked.joinToString(","))
            var (status, body) = request(url())
            if (status == 422) {
                // It names the codes it will not take; ask again without them.
                val refused = reason(body)?.substringAfter("invalid currency:", "")
                    ?.split(",")?.map { it.trim().uppercase() }.orEmpty()
                val rest = asked - refused.toSet()
                if (rest.isNotEmpty() && rest.size < asked.size) {
                    asked = rest
                    request(url()).let { status = it.first; body = it.second }
                }
            }
            (body as? JsonArray)?.mapNotNull { row ->
                val record = row as? JsonObject ?: return@mapNotNull null
                val quote = (record["quote"] as? JsonPrimitive)?.content ?: return@mapNotNull null
                val rate = (record["rate"] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: return@mapNotNull null
                quote.uppercase() to rate
            }?.toMap()?.takeIf { it.isNotEmpty() } ?: throw RateException(reason(body))
        }
        RateProvider.ALLRATESTODAY -> {
            val (_, body) = request("https://allratestoday.com/api/open/latest/$main")
            val json = body as? JsonObject
            if ((json?.get("result") as? JsonPrimitive)?.content != "success") throw RateException(reason(body))
            table(json["rates"])
        }
        RateProvider.FIXER, RateProvider.APILAYER -> {
            // These price in euros whatever is asked, so everything is restated.
            val symbols = encode((asked + main).distinct().joinToString(","))
            val (_, body) = if (provider == RateProvider.FIXER) {
                request("https://data.fixer.io/api/latest?access_key=${encode(key)}&base=EUR&symbols=$symbols")
            } else {
                request("https://api.apilayer.com/fixer/latest?base=EUR&symbols=$symbols", mapOf("apikey" to key))
            }
            val euro = table((body as? JsonObject)?.get("rates"))
            val own = euro[main]?.takeIf { it > 0 } ?: throw RateException(reason(body))
            euro.mapValues { it.value / own }
        }
    }

    val wanted = asked.toSet()
    val result = rates.filter { it.key in wanted && it.value > 0 && it.value.isFinite() }
    if (result.isEmpty()) throw RateException(null)
    return result + (main to 1.0)
}
