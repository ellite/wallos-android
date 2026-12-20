package com.wallosapp.core

import java.io.OutputStream
import java.io.InputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * Why talking to the server failed. [message] is the server's own words where it
 * gave any, and [code] its name for the refusal, where it has one.
 */
class ServerException(val problem: Problem, message: String? = null, val code: String? = null) :
    Exception(message ?: problem.name) {
    enum class Problem { ADDRESS, HEADER, UNREACHABLE, REDIRECTED, BLOCKED, NOT_WALLOS, TOO_OLD, KEY_REJECTED, REFUSED }
}

private const val MAX_RESPONSE = 25 * 1024 * 1024

/** The address as typed, made into the base of an installation: https unless said otherwise. */
fun normalizeServerUrl(input: String): String {
    var text = input.trim()
    if (text.isEmpty()) throw ServerException(ServerException.Problem.ADDRESS)
    if (!text.contains("://")) text = "https://$text"
    val uri = runCatching { URI(text) }.getOrNull()
    val scheme = uri?.scheme?.lowercase()
    if (uri == null || (scheme != "http" && scheme != "https") || uri.host.isNullOrEmpty() || uri.userInfo != null) {
        throw ServerException(ServerException.Problem.ADDRESS)
    }
    // A pasted page address still points at the installation.
    val path = uri.rawPath.orEmpty().replace(Regex("[^/]*\\.php$"), "").trimEnd('/')
    val port = if (uri.port > 0) ":${uri.port}" else ""
    return "$scheme://${uri.host}$port$path"
}

/** One the owner's proxy or gateway wants on every request. */
data class Header(val name: String, val value: String)

/** Set by the app itself, or what would change the shape of the request. */
private val RESERVED = setOf("host", "content-length", "content-type", "transfer-encoding", "connection", "x-api-key")
private val HEADER_NAME = Regex("[A-Za-z0-9!#$%&'*+.^_`|~-]+")

/** Trimmed, without the empty ones. Throws, naming the first that cannot be sent. */
fun checkHeaders(headers: List<Header>): List<Header> = headers
    .map { Header(it.name.trim().removeSuffix(":"), it.value.trim()) }
    .filterNot { it.name.isEmpty() && it.value.isEmpty() }
    .onEach { header ->
        val sendable = HEADER_NAME.matches(header.name) && header.name.lowercase() !in RESERVED &&
            header.value.all { it == '\t' || it in ' '..'~' }
        if (!sendable) throw ServerException(ServerException.Problem.HEADER, header.name)
    }

/** One per line, for storing; [checkHeaders] has seen to it that neither part holds a line break. */
fun encodeHeaders(headers: List<Header>): String = headers.joinToString("\n") { "${it.name}:${it.value}" }

fun decodeHeaders(text: String): List<Header> =
    text.lines().filter { ':' in it }.map { Header(it.substringBefore(':'), it.substringAfter(':')) }

class Upload(val field: String, val fileName: String, val bytes: ByteArray)

/** Blocking calls to one Wallos installation; run them off the main thread. */
class ServerClient(
    val baseUrl: String,
    private val apiKey: String,
    private val headers: List<Header> = emptyList(),
) {

    /** A form POST, so the key stays out of addresses and access logs. */
    fun call(path: String, fields: Map<String, String> = emptyMap(), upload: Upload? = null, patience: Int = 60_000): JsonObject {
        val all = fields + ("api_key" to apiKey)
        return if (upload == null) {
            val body = all.entries.joinToString("&") { (key, value) -> "${encode(key)}=${encode(value)}" }
            answer(path, "application/x-www-form-urlencoded", body.toByteArray(), patience = patience)
        } else {
            val boundary = "wallos-${System.nanoTime()}"
            val out = ByteArrayOutputStream()
            fun write(text: String) = out.write(text.toByteArray())
            all.forEach { (key, value) ->
                write("--$boundary\r\nContent-Disposition: form-data; name=\"$key\"\r\n\r\n$value\r\n")
            }
            write("--$boundary\r\nContent-Disposition: form-data; name=\"${upload.field}\"; filename=\"${upload.fileName}\"\r\n")
            write("Content-Type: application/octet-stream\r\n\r\n")
            out.write(upload.bytes)
            write("\r\n--$boundary--\r\n")
            answer(path, "multipart/form-data; boundary=$boundary", out.toByteArray())
        }
    }

    /** [patience] is how long to wait for an answer, in milliseconds. */
    fun callJson(path: String, body: JsonObject, patience: Int = 60_000): JsonObject =
        answer(path, "application/json", body.toString().toByteArray(), keyHeader = true, patience = patience)

    /** A form POST with the key in the header, for a form that has an api_key of its own. */
    fun callKeyed(path: String, fields: Map<String, String>): JsonObject {
        val body = fields.entries.joinToString("&") { (key, value) -> "${encode(key)}=${encode(value)}" }
        return answer(path, "application/x-www-form-urlencoded", body.toByteArray(), keyHeader = true)
    }

    /** [call] for the searches, whose answers do not say "success" when they work. */
    fun search(path: String): JsonObject =
        answer(path, "application/x-www-form-urlencoded", "api_key=${encode(apiKey)}".toByteArray(), plain = true)

    /** A file the web app serves, or null when there is none. */
    fun download(path: String): ByteArray? = try {
        val connection = open(path)
        try {
            if (connection.responseCode == 200) connection.inputStream.use(::read) else null
        } finally {
            connection.disconnect()
        }
    } catch (error: IOException) {
        null
    }

    /**
     * A form POST answered by a file, written to [out] as it arrives. A refusal
     * comes as JSON instead and is thrown, with nothing written.
     */
    fun saveFile(path: String, fields: Map<String, String>, out: OutputStream) {
        val body = (fields + ("api_key" to apiKey)).entries
            .joinToString("&") { (key, value) -> "${encode(key)}=${encode(value)}" }.toByteArray()
        transfer(path, "application/x-www-form-urlencoded", patience = 600_000, send = { it.write(body) }) { connection ->
            if (connection.responseCode == 200 && connection.contentType.orEmpty().startsWith("application/zip")) {
                connection.inputStream.use { it.copyTo(out) }
            } else {
                parse(connection)
            }
        }
    }

    /** A multipart POST of a file too large to hold in memory. */
    fun sendFile(path: String, fields: Map<String, String>, fileName: String, input: InputStream): JsonObject {
        val boundary = "wallos-${System.nanoTime()}"
        return transfer(
            path, "multipart/form-data; boundary=$boundary", patience = 600_000,
            send = { out ->
                fun write(text: String) = out.write(text.toByteArray())
                (fields + ("api_key" to apiKey)).forEach { (key, value) ->
                    write("--$boundary\r\nContent-Disposition: form-data; name=\"$key\"\r\n\r\n$value\r\n")
                }
                write("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$fileName\"\r\n")
                write("Content-Type: application/octet-stream\r\n\r\n")
                input.copyTo(out)
                write("\r\n--$boundary--\r\n")
            },
        ) { parse(it) }
    }

    private fun <T> transfer(
        path: String, type: String, patience: Int, send: (OutputStream) -> Unit, receive: (HttpURLConnection) -> T,
    ): T = try {
        val connection = open(path)
        connection.readTimeout = patience
        try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", type)
            // Not held in memory first.
            connection.setChunkedStreamingMode(0)
            connection.outputStream.use(send)
            receive(connection)
        } finally {
            connection.disconnect()
        }
    } catch (error: IOException) {
        throw ServerException(ServerException.Problem.UNREACHABLE, error.message)
    }

    private fun parse(connection: HttpURLConnection): JsonObject {
        val status = connection.responseCode
        val stream = if (status < 400) connection.inputStream else connection.errorStream
        val text = stream?.use(::read)?.decodeToString().orEmpty()
        return judge(status, connection.getHeaderField("Location"), text, plain = false)
    }

    private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")

    private fun open(path: String): HttpURLConnection {
        val connection = URI("$baseUrl/$path").toURL().openConnection() as HttpURLConnection
        // The key and headers must never follow a redirect to somewhere else.
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 15_000
        connection.readTimeout = 60_000
        connection.setRequestProperty("User-Agent", "Wallos-Android")
        headers.forEach { connection.setRequestProperty(it.name, it.value) }
        return connection
    }

    private fun read(input: java.io.InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(32 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return out.toByteArray()
            out.write(buffer, 0, count)
            if (out.size() > MAX_RESPONSE) throw IOException("Response too large")
        }
    }

    private fun answer(
        path: String, type: String, body: ByteArray, keyHeader: Boolean = false, patience: Int = 60_000,
        plain: Boolean = false,
    ): JsonObject {
        val status: Int
        val text: String
        var location: String? = null
        try {
            val connection = open(path)
            connection.readTimeout = patience
            try {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", type)
                if (keyHeader && apiKey.isNotEmpty()) connection.setRequestProperty("X-API-Key", apiKey)
                connection.setFixedLengthStreamingMode(body.size)
                connection.outputStream.use { it.write(body) }
                status = connection.responseCode
                location = connection.getHeaderField("Location")
                val stream = if (status < 400) connection.inputStream else connection.errorStream
                text = stream?.use(::read)?.decodeToString().orEmpty()
            } finally {
                connection.disconnect()
            }
        } catch (error: IOException) {
            throw ServerException(ServerException.Problem.UNREACHABLE, error.message)
        }
        return judge(status, location, text, plain)
    }

    private fun judge(status: Int, location: String?, text: String, plain: Boolean): JsonObject {
        if (status in 300..399) throw ServerException(ServerException.Problem.REDIRECTED, location)
        if (status == 404) throw ServerException(ServerException.Problem.TOO_OLD)
        val json = runCatching { Json.parseToJsonElement(text) as JsonObject }.getOrNull()
            ?: throw ServerException(
                // A page instead of an answer, from whatever stands in front of Wallos.
                if (status == 401 || status == 403) ServerException.Problem.BLOCKED else ServerException.Problem.NOT_WALLOS,
                "HTTP $status",
            )
        if (plain && "success" !in json) return json
        if ((json["success"] as? JsonPrimitive)?.booleanOrNull != true) {
            val title = (json["title"] as? JsonPrimitive)?.content
            val reason = (json["message"] as? JsonPrimitive)?.content ?: title
            // How the API's endpoints, old and new, word a key they do not take.
            val problem = if (title == "Invalid API key" || title == "Missing API key" || reason == "Invalid API key.") {
                ServerException.Problem.KEY_REJECTED
            } else {
                ServerException.Problem.REFUSED
            }
            throw ServerException(problem, reason, (json["code"] as? JsonPrimitive)?.content)
        }
        return json
    }
}
