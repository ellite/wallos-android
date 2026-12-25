package com.wallosapp.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/*
 * The parts of an account that only exist on a server: profile, two-factor
 * sign-in, notification channels, recommendations and, for the administrator,
 * the other users.
 */

private const val MASK = "********"

private fun JsonObject.text(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
private fun JsonObject.number(key: String): Int = (this[key] as? JsonPrimitive)?.intOrNull ?: 0
private fun JsonObject.objects(key: String): List<JsonObject> = (this[key] as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()
private fun JsonObject.texts(key: String): List<String> =
    (this[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()

/** The server keeps typed text HTML-escaped. */
fun unescapeHtml(text: String): String = text
    .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
    .replace("&#039;", "'").replace("&#39;", "'").replace("&apos;", "'")
    // Last, so an escaped "&lt;" stays as typed.
    .replace("&amp;", "&")

/** The web app's languages, by the code the server stores. */
val SERVER_LANGUAGES = listOf(
    "en" to "English", "ar" to "العربية", "az" to "Azərbaycan dili", "ca" to "Català", "cs" to "Čeština",
    "da" to "Dansk", "de" to "Deutsch", "el" to "Ελληνικά", "es" to "Español", "fr" to "Français", "hi" to "हिन्दी",
    "hu" to "Magyar", "id" to "Bahasa Indonesia", "it" to "Italiano", "ja" to "日本語", "ko" to "한국어",
    "nl" to "Nederlands", "pl" to "Polski", "pt" to "Português", "pt_br" to "Português Brasileiro", "ro" to "Română",
    "ru" to "Русский", "sl" to "Slovenščina", "sr_lat" to "Srpski", "sr" to "Српски", "tr" to "Türkçe",
    "uk" to "Українська", "vi" to "Tiếng Việt", "zh_cn" to "简体中文", "zh_tw" to "繁體中文",
)

data class Account(
    val id: Int,
    val username: String,
    val email: String,
    val firstName: String,
    val lastName: String,
    /** A path below the server's address. */
    val avatar: String,
    val language: String,
    val twoFactor: Boolean,
) {
    val isAdministrator get() = id == 1
}

class Avatars(val builtin: List<String>, val uploaded: List<String>)

fun WallosServer.account(): Account {
    val user = client.call("api/users/get_user.php")["user"] as? JsonObject
        ?: throw ServerException(ServerException.Problem.NOT_WALLOS)
    return Account(
        id = user.number("id"),
        username = unescapeHtml(user.text("username")),
        email = unescapeHtml(user.text("email")),
        firstName = unescapeHtml(user.text("firstname")),
        lastName = unescapeHtml(user.text("lastname")),
        avatar = user.text("avatar"),
        language = user.text("language"),
        twoFactor = user.number("totp_enabled") == 1,
    )
}

/**
 * The server asks for [currentPassword] when the email address or the password
 * changes. A null [newPassword] keeps the password.
 */
fun WallosServer.saveProfile(
    firstName: String,
    lastName: String,
    email: String,
    language: String,
    newPassword: String? = null,
    currentPassword: String = "",
    mainCurrency: Long? = null,
) {
    val fields = buildMap {
        put("firstname", firstName)
        put("lastname", lastName)
        put("email", email)
        put("language", language)
        // The server restates its exchange rates when this changes.
        if (mainCurrency != null) put("main_currency", "$mainCurrency")
        if (newPassword != null) {
            put("password", newPassword)
            put("confirm_password", newPassword)
        }
        if (currentPassword.isNotEmpty()) put("current_password", currentPassword)
    }
    client.call("api/users/set_profile.php", fields)
}

fun WallosServer.avatars(): Avatars {
    val answer = client.call("api/users/get_avatars.php")
    return Avatars(answer.texts("builtin"), answer.texts("uploaded"))
}

fun WallosServer.deleteAvatar(path: String) {
    client.callJson("api/users/delete_avatar.php", buildJsonObject { put("avatar", path.substringAfterLast('/')) })
}

fun WallosServer.chooseAvatar(path: String) {
    client.call("api/users/set_profile.php", mapOf("avatar" to path))
}

fun WallosServer.uploadAvatar(png: ByteArray) {
    client.call("api/users/set_profile.php", upload = Upload("profile_pic", "avatar.png", png))
}

/** A new secret to put into an authenticator app, and the same as an otpauth link. */
class TotpSetup(val secret: String, val link: String)

fun WallosServer.startTwoFactor(): TotpSetup {
    val answer = client.callJson("api/users/set_totp.php", buildJsonObject { put("action", "generate") })
    return TotpSetup(answer.text("secret"), answer.text("qrCodeUrl"))
}

/** Turns it on and returns the backup codes, which are shown once. */
fun WallosServer.enableTwoFactor(secret: String, code: String, password: String): List<String> {
    val answer = client.callJson(
        "api/users/set_totp.php",
        buildJsonObject {
            put("action", "verify")
            put("totpSecret", secret)
            put("totpCode", code)
            put("current_password", password)
        },
    )
    return answer.texts("backupCodes")
}

/** [code] can also be a backup code. */
fun WallosServer.disableTwoFactor(code: String, password: String) {
    client.callJson(
        "api/users/set_totp.php",
        buildJsonObject {
            put("action", "disable")
            put("totpCode", code)
            put("current_password", password)
        },
    )
}

enum class FieldKind { TEXT, NUMBER, SECRET, MULTILINE, SWITCH }

/** [key] is the name the server saves under, [stored] the one it answers with. */
class ChannelField(val key: String, val kind: FieldKind = FieldKind.TEXT, val stored: String = key)

/** The server's notification channels, apart from browser push, which needs a browser. */
enum class Channel(val id: String, val title: String, val fields: List<ChannelField>) {
    EMAIL(
        "email", "Email",
        listOf(
            ChannelField("smtpaddress", stored = "smtp_address"),
            ChannelField("smtpport", FieldKind.NUMBER, "smtp_port"),
            ChannelField("encryption"),
            ChannelField("smtpusername", stored = "smtp_username"),
            ChannelField("smtppassword", FieldKind.SECRET, "smtp_password"),
            ChannelField("fromemail", stored = "from_email"),
            ChannelField("otheremails", stored = "other_emails"),
        ),
    ),
    DISCORD(
        "discord", "Discord",
        listOf(
            ChannelField("url", stored = "webhook_url"),
            ChannelField("bot_username"),
            ChannelField("bot_avatar", stored = "bot_avatar_url"),
        ),
    ),
    GOTIFY(
        "gotify", "Gotify",
        listOf(ChannelField("gotify_url", stored = "url"), ChannelField("token", FieldKind.SECRET), ChannelField("ignore_ssl", FieldKind.SWITCH)),
    ),
    MATTERMOST(
        "mattermost", "Mattermost",
        listOf(ChannelField("webhook_url", FieldKind.SECRET), ChannelField("bot_username"), ChannelField("bot_icon_emoji")),
    ),
    NTFY(
        "ntfy", "ntfy",
        listOf(
            ChannelField("host"), ChannelField("topic"), ChannelField("headers", FieldKind.SECRET),
            ChannelField("ignore_ssl", FieldKind.SWITCH),
        ),
    ),
    PUSHOVER("pushover", "Pushover", listOf(ChannelField("user_key"), ChannelField("token", FieldKind.SECRET))),
    PUSHPLUS("pushplus", "PushPlus", listOf(ChannelField("token", FieldKind.SECRET))),
    SERVERCHAN("serverchan", "ServerChan", listOf(ChannelField("sendkey", FieldKind.SECRET))),
    TELEGRAM("telegram", "Telegram", listOf(ChannelField("bot_token", FieldKind.SECRET), ChannelField("chat_id"))),
    WEBHOOK(
        "webhook", "Webhook",
        listOf(
            ChannelField("webhook_url", stored = "url"),
            ChannelField("headers", FieldKind.SECRET),
            ChannelField("payload", FieldKind.MULTILINE),
            ChannelField("cancelation_payload", FieldKind.MULTILINE),
            ChannelField("ignore_ssl", FieldKind.SWITCH),
        ),
    ),
}

/**
 * A channel as the server has it. [values] are by [ChannelField.key], switches
 * "1" or "0"; secrets are never sent back, only named in [storedSecrets].
 */
class ChannelState(val enabled: Boolean, val values: Map<String, String>, val storedSecrets: Set<String>)

class NotificationSettings(
    val days: Int,
    /** Also send what the budget period will cost when it begins. */
    val periodSummary: Boolean,
    val channels: Map<Channel, ChannelState>,
)

fun WallosServer.notificationSettings(): NotificationSettings {
    val all = client.call("api/notifications/get_notification_settings.php")["notification_settings"] as? JsonObject
        ?: JsonObject(emptyMap())
    return NotificationSettings(
        days = if ("days" in all) all.number("days") else 1,
        periodSummary = all.number("period_summary_at_period_start") == 1,
        channels = Channel.entries.associateWith { channel ->
            val row = all["${channel.id}_notifications"] as? JsonObject ?: JsonObject(emptyMap())
            val secrets = channel.fields.filter { it.kind == FieldKind.SECRET && row.text(it.stored).isNotEmpty() }
            ChannelState(
                enabled = row.number("enabled") == 1,
                values = channel.fields.associate { field ->
                    val value = row.text(field.stored)
                    field.key to if (value == MASK || field.kind == FieldKind.SECRET) "" else unescapeHtml(value)
                },
                storedSecrets = secrets.map { it.key }.toSet(),
            )
        },
    )
}

private fun channelBody(channel: Channel, enabled: Boolean, values: Map<String, String>) = buildJsonObject {
    put("channel", channel.id)
    put("enabled", if (enabled) 1 else 0)
    channel.fields.forEach { field ->
        val value = values[field.key].orEmpty()
        if (field.kind == FieldKind.SWITCH) put(field.key, if (value == "1") 1 else 0) else put(field.key, value)
    }
}

fun WallosServer.saveChannel(channel: Channel, enabled: Boolean, values: Map<String, String>) {
    client.callJson("api/notifications/set_notification_settings.php", channelBody(channel, enabled, values))
}

/** Keeps the saved settings, secrets included. */
fun WallosServer.switchChannel(channel: Channel, enabled: Boolean) {
    client.callJson(
        "api/notifications/set_notification_settings.php",
        buildJsonObject {
            put("channel", channel.id)
            put("enabled", if (enabled) 1 else 0)
        },
    )
}

/** Sends a test message without saving anything. */
fun WallosServer.testChannel(channel: Channel, values: Map<String, String>) {
    client.callJson("api/notifications/test_notification.php", channelBody(channel, true, values))
}

fun WallosServer.saveNotificationDefaults(days: Int, periodSummary: Boolean) {
    client.callJson(
        "api/notifications/set_notification_settings.php",
        buildJsonObject {
            put("channel", "general")
            put("days", days)
            put("period_summary_at_period_start", if (periodSummary) 1 else 0)
        },
    )
}

enum class AiType(val id: String, val title: String, val needsKey: Boolean, val needsHost: Boolean) {
    CHATGPT("chatgpt", "ChatGPT", true, false),
    GEMINI("gemini", "Gemini", true, false),
    OPENROUTER("openrouter", "OpenRouter", true, false),
    OLLAMA("ollama", "Ollama", false, true),
    COMPATIBLE("openai-compatible", "OpenAI compatible", false, true),
}

/** [apiKey] is empty when read; [hasKey] says whether the server holds one, which an empty [apiKey] keeps. */
data class AiProvider(
    val id: Int,
    val type: AiType,
    val model: String,
    val host: String = "",
    val apiKey: String = "",
    val hasKey: Boolean = false,
)

data class Recommendation(val id: Int, val title: String, val description: String, val savings: String)

data class Ai(
    val providers: List<AiProvider>,
    /** Index of the one in use. */
    val active: Int,
    val enabled: Boolean,
    /** manual, weekly or monthly. */
    val schedule: String,
    val recommendations: List<Recommendation>,
)

fun WallosServer.ai(): Ai {
    val answer = client.call("api/ai/get_ai.php")
    val rows = answer.objects("providers").filter { row -> AiType.entries.any { it.id == row.text("type") } }
    val active = rows.indexOfFirst { it.number("selected") == 1 }.coerceAtLeast(0)
    val current = rows.getOrNull(active)
    return Ai(
        providers = rows.map { row ->
            AiProvider(
                id = row.number("id"),
                type = AiType.entries.first { it.id == row.text("type") },
                model = unescapeHtml(row.text("model")),
                host = row.text("url"),
                hasKey = row.text("api_key").isNotEmpty(),
            )
        },
        active = active,
        enabled = current?.number("enabled") == 1,
        schedule = current?.text("run_schedule")?.ifEmpty { null } ?: "manual",
        recommendations = answer.objects("recommendations").map {
            Recommendation(
                it.number("id"), unescapeHtml(it.text("title")),
                unescapeHtml(it.text("description")), unescapeHtml(it.text("savings")),
            )
        },
    )
}

/** Replaces the whole list. */
fun WallosServer.saveAi(providers: List<AiProvider>, active: Int, enabled: Boolean, schedule: String) {
    client.callJson(
        "api/ai/set_ai_settings.php",
        buildJsonObject {
            put("ai_enabled", enabled && providers.isNotEmpty())
            put("ai_run_schedule", schedule)
            if (providers.isNotEmpty()) put("active_provider", active.coerceIn(providers.indices))
            putJsonArray("providers") {
                providers.forEach { provider ->
                    addJsonObject {
                        put("id", provider.id)
                        put("ai_type", provider.type.id)
                        if (provider.apiKey.isNotEmpty() || !provider.hasKey) put("api_key", provider.apiKey)
                        put("model", provider.model)
                        put("ollama_host", provider.host)
                    }
                }
            }
        },
    )
}

fun WallosServer.aiModels(type: AiType, apiKey: String, host: String): List<String> {
    val answer = client.callJson(
        "api/ai/get_models.php",
        buildJsonObject {
            put("type", type.id)
            put("api_key", apiKey)
            put("ollama_host", host)
        },
    )
    // Plain names, or objects naming them.
    return (answer["models"] as? JsonArray).orEmpty().mapNotNull { model ->
        when (model) {
            is JsonPrimitive -> model.contentOrNull
            is JsonObject -> model.text("id").ifEmpty { model.text("name") }.ifEmpty { null }
            else -> null
        }
    }
}

/** Asks the provider for new recommendations, which can take minutes. */
fun WallosServer.generateRecommendations() {
    client.callJson("api/ai/generate_recommendations.php", JsonObject(emptyMap()), patience = 340_000)
}

fun WallosServer.deleteRecommendation(id: Int) {
    client.callJson("api/ai/delete_recommendation.php", buildJsonObject { put("id", id) })
}

data class ServerUser(val id: Int, val username: String, val email: String)

fun WallosServer.users(): List<ServerUser> = client.call("api/admin/get_users.php").objects("users")
    .map { ServerUser(it.number("id"), unescapeHtml(it.text("username")), unescapeHtml(it.text("email"))) }

fun WallosServer.addUser(username: String, email: String, password: String, administratorPassword: String) {
    client.callJson(
        "api/admin/add_user.php",
        buildJsonObject {
            put("username", username)
            put("email", email)
            put("password", password)
            put("current_password", administratorPassword)
        },
    )
}

/** Removes the account with everything in it. */
fun WallosServer.deleteUser(id: Int, administratorPassword: String) {
    client.callJson(
        "api/admin/delete_user.php",
        buildJsonObject {
            put("userId", id)
            put("current_password", administratorPassword)
        },
    )
}

/** The address a calendar app subscribes to. Its token reads the feed and nothing else. */
fun WallosServer.calendarFeedUrl(): String {
    val token = (client.call("api/users/get_calendar_token.php")["token"] as? JsonPrimitive)?.contentOrNull
        ?: throw ServerException(ServerException.Problem.NOT_WALLOS)
    return "${client.baseUrl}/api/subscriptions/get_ical_feed.php?token=$token"
}

/** A new API key for the account. The one this server was reached with stops working. */
fun WallosServer.newApiKey(password: String): String =
    (client.callJson("api/users/regenerate_api_key.php", buildJsonObject { put("current_password", password) })["apiKey"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
        ?: throw ServerException(ServerException.Problem.NOT_WALLOS)

/** The account and everything in it, for good. */
fun WallosServer.deleteAccount(id: Int, password: String) {
    client.callJson(
        "api/users/delete_account.php",
        buildJsonObject {
            put("userId", id)
            put("current_password", password)
        },
    )
}
