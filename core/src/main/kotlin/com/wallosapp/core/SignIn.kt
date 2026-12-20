package com.wallosapp.core

import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** Ways of trading a person's sign-in for the account's API key. */

/** [ssoName] is null where there is no single sign-on. */
data class LoginOptions(
    val passwordLogin: Boolean,
    val ssoName: String?,
    /** Whether the login page offers a new account and a forgotten password. */
    val registration: Boolean = false,
    val passwordReset: Boolean = false,
    /** A server nobody has registered on yet: the login page sends everyone to registration. */
    val noUsers: Boolean = false,
)

/** What the server's login page would offer. */
fun loginOptions(baseUrl: String, headers: List<Header>): LoginOptions {
    val answer = ServerClient(baseUrl, "", headers).callJson("api/users/login_options.php", JsonObject(emptyMap()))
    return LoginOptions(
        passwordLogin = (answer["password_login"] as? JsonPrimitive)?.booleanOrNull != false,
        ssoName = (answer["sso_name"] as? JsonPrimitive)?.contentOrNull?.let(::unescapeHtml),
        registration = (answer["registration"] as? JsonPrimitive)?.booleanOrNull == true,
        passwordReset = (answer["password_reset"] as? JsonPrimitive)?.booleanOrNull == true,
        noUsers = (answer["no_users"] as? JsonPrimitive)?.booleanOrNull == true,
    )
}

/** What the registration page asks for. */
data class Registration(
    val username: String,
    val firstName: String,
    val lastName: String,
    val email: String,
    val password: String,
    val confirmPassword: String,
    val currencyCode: String,
    val language: String,
)

/**
 * Registers as the web page does. True when the email address must be confirmed
 * before signing in. Refusals carry the code from api/users/register.php.
 */
fun register(baseUrl: String, headers: List<Header>, registration: Registration): Boolean {
    val answer = ServerClient(baseUrl, "", headers).callJson("api/users/register.php", buildJsonObject {
        put("username", registration.username.trim())
        put("firstname", registration.firstName.trim())
        put("lastname", registration.lastName.trim())
        put("email", registration.email.trim())
        put("password", registration.password)
        put("confirm_password", registration.confirmPassword)
        put("main_currency", registration.currencyCode)
        put("language", registration.language)
    })
    return (answer["require_validation"] as? JsonPrimitive)?.booleanOrNull == true
}

/**
 * Trades a password for the key. [totpCode] is empty unless the server asks: it
 * then refuses with the code "totp_required".
 */
fun signIn(baseUrl: String, headers: List<Header>, username: String, password: String, totpCode: String = ""): String =
    keyFrom(baseUrl, headers, "api/users/login.php", buildJsonObject {
        put("username", username)
        put("password", password)
        if (totpCode.isNotBlank()) put("totp_code", totpCode.trim())
    })

/**
 * A sign-in in the browser, for single sign-on. [verifier] stays in the app; the
 * browser only carries its hash, so nobody who sees the way back can use it.
 */
class BrowserSignIn(val verifier: String, val state: String) {
    fun url(baseUrl: String): String {
        val hash = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray())
        return "$baseUrl/app_login.php?challenge=${encoded(hash)}&state=${URLEncoder.encode(state, "UTF-8")}&sso=1"
    }

    companion object {
        fun create() = BrowserSignIn(random(), random())

        private fun random() = encoded(ByteArray(32).also { SecureRandom().nextBytes(it) })
    }
}

private fun encoded(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

/** Trades the code the browser came back with for the key. */
fun exchangeSignInCode(baseUrl: String, headers: List<Header>, code: String, verifier: String): String =
    keyFrom(baseUrl, headers, "api/users/app_token.php", buildJsonObject {
        put("code", code)
        put("verifier", verifier)
    })

private fun keyFrom(baseUrl: String, headers: List<Header>, path: String, body: JsonObject): String {
    val answer = ServerClient(baseUrl, "", headers).callJson(path, body)
    return (answer["api_key"] as? JsonPrimitive)?.content?.takeIf { it.isNotEmpty() }
        ?: throw ServerException(ServerException.Problem.NOT_WALLOS)
}
