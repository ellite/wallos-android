@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import androidx.compose.foundation.layout.fillMaxSize
import kotlinx.coroutines.launch
import java.time.LocalDate
import com.wallosapp.core.ServerException
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.LoadingIndicator
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.wallosapp.android.R
import com.wallosapp.core.AdminSettings
import com.wallosapp.core.MaintenanceJob
import com.wallosapp.core.STORED_SECRET
import com.wallosapp.core.adminSettings
import com.wallosapp.core.deleteUnusedLogos
import com.wallosapp.core.oidcSettings
import com.wallosapp.core.runJob
import com.wallosapp.core.saveAdminSettings
import com.wallosapp.core.saveOidcSettings
import com.wallosapp.core.testSmtp

/** The sections of the web app's admin page, in its order. */
enum class AdminPage(val route: String, val title: Int, val icon: Int) {
    REGISTRATIONS("admin/registrations", R.string.registrations, R.drawable.ic_household),
    USERS("admin/users", R.string.users, R.drawable.ic_household),
    OIDC("admin/oidc", R.string.oidc_settings, R.drawable.ic_admin),
    SMTP("admin/smtp", R.string.smtp_settings, R.drawable.ic_mail),
    NOTIFICATIONS("admin/notifications", R.string.instance_notifications, R.drawable.ic_notifications),
    SECURITY("admin/security", R.string.security_settings, R.drawable.ic_admin),
    MAINTENANCE("admin/maintenance", R.string.maintenance_tasks, R.drawable.ic_renew),
    BACKUP("admin/backup", R.string.backup_and_restore, R.drawable.ic_download),
}

@Composable
fun AdminScreen(onBack: () -> Unit, onOpen: (AdminPage) -> Unit) {
    Scaffold(
        topBar = { TopAppBar(colors = barColors(), title = { Text(stringResource(R.string.admin)) }, navigationIcon = { BackButton(onBack) }) },
    ) { padding ->
        Column(Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Panel {
                AdminPage.entries.forEach { page -> PanelRow(stringResource(page.title), page.icon) { onOpen(page) } }
            }
        }
    }
}

/** Edits to the settings read from the server. Only what changed is sent. */
private class Edits(val read: AdminSettings) {
    private val changed = mutableStateMapOf<String, String>()

    fun managedBy(key: String): String? = read.managed[key]
    fun stored(key: String) = read.values[key] == STORED_SECRET
    private fun original(key: String): String {
        val value = read.values[key].orEmpty()
        return if (value == STORED_SECRET) "" else value
    }

    fun text(key: String) = changed[key] ?: original(key)
    fun on(key: String) = text(key) == "1"

    fun set(key: String, value: String) {
        // A secret typed and erased again is not a change; removing it is asked for by name.
        if (value == original(key)) changed.remove(key) else changed[key] = value
    }

    fun set(key: String, value: Boolean) = set(key, if (value) "1" else "0")

    fun remove(key: String) {
        changed[key] = ""
    }

    fun removing(key: String) = changed[key] == ""

    val changes: Map<String, String> get() = changed.toMap()
}

@Composable
private fun rememberEdits(read: AdminSettings) = remember(read) { Edits(read) }

@Composable
private fun Edits.TextSetting(key: String, label: Int, keyboard: KeyboardType = KeyboardType.Text, lines: Int = 1) {
    val managed = managedBy(key)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Field(
            text(key), { set(key, it) }, label, Modifier.fillMaxWidth(), readOnly = managed != null,
            singleLine = lines == 1, minLines = lines,
            keyboardOptions = KeyboardOptions(keyboardType = keyboard, autoCorrectEnabled = false),
        )
        managed?.let { Note(stringResource(R.string.set_by_environment, it)) }
    }
}

/** A password or token: never shown, kept unless something is typed or it is removed. */
@Composable
private fun Edits.SecretSetting(key: String, label: Int, lines: Int = 1) {
    val managed = managedBy(key)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Field(
            text(key), { set(key, it) }, label, Modifier.fillMaxWidth(), readOnly = managed != null,
            singleLine = lines == 1, minLines = lines,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            // Several lines cannot be masked usefully while typing them.
            visualTransformation = if (lines == 1) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        )
        when {
            managed != null -> Note(stringResource(R.string.set_by_environment, managed))
            removing(key) && stored(key) -> Note(stringResource(R.string.secret_will_be_removed))
            stored(key) && text(key).isEmpty() -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Note(stringResource(R.string.secret_kept), Modifier.weight(1f))
                TextButton(onClick = { remove(key) }) { Text(stringResource(R.string.remove)) }
            }
        }
    }
}

@Composable
private fun Edits.Switch(key: String, label: Int) {
    val managed = managedBy(key)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SwitchRow(label, on(key)) { if (managed == null) set(key, it) }
        managed?.let { Note(stringResource(R.string.set_by_environment, it)) }
    }
}

@Composable
private fun Note(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SaveButton(edits: Edits, onSave: (Map<String, String>) -> Unit) {
    Button(
        onClick = { onSave(edits.changes) },
        enabled = edits.changes.isNotEmpty(),
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(R.string.save)) }
}

@Composable
fun AdminRegistrationsScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    var confirming by remember { mutableStateOf<Map<String, String>?>(null) }
    ServerPage(viewModel, stringResource(R.string.registrations), onBack, load = { it.adminSettings() }) { settings, calls ->
        val edits = rememberEdits(settings)
        val saved = stringResource(R.string.saved)
        fun save(changes: Map<String, String>) = calls.run({ it.saveAdminSettings(changes) }, saved)

        edits.Switch("registrations_open", R.string.enable_registrations)
        edits.TextSetting("max_users", R.string.max_users, KeyboardType.Number)
        Note(stringResource(R.string.max_users_info))
        edits.Switch("require_email_verification", R.string.require_email_verification)
        if (settings.values["smtp_address"].isNullOrEmpty()) Note(stringResource(R.string.configure_smtp_first))
        edits.TextSetting("server_url", R.string.server_url, KeyboardType.Uri)
        Note(stringResource(R.string.server_url_info))
        edits.Switch("login_disabled", R.string.disable_login)
        Note(stringResource(R.string.disable_login_info))
        SaveButton(edits) { if (it["login_disabled"] == "1") confirming = it else save(it) }

        confirming?.let { changes ->
            ReplaceDialog(
                title = R.string.disable_login_title,
                body = R.string.disable_login_info,
                confirm = R.string.disable_login,
                onConfirm = {
                    confirming = null
                    save(changes)
                },
                onDismiss = { confirming = null },
            )
        }
    }
}

@Composable
fun AdminOidcScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    var confirming by remember { mutableStateOf<Map<String, String>?>(null) }
    ServerPage(viewModel, stringResource(R.string.oidc_settings), onBack, load = { it.oidcSettings() }) { settings, calls ->
        val edits = rememberEdits(settings)
        val saved = stringResource(R.string.saved)
        fun save(changes: Map<String, String>) = calls.run({ it.saveOidcSettings(changes) }, saved)

        edits.Switch("oidc_enabled", R.string.oidc_enable)
        edits.TextSetting("name", R.string.oidc_provider_name)
        edits.TextSetting("client_id", R.string.oidc_client_id)
        edits.SecretSetting("client_secret", R.string.oidc_client_secret)
        edits.TextSetting("authorization_url", R.string.oidc_auth_url, KeyboardType.Uri)
        edits.TextSetting("token_url", R.string.oidc_token_url, KeyboardType.Uri)
        edits.TextSetting("user_info_url", R.string.oidc_user_info_url, KeyboardType.Uri)
        edits.TextSetting("redirect_url", R.string.oidc_redirect_url, KeyboardType.Uri)
        edits.TextSetting("logout_url", R.string.oidc_logout_url, KeyboardType.Uri)
        edits.TextSetting("user_identifier_field", R.string.oidc_identifier_field)
        edits.TextSetting("scopes", R.string.oidc_scopes)
        edits.Switch("auto_create_user", R.string.oidc_create_users)
        edits.Switch("password_login_disabled", R.string.oidc_disable_password_login)
        edits.Switch("require_email_verified", R.string.oidc_require_verified)
        SaveButton(edits) { if (it["password_login_disabled"] == "1") confirming = it else save(it) }

        confirming?.let { changes ->
            ReplaceDialog(
                title = R.string.disable_password_title,
                body = R.string.disable_password_body,
                confirm = R.string.oidc_disable_password_login,
                onConfirm = {
                    confirming = null
                    save(changes)
                },
                onDismiss = { confirming = null },
            )
        }
    }
}

@Composable
fun AdminSmtpScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    ServerPage(viewModel, stringResource(R.string.smtp_settings), onBack, load = { it.adminSettings() }) { settings, calls ->
        val edits = rememberEdits(settings)
        val saved = stringResource(R.string.saved)
        val sent = stringResource(R.string.test_email_sent)

        edits.TextSetting("smtp_address", R.string.smtp_address, KeyboardType.Uri)
        edits.TextSetting("smtp_port", R.string.smtp_port, KeyboardType.Number)
        val managed = edits.managedBy("encryption")
        MenuField(
            R.string.encryption, edits.text("encryption").ifEmpty { "tls" },
            listOf("none" to stringResource(R.string.none), "tls" to "TLS", "ssl" to "SSL"),
            { if (managed == null) edits.set("encryption", it) }, Modifier.fillMaxWidth(),
        )
        managed?.let { Note(stringResource(R.string.set_by_environment, it)) }
        edits.TextSetting("smtp_username", R.string.smtp_username, KeyboardType.Email)
        edits.SecretSetting("smtp_password", R.string.smtp_password)
        edits.TextSetting("from_email", R.string.from_email, KeyboardType.Email)
        Note(stringResource(R.string.smtp_info))
        FilledTonalButton(
            onClick = { calls.run({ it.testSmtp(edits.changes) }, sent) },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.send_test_email)) }
        SaveButton(edits) { changes -> calls.run({ it.saveAdminSettings(changes) }, saved) }
    }
}

@Composable
fun AdminNotificationsScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    ServerPage(viewModel, stringResource(R.string.instance_notifications), onBack, load = { it.adminSettings() }) { settings, calls ->
        val edits = rememberEdits(settings)
        val saved = stringResource(R.string.saved)

        Note(stringResource(R.string.instance_notifications_info))
        SubHeading("Telegram")
        edits.SecretSetting("telegram_bot_token", R.string.telegram_bot_token)
        SubHeading("ntfy")
        edits.TextSetting("ntfy_server", R.string.server_url, KeyboardType.Uri)
        edits.SecretSetting("ntfy_headers", R.string.custom_headers_label, lines = 3)
        SubHeading("Gotify")
        edits.TextSetting("gotify_server", R.string.server_url, KeyboardType.Uri)
        SubHeading("Pushover")
        edits.SecretSetting("pushover_token", R.string.application_token)
        SaveButton(edits) { changes -> calls.run({ it.saveAdminSettings(changes) }, saved) }
    }
}

@Composable
private fun SubHeading(text: String) {
    Text(text, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMediumEmphasized)
}

@Composable
fun AdminSecurityScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    ServerPage(viewModel, stringResource(R.string.security_settings), onBack, load = { it.adminSettings() }) { settings, calls ->
        val edits = rememberEdits(settings)
        val saved = stringResource(R.string.saved)

        Note(stringResource(R.string.ssrf_info))
        edits.TextSetting("local_webhook_notifications_allowlist", R.string.webhook_allowlist, KeyboardType.Uri)
        Note(stringResource(R.string.webhook_allowlist_info))
        edits.Switch("allow_standard_users_local_webhooks", R.string.allow_standard_users_webhooks)
        Note(stringResource(R.string.allow_standard_users_webhooks_info))
        SaveButton(edits) { changes -> calls.run({ it.saveAdminSettings(changes) }, saved) }
    }
}

@Composable
fun AdminMaintenanceScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    var deleting by rememberSaveable { mutableStateOf(false) }
    var output by rememberSaveable { mutableStateOf<String?>(null) }
    ServerPage(viewModel, stringResource(R.string.maintenance_tasks), onBack, load = { it.adminSettings() }) { settings, calls ->
        val saved = stringResource(R.string.saved)
        val done = stringResource(R.string.job_done)

        Panel {
            PanelRow(settings.currentVersion, overline = stringResource(R.string.current_version))
            if (settings.hasUpdate) PanelRow(settings.latestVersion, overline = stringResource(R.string.latest_version))
        }
        Text(
            stringResource(if (settings.hasUpdate) R.string.new_version_available else R.string.on_current_version),
            color = if (settings.hasUpdate) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SwitchRow(R.string.show_update_notification, settings.values["update_notification"] == "1") { on ->
            calls.run({ it.saveAdminSettings(mapOf("update_notification" to if (on) "1" else "0")) }, saved)
        }

        SubHeading(stringResource(R.string.orphaned_logos))
        Text(pluralStringResource(R.plurals.orphaned_logo_count, settings.unusedLogos, settings.unusedLogos))
        FilledTonalButton(onClick = { deleting = true }, enabled = settings.unusedLogos > 0, shapes = ButtonDefaults.shapes()) {
            Text(stringResource(R.string.delete))
        }
        if (deleting) {
            ReplaceDialog(
                title = R.string.delete_logos_title,
                body = R.string.delete_confirm_body,
                confirm = R.string.delete,
                onConfirm = {
                    deleting = false
                    calls.run({ it.deleteUnusedLogos() }, saved)
                },
                onDismiss = { deleting = false },
            )
        }

        SubHeading(stringResource(R.string.cronjobs))
        Panel {
            MaintenanceJob.entries.forEach { job ->
                PanelRow(job.title) {
                    output = null
                    calls.run({ it.runJob(job) }) { printed -> output = job.title + "\n" + printed.ifEmpty { done } }
                }
            }
        }
        output?.let { printed ->
            Panel {
                SelectionContainer {
                    Text(
                        printed, Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
fun AdminBackupScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    // Not saved with the screen's state, which can reach disk.
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Int?>(null) }
    var problem by remember { mutableStateOf<Throwable?>(null) }
    // A picked backup waits for a yes.
    var picked by remember { mutableStateOf<Uri?>(null) }
    val scope = rememberCoroutineScope()
    fun run(done: Int, call: suspend () -> Result<Unit>) {
        busy = true
        message = null
        problem = null
        scope.launch {
            call().onSuccess { message = done }.onFailure { problem = it }
            busy = false
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) run(R.string.backup_saved) { viewModel.backUpDatabase(password, uri) }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked = it }

    Scaffold(
        topBar = {
            TopAppBar(colors = barColors(), title = { Text(stringResource(R.string.backup_and_restore)) }, navigationIcon = { BackButton(onBack) })
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.backup_info))
            SecretField(password, { password = it }, R.string.current_password, Modifier.fillMaxWidth())
            if (busy) {
                LoadingIndicator()
            } else {
                Button(
                    onClick = { save.launch("Wallos-Backup-${LocalDate.now()}.zip") },
                    enabled = password.isNotEmpty(),
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.download_backup)) }
                FilledTonalButton(
                    onClick = { open.launch(arrayOf("application/zip", "application/octet-stream")) },
                    enabled = password.isNotEmpty(),
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.restore_backup)) }
            }
            message?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.primary) }
            problem?.let {
                Text(
                    (it as? ServerException)?.let { error -> serverProblem(error) } ?: stringResource(R.string.data_failed),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
    picked?.let { uri ->
        ReplaceDialog(
            title = R.string.restore_title,
            body = R.string.restore_body,
            confirm = R.string.restore_backup,
            onConfirm = {
                picked = null
                run(R.string.restore_done) { viewModel.restoreDatabase(password, uri) }
            },
            onDismiss = { picked = null },
        )
    }
}
