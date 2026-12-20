package com.wallosapp.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/* The administrator's settings for the whole instance. */

/** How a secret that is set reads. It is never shown, and sending it back changes nothing. */
const val STORED_SECRET = "********"

/** Settings by the server's own names. [managed] are fixed by the server's environment, each by the variable named. */
data class AdminSettings(
    val values: Map<String, String>,
    val managed: Map<String, String>,
    val currentVersion: String = "",
    val unusedLogos: Int = 0,
) {
    val latestVersion get() = values["latest_version"].orEmpty()
    val hasUpdate get() = newerVersion(latestVersion, currentVersion)
}

/** Whether "v1.2.3" [other] is later than [than]. */
fun newerVersion(other: String, than: String): Boolean {
    fun parts(version: String) = version.removePrefix("v").split('.').map { it.toIntOrNull() ?: 0 }
    if (other.isBlank() || than.isBlank()) return false
    val a = parts(other)
    val b = parts(than)
    for (index in 0 until maxOf(a.size, b.size)) {
        val difference = a.getOrElse(index) { 0 } - b.getOrElse(index) { 0 }
        if (difference != 0) return difference > 0
    }
    return false
}

private fun JsonObject.strings(): Map<String, String> =
    mapValues { (_, value) -> (value as? JsonPrimitive)?.contentOrNull.orEmpty() }

private fun JsonObject.child(key: String): JsonObject = this[key] as? JsonObject ?: JsonObject(emptyMap())

private fun JsonObject.plain(key: String): String = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()

fun WallosServer.adminSettings(): AdminSettings {
    val answer = client.call("api/admin/get_admin_settings.php")
    // A server from before this was added has no version to report.
    if ("current_version" !in answer) throw ServerException(ServerException.Problem.NOT_WALLOS)
    return AdminSettings(
        values = answer.child("admin_settings").strings(),
        managed = answer.child("managed_fields").strings(),
        currentVersion = answer.plain("current_version"),
        unusedLogos = (answer["unused_logos"] as? JsonPrimitive)?.intOrNull ?: 0,
    )
}

/** Changes only what is given. */
fun WallosServer.saveAdminSettings(changes: Map<String, String>) {
    client.call("api/admin/set_admin_settings.php", changes)
}

/** The single sign-on settings, "oidc_enabled" among them. */
fun WallosServer.oidcSettings(): AdminSettings {
    val answer = client.call("api/admin/get_oidc_settings.php")
    val enabled = (answer["oidc_enabled"] as? JsonPrimitive)?.contentOrNull
    // The client secret comes back as stored; it is no more to be shown than the others.
    val values = answer.child("oidc_settings").strings().toMutableMap()
    if (!values["client_secret"].isNullOrEmpty()) values["client_secret"] = STORED_SECRET
    values["oidc_enabled"] = if (enabled == "1" || enabled == "true") "1" else "0"
    // The list of managed fields is an empty array when there are none.
    val managed = answer.child("managed_fields").strings().toMutableMap()
    managed.remove("enabled")?.let { managed["oidc_enabled"] = it }
    return AdminSettings(values, managed)
}

fun WallosServer.saveOidcSettings(changes: Map<String, String>) {
    client.call("api/admin/set_oidc_settings.php", changes)
}

/** Sends the administrator a test email; [changes] are tried without being saved. */
fun WallosServer.testSmtp(changes: Map<String, String>) {
    client.call("api/admin/test_smtp.php", changes)
}

fun WallosServer.deleteUnusedLogos() {
    client.call("api/admin/delete_unused_logos.php")
}

/** The maintenance jobs of the admin page, with the titles it gives them. */
enum class MaintenanceJob(val id: String, val title: String) {
    CHECK_FOR_UPDATES("checkforupdates", "Check for Updates"),
    SEND_NOTIFICATIONS("sendnotifications", "Send Notifications"),
    SEND_CANCELLATIONS("sendcancellationnotifications", "Send Cancellation Notifications"),
    SEND_PASSWORD_RESETS("sendresetpasswordemails", "Send Password Reset Emails"),
    SEND_VERIFICATIONS("sendverificationemails", "Send Verification Emails"),
    UPDATE_RATES("updateexchange", "Update Exchange Rates"),
    UPDATE_NEXT_PAYMENTS("updatenextpayment", "Update Next Payments"),
    STORE_YEARLY_COST("storetotalyearlycost", "Store Total Yearly Cost"),
    GENERATE_RECOMMENDATIONS("generaterecommendations", "Generate AI Recommendations"),
}

/** Runs it and returns what it printed. Some take minutes. */
fun WallosServer.runJob(job: MaintenanceJob): String =
    client.call("api/admin/run_job.php", mapOf("job" to job.id), patience = 340_000).plain("output")
