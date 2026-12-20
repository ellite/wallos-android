package com.wallosapp.core

import java.io.IOException
import java.net.URLEncoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** How much of a plan's monthly allowance is gone. */
data class Usage(val used: Int, val total: Int)

private fun JsonObject.number(key: String) = (this[key] as? JsonPrimitive)?.intOrNull

/** What APILayer says in its answer's headers; null when it does not. */
fun usageFromLimits(limit: String?, remaining: String?): Usage? {
    val total = limit?.trim()?.toIntOrNull() ?: return null
    val left = remaining?.trim()?.toIntOrNull() ?: return null
    return if (total > 0) Usage((total - left).coerceAtLeast(0), total) else null
}

/** This month's searches of a SerpAPI key, which costs none to ask. */
fun googleUsage(key: String, fetch: Fetch): Usage? {
    val text = fetch.get("https://serpapi.com/account?api_key=${URLEncoder.encode(key, "UTF-8")}", emptyMap())
    val answer = runCatching { Json.parseToJsonElement(text) as JsonObject }.getOrNull() ?: throw IOException("Not JSON")
    val total = answer.number("searches_per_month") ?: return null
    return Usage(answer.number("this_month_usage") ?: 0, total).takeIf { total > 0 }
}

private fun WallosServer.usage(path: String): Usage? = try {
    val answer = client.call(path)
    val total = answer.number("total")
    total?.takeIf { it > 0 }?.let { Usage(answer.number("used") ?: 0, it) }
} catch (error: ServerException) {
    // "No" is how the server says there is nothing to report; older ones lack the page.
    if (error.problem == ServerException.Problem.REFUSED || error.problem == ServerException.Problem.TOO_OLD) null else throw error
}

fun WallosServer.rateUsage(): Usage? = usage("api/fixer/get_usage.php")

fun WallosServer.googleSearchUsage(): Usage? = usage("api/logos/get_search_usage.php")

/** Rewrites the category names in the account's language with its AI provider, which can take minutes. */
fun WallosServer.translateCategories() {
    client.callJson("api/ai/translate_categories.php", JsonObject(emptyMap()), patience = 340_000)
}
