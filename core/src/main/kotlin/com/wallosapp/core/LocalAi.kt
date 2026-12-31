package com.wallosapp.core

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/*
 * The AI recommendations of a standalone app: the same prompt and the same
 * providers as the server's, asked from the device.
 */

/** [message] is what the provider said, or what was wrong, in English. */
class AiException(val reason: Reason, message: String? = null) : Exception(message) {
    enum class Reason { SETTINGS, UNREACHABLE, PROVIDER, UNREADABLE }
}

/** What the model is told about one active subscription. */
data class AiSubscription(val name: String, val price: Double, val currencyCode: String, val cycle: Cycle, val frequency: Int, val category: String, val payer: String)

data class NewRecommendation(val title: String, val description: String, val savings: String)

class AiRequest(val url: String, val headers: Map<String, String>, val body: String?)

class AiAnswer(val status: Int, val body: String)

private fun frequencyText(cycle: Cycle, frequency: Int): String {
    if (cycle == Cycle.ONE_TIME) return "One-time purchase (lifetime)"
    val unit = when (cycle) {
        Cycle.DAYS -> "day"
        Cycle.WEEKS -> "week"
        Cycle.MONTHS -> "month"
        Cycle.YEARS -> "year"
        Cycle.ONE_TIME -> "unit" // Returned above.
    }
    return if (frequency == 1) "Every $unit" else "Every $frequency ${unit}s"
}

private fun priceText(price: Double, code: String): String {
    val rounded = Math.round(price * 100) / 100.0
    // PHP prints 5.0 as 5.
    val number = if (rounded == Math.floor(rounded) && !rounded.isInfinite()) rounded.toLong().toString() else rounded.toString()
    return if (code.isEmpty()) number else "$number $code"
}

/** The server's prompt, with the subscriptions as the same JSON list. */
fun aiPrompt(subscriptions: List<AiSubscription>, languageName: String): String {
    val list = buildJsonArray {
        subscriptions.forEach {
            add(
                buildJsonObject {
                    put("name", it.name)
                    put("price", priceText(it.price, it.currencyCode))
                    put("frequency", frequencyText(it.cycle, it.frequency))
                    put("category", it.category)
                    put("payer", it.payer)
                },
            )
        }
    }
    return """You are a helpful assistant designed to help users save money on digital subscriptions.

The user has shared a list of their active subscriptions across household members. For each subscription, you are given:
- Name of the service
- Price (in original currency)
- Payment frequency (e.g., every month, every year, etc.) — entries marked "One-time purchase (lifetime)" are perpetual licenses already paid for, not recurring costs
- Category
- Payer (which household member pays for it)

Analyze the data and give 3 to 7 smart and specific recommendations to reduce subscription costs. If possible, include estimated savings for each suggestion.

Follow these guidelines:
- Do NOT suggest switching to family or group plans unless two or more different household members are paying for the same or similar service.
- Recognize known feature overlaps, such as:
• YouTube Premium includes YouTube Music.
• Amazon Prime includes Prime Video.
• Google One, iCloud+, and Proton all offer cloud storage.
• Real Debrid, All Debrid, and Premiumize offer similar download capabilities.
- Suggest rotating or cancelling subscriptions that serve similar purposes (e.g. multiple streaming or IPTV services).
- Recommend switching from monthly to yearly plans only if it provides clear savings and the user is likely to keep the service long-term.
- Suggest looking for promo or new customer deals if a service appears overpriced.
- Only recommend cancelling rarely used services if they do not provide unique value.
- Do NOT suggest cancelling or changing one-time purchases (lifetime licenses) — they are already paid for and have no ongoing cost.

Return the result as a JSON array. Each item in the array should have:
- "title": a short summary of the suggestion
- "description": a longer explanation with reasoning
- "savings": a rough estimate like "10 EUR/month" or "60 EUR/year" (if possible)

If possible, all text should be in the user's language: $languageName. Otherwise, use English.

Do not include any other text, just the JSON output. Absolutely no additional comments or explanations.

Here is the user's data:

""" + Json { prettyPrint = true }.encodeToString(JsonArray.serializer(), list)
}

private val json = Json { ignoreUnknownKeys = true }

private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")

private fun address(host: String): String {
    val trimmed = host.trim()
    val scheme = trimmed.substringBefore("://", "").lowercase()
    if (scheme != "http" && scheme != "https" || trimmed.substringAfter("://").isBlank()) {
        throw AiException(AiException.Reason.SETTINGS, "Invalid host")
    }
    return trimmed.trimEnd('/')
}

private fun jsonHeaders(key: String = "") = buildMap {
    put("Content-Type", "application/json")
    if (key.isNotEmpty()) put("Authorization", "Bearer $key")
}

/** One question for the model, as the provider wants it. */
fun aiCompletionRequest(type: AiType, model: String, host: String, key: String, prompt: String): AiRequest {
    if (model.isBlank()) throw AiException(AiException.Reason.SETTINGS, "No model")
    if (type.needsKey && key.isBlank()) throw AiException(AiException.Reason.SETTINGS, "No API key")
    fun chat() = buildJsonObject {
        put("model", model)
        putJsonArray("messages") { add(buildJsonObject { put("role", "user"); put("content", prompt) }) }
    }
    return when (type) {
        AiType.OLLAMA -> AiRequest(
            address(host) + "/api/generate", jsonHeaders(),
            buildJsonObject { put("model", model); put("prompt", prompt); put("stream", false) }.toString(),
        )
        AiType.COMPATIBLE -> AiRequest(
            address(host) + "/chat/completions", jsonHeaders(key),
            JsonObject(chat() + ("stream" to JsonPrimitive(false))).toString(),
        )
        AiType.CHATGPT -> AiRequest("https://api.openai.com/v1/chat/completions", jsonHeaders(key), chat().toString())
        AiType.OPENROUTER -> AiRequest("https://openrouter.ai/api/v1/chat/completions", jsonHeaders(key), chat().toString())
        AiType.GEMINI -> AiRequest(
            "https://generativelanguage.googleapis.com/v1beta/models/${encode(model)}:generateContent?key=${encode(key)}",
            jsonHeaders(),
            buildJsonObject {
                putJsonArray("contents") {
                    add(buildJsonObject { putJsonArray("parts") { add(buildJsonObject { put("text", prompt) }) } })
                }
            }.toString(),
        )
    }
}

fun aiModelsRequest(type: AiType, host: String, key: String): AiRequest {
    if (type.needsKey && key.isBlank()) throw AiException(AiException.Reason.SETTINGS, "No API key")
    return when (type) {
        AiType.CHATGPT -> AiRequest("https://api.openai.com/v1/models", jsonHeaders(key), null)
        AiType.OPENROUTER -> AiRequest("https://openrouter.ai/api/v1/models", jsonHeaders(key), null)
        AiType.GEMINI -> AiRequest("https://generativelanguage.googleapis.com/v1beta/models?key=${encode(key)}", jsonHeaders(), null)
        AiType.OLLAMA -> AiRequest(address(host) + "/api/tags", jsonHeaders(), null)
        AiType.COMPATIBLE -> AiRequest(address(host) + "/models", jsonHeaders(key), null)
    }
}

/** A provider's own message for what went wrong, when it gave one. */
private fun providerMessage(reply: JsonElement?): String? {
    val error = (reply as? JsonObject)?.get("error")
    return when (error) {
        is JsonPrimitive -> error.contentOrNull?.trim()
        is JsonObject -> (error["message"] as? JsonPrimitive)?.contentOrNull?.trim()
        else -> null
    }?.takeIf { it.isNotEmpty() }?.take(500)
}

private fun parse(body: String): JsonElement? = runCatching { json.parseToJsonElement(body) }.getOrNull()

private fun check(answer: AiAnswer, reply: JsonElement?) {
    val message = providerMessage(reply)
    if (answer.status !in 200..299 || message != null) {
        val tail = (reply as? JsonObject)?.get("message")?.let { (it as? JsonPrimitive)?.contentOrNull }
        throw AiException(AiException.Reason.PROVIDER, "HTTP ${answer.status}" + (message ?: tail)?.let { ": $it" }.orEmpty())
    }
}

private fun text(content: JsonElement?): String? = when (content) {
    is JsonPrimitive -> content.contentOrNull
    // Some providers answer in parts.
    is JsonArray -> content.mapNotNull { ((it as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull }.joinToString("").ifEmpty { null }
    else -> null
}

/** What the model wrote. */
fun aiCompletionText(type: AiType, answer: AiAnswer): String {
    val reply = parse(answer.body) ?: throw AiException(AiException.Reason.UNREADABLE)
    check(answer, reply)
    val root = reply as? JsonObject
    val found = when (type) {
        AiType.GEMINI -> (((root?.get("candidates") as? JsonArray)?.firstOrNull() as? JsonObject)
            ?.get("content") as? JsonObject)?.get("parts").let { (it as? JsonArray)?.firstOrNull() as? JsonObject }
            ?.get("text").let { (it as? JsonPrimitive)?.contentOrNull }
        AiType.OLLAMA -> (root?.get("response") as? JsonPrimitive)?.contentOrNull
        else -> text((((root?.get("choices") as? JsonArray)?.firstOrNull() as? JsonObject)?.get("message") as? JsonObject)?.get("content"))
    }
    return found ?: throw AiException(AiException.Reason.UNREADABLE)
}

fun aiModelNames(type: AiType, answer: AiAnswer): List<String> {
    val reply = parse(answer.body)
    check(answer, reply)
    val root = reply as? JsonObject ?: throw AiException(AiException.Reason.UNREADABLE)
    fun names(key: String, name: (JsonObject) -> String?) =
        (root[key] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.let(name) }
    fun JsonObject.field(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
    val found = when {
        type == AiType.GEMINI -> names("models") { it.field("name")?.removePrefix("models/") }
        root["data"] is JsonArray -> names("data") { it.field("id") }
        else -> names("models") { it.field("name") }
    }
    return found ?: throw AiException(AiException.Reason.UNREADABLE)
}

/** The first complete JSON array or object in what the model wrote, which may come in a code fence or with remarks. */
private fun firstJson(text: String): JsonElement? {
    val cleaned = text.trim().replace(Regex("^```(?:json)?\\s*", RegexOption.IGNORE_CASE), "").replace(Regex("\\s*```$"), "").trim()
    parse(cleaned)?.takeIf { it is JsonArray || it is JsonObject }?.let { return it }
    var start = -1
    var depth = 0
    var inString = false
    var escaped = false
    for ((index, char) in cleaned.withIndex()) {
        if (start < 0) {
            if (char == '{' || char == '[') {
                start = index
                depth = 1
                inString = false
                escaped = false
            }
            continue
        }
        if (inString) {
            if (escaped) escaped = false else if (char == '\\') escaped = true else if (char == '"') inString = false
            continue
        }
        when (char) {
            '"' -> inString = true
            '{', '[' -> depth++
            '}', ']' -> if (--depth == 0) {
                parse(cleaned.substring(start, index + 1))?.let { return it }
                start = -1
            }
        }
    }
    return null
}

/** Reads the recommendations out of the model's text, leaving out what has no title or description. */
fun aiRecommendations(text: String): List<NewRecommendation> {
    val parsed = firstJson(text)
    val list = when (parsed) {
        is JsonArray -> parsed
        is JsonObject -> parsed["recommendations"] as? JsonArray
        else -> null
    } ?: throw AiException(AiException.Reason.UNREADABLE)
    fun JsonObject.field(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
    return list.mapNotNull { item ->
        val row = item as? JsonObject ?: return@mapNotNull null
        NewRecommendation(row.field("title"), row.field("description"), row.field("savings"))
            .takeIf { it.title.isNotEmpty() && it.description.isNotEmpty() }
    }.also { if (it.isEmpty()) throw AiException(AiException.Reason.UNREADABLE) }
}

/** Blocking. Waits as long as a local model may need. */
fun aiSend(request: AiRequest, patienceMillis: Int = 300_000): AiAnswer {
    val connection = URI(request.url).toURL().openConnection() as HttpURLConnection
    return try {
        // A key must not follow a redirect somewhere else.
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 15_000
        connection.readTimeout = patienceMillis
        connection.setRequestProperty("User-Agent", "Wallos-Android")
        request.headers.forEach(connection::setRequestProperty)
        if (request.body != null) {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.outputStream.use { it.write(request.body.toByteArray()) }
        }
        val status = connection.responseCode
        val stream = if (status < 400) connection.inputStream else connection.errorStream
        AiAnswer(status, stream?.use { it.readBytes().decodeToString() }.orEmpty())
    } catch (error: IOException) {
        throw AiException(AiException.Reason.UNREACHABLE, error.message)
    } finally {
        connection.disconnect()
    }
}

fun aiRecommend(
    type: AiType, model: String, host: String, key: String, prompt: String,
    send: (AiRequest) -> AiAnswer = { aiSend(it) },
): List<NewRecommendation> =
    aiRecommendations(aiCompletionText(type, send(aiCompletionRequest(type, model, host, key, prompt))))

fun aiListModels(type: AiType, host: String, key: String, send: (AiRequest) -> AiAnswer = { aiSend(it, 60_000) }): List<String> =
    aiModelNames(type, send(aiModelsRequest(type, host, key)))
