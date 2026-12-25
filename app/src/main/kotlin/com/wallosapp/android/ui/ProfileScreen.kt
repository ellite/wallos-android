@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)

package com.wallosapp.android.ui

import com.wallosapp.android.data.Secrets
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ClipData
import android.content.ClipDescription
import android.content.Intent
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import coil3.compose.AsyncImage
import com.wallosapp.android.AppLanguage
import com.wallosapp.android.R
import com.wallosapp.android.data.Currency
import com.wallosapp.android.data.AppSettings
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wallosapp.core.Account
import com.wallosapp.core.Avatars
import com.wallosapp.core.SERVER_LANGUAGES
import com.wallosapp.core.ServerException
import com.wallosapp.core.TotpSetup
import com.wallosapp.core.WallosServer
import com.wallosapp.core.account
import com.wallosapp.core.avatars
import com.wallosapp.core.chooseAvatar
import com.wallosapp.core.deleteAvatar
import com.wallosapp.core.disableTwoFactor
import com.wallosapp.core.enableTwoFactor
import com.wallosapp.core.saveProfile
import com.wallosapp.core.startTwoFactor
import com.wallosapp.core.uploadAvatar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Profile(val account: Account, val avatars: Avatars, val server: WallosServer)

@Composable
private fun Avatar(server: WallosServer, path: String, name: String, size: Dp, modifier: Modifier = Modifier) {
    // Not by address: only the server's own client sends the headers, and never past a redirect.
    val image by produceState<ByteArray?>(null, server, path) { value = withContext(Dispatchers.IO) { server.download(path) } }
    AsyncImage(
        image, contentDescription = name, contentScale = ContentScale.Crop,
        modifier = modifier.size(size).clip(CircleShape),
    )
}

@Composable
fun ProfileScreen(viewModel: AppViewModel, settings: AppSettings, onBack: () -> Unit) {
    // Without a server there is no account, only the currency and the language.
    if (!settings.isConnected) {
        SubPage(R.string.profile, onBack) {
            LocalCurrency(viewModel, settings.mainCurrencyCode!!)
            LocalLanguage()
        }
        return
    }
    ServerPage(
        viewModel, stringResource(R.string.profile), onBack,
        load = { Profile(it.account(), it.avatars(), it) },
    ) { profile, calls ->
        AvatarSection(viewModel, profile, calls)
        DetailsSection(viewModel, settings.mainCurrencyCode!!, profile.account, calls)
        TwoFactorSection(profile.account.twoFactor, calls)
        ApiKeySection(viewModel, settings.encryptedKey)
        // The server keeps its first account.
        if (!profile.account.isAdministrator) DeleteAccount(viewModel, profile.account.id)
    }
}

@Composable
private fun CurrencyField(currencies: List<Currency>, code: String, onChoose: (Currency) -> Unit) {
    val current = currencies.firstOrNull { it.code == code }
    SheetField(
        R.string.main_currency_row, current?.let { "${it.name} (${it.code})" } ?: code,
        currencies.sortedBy { it.name }.map { Choice(it.id, it.name, it.code) }, setOfNotNull(current?.id),
        { id -> currencies.firstOrNull { it.id == id }?.let(onChoose) }, Modifier.fillMaxWidth(),
    )
}

/** Takes effect as soon as it is chosen, unless rates would be lost. */
@Composable
private fun LocalCurrency(viewModel: AppViewModel, code: String) {
    val currencies by viewModel.currencies.collectAsStateWithLifecycle()
    var losing by remember { mutableStateOf<Currency?>(null) }

    CurrencyField(currencies, code) { chosen ->
        if (chosen.code == code) return@CurrencyField
        // With no rate to restate them by, the other rates are cleared.
        if (chosen.rate == null && currencies.any { it.code != code && it.rate != null }) {
            losing = chosen
        } else {
            viewModel.makeMain(chosen)
        }
    }
    Text(stringResource(R.string.choose_currency_body), color = MaterialTheme.colorScheme.onSurfaceVariant)

    losing?.let { chosen ->
        AlertDialog(
            onDismissRequest = { losing = null },
            title = { Text(stringResource(R.string.make_main, chosen.code)) },
            text = { Text(stringResource(R.string.rates_cleared, chosen.code)) },
            confirmButton = {
                ConfirmButton(R.string.change) {
                    viewModel.makeMain(chosen)
                    losing = null
                }
            },
            dismissButton = { CancelButton { losing = null } },
        )
    }
}

/** The app's own language, which without an account is all there is to choose. */
@Composable
private fun LocalLanguage() {
    val context = LocalContext.current
    val current = AppLanguage.current(context).orEmpty()
    val automatic = stringResource(R.string.theme_auto)
    val choices = listOf(Choice("", automatic)) + SERVER_LANGUAGES.map { Choice(it.first, it.second) }
    SheetField(
        R.string.language, SERVER_LANGUAGES.firstOrNull { it.first == current }?.second ?: automatic,
        choices, setOf(current), { chosen ->
            if (chosen != current) useLanguage(context, chosen.ifEmpty { null })
        }, Modifier.fillMaxWidth(),
    )
}

private fun useLanguage(context: Context, key: String?) {
    if (AppLanguage.set(context, key)) (context as? Activity)?.recreate()
}

@Composable
private fun AvatarSection(viewModel: AppViewModel, profile: Profile, calls: ServerCalls) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                // Re-encoded and made smaller on the way in, like every picture the app takes.
                val name = viewModel.importLogo(uri) ?: return@launch
                calls.run({ it.uploadAvatar(viewModel.logoFile(name).readBytes()) })
            }
        }
    }
    val current = profile.account.avatar

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Avatar(profile.server, current, stringResource(R.string.change_avatar), 96.dp, Modifier.clickable { choosing = true })
        TextButton(onClick = { choosing = true }) { Text(stringResource(R.string.change_avatar)) }
        Text(profile.account.username, style = MaterialTheme.typography.titleLargeEmphasized)
    }

    if (!choosing) return
    ModalBottomSheet(onDismissRequest = { choosing = false }) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                (profile.avatars.uploaded + profile.avatars.builtin).forEach { path ->
                    val ring = BorderStroke(3.dp, MaterialTheme.colorScheme.primary)
                    Avatar(
                        profile.server, path, path.substringAfterLast('/'), 64.dp,
                        Modifier
                            .then(if (path == current) Modifier.border(ring, CircleShape) else Modifier)
                            .clickable {
                                choosing = false
                                calls.run({ it.chooseAvatar(path) })
                            },
                    )
                }
            }
            FilledTonalButton(
                onClick = {
                    choosing = false
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(R.string.choose_picture)) }
            // The server keeps the one in use.
            val removable = profile.avatars.uploaded.filter { it != current }
            if (removable.isNotEmpty()) {
                Text(stringResource(R.string.remove_uploaded), style = MaterialTheme.typography.titleSmall)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    removable.forEach { path ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Avatar(profile.server, path, path.substringAfterLast('/'), 48.dp)
                            TextButton(onClick = {
                                choosing = false
                                calls.run({ it.deleteAvatar(path) })
                            }) { Text(stringResource(R.string.delete)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailsSection(viewModel: AppViewModel, mainCurrencyCode: String, account: Account, calls: ServerCalls) {
    val currencies by viewModel.currencies.collectAsStateWithLifecycle()
    // Null until another one is chosen.
    var currencyCode by rememberSaveable { mutableStateOf<String?>(null) }
    var firstName by rememberSaveable { mutableStateOf(account.firstName) }
    var lastName by rememberSaveable { mutableStateOf(account.lastName) }
    var email by rememberSaveable { mutableStateOf(account.email) }
    var language by rememberSaveable { mutableStateOf(account.language) }
    var password by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var current by remember { mutableStateOf("") }
    // The server asks for the password for these two only.
    val needsPassword = email.trim() != account.email || password.isNotEmpty()
    val saved = stringResource(R.string.saved)
    val context = LocalContext.current
    val words = KeyboardOptions(capitalization = KeyboardCapitalization.Words)

    Field(firstName, { firstName = it }, R.string.first_name, Modifier.fillMaxWidth(), keyboardOptions = words)
    Field(lastName, { lastName = it }, R.string.last_name, Modifier.fillMaxWidth(), keyboardOptions = words)
    Field(
        email, { email = it }, R.string.email, Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
    )
    CurrencyField(currencies, currencyCode ?: mainCurrencyCode) { currencyCode = it.code }
    SheetField(
        R.string.language, SERVER_LANGUAGES.firstOrNull { it.first == language }?.second ?: language,
        SERVER_LANGUAGES.map { Choice(it.first, it.second) }, setOf(language), { language = it }, Modifier.fillMaxWidth(),
    )
    SecretField(password, { password = it }, R.string.new_password, Modifier.fillMaxWidth())
    if (password.isNotEmpty()) {
        SecretField(confirmation, { confirmation = it }, R.string.confirm_password, Modifier.fillMaxWidth())
        if (confirmation.isNotEmpty() && confirmation != password) {
            Text(stringResource(R.string.passwords_differ), color = MaterialTheme.colorScheme.error)
        }
    }
    if (needsPassword) SecretField(current, { current = it }, R.string.current_password, Modifier.fillMaxWidth())
    Button(
        onClick = {
            val newPassword = password.ifEmpty { null }
            val currentPassword = if (needsPassword) current else ""
            val currency = currencies.firstOrNull { it.code == currencyCode && it.code != mainCurrencyCode }?.id
            calls.run(
                { it.saveProfile(firstName.trim(), lastName.trim(), email.trim(), language, newPassword, currentPassword, currency) },
                saved,
            ) {
                password = ""
                confirmation = ""
                current = ""
                // As on the web, the app changes with the account.
                if (language != account.language) useLanguage(context, language)
                // The new currency and its rates come with the next copy of the data.
                if (currency != null) viewModel.syncNow()
            }
        },
        enabled = !calls.busy && email.isNotBlank() && (password.isEmpty() || password == confirmation) &&
            (!needsPassword || current.isNotEmpty()),
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(R.string.save)) }
}

/** The key this app and any other program reach the account with. */
@Composable
private fun ApiKeySection(viewModel: AppViewModel, encryptedKey: String?) {
    val key = remember(encryptedKey) { encryptedKey?.let(Secrets::decrypt).orEmpty() }
    var shown by remember { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<ServerException?>(null) }
    val scope = rememberCoroutineScope()
    fun close() {
        asking = false
        password = ""
    }

    SectionTitle(R.string.api_key)
    Text(stringResource(R.string.api_key_info), color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (shown) {
        SelectionContainer { Text(key, fontFamily = FontFamily.Monospace) }
    } else {
        Text("\u2022".repeat(24))
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(onClick = { shown = !shown }, shapes = ButtonDefaults.shapes()) {
            Text(stringResource(if (shown) R.string.hide else R.string.show))
        }
        CopyButton(key)
        TextButton(onClick = { asking = true }) { Text(stringResource(R.string.regenerate)) }
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = ::close,
            title = { Text(stringResource(R.string.regenerate_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.regenerate_body))
                    SecretField(password, { password = it }, R.string.current_password, Modifier.fillMaxWidth(), container = MaterialTheme.colorScheme.surfaceContainerHighest)
                }
            },
            confirmButton = {
                ConfirmButton(R.string.regenerate, enabled = password.isNotEmpty()) {
                    val entered = password
                    close()
                    scope.launch {
                        try {
                            viewModel.replaceApiKey(entered)
                        } catch (error: ServerException) {
                            problem = error
                        }
                    }
                }
            },
            dismissButton = { CancelButton(::close) },
        )
    }
    problem?.let { FailureDialog(it) { problem = null } }
}

@Composable
private fun DeleteAccount(viewModel: AppViewModel, id: Int) {
    var asking by rememberSaveable { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<ServerException?>(null) }
    val scope = rememberCoroutineScope()
    fun close() {
        asking = false
        password = ""
        problem = null
    }

    SectionTitle(R.string.danger_zone)
    Text(stringResource(R.string.delete_account_info), color = MaterialTheme.colorScheme.onSurfaceVariant)
    TextButton(
        onClick = { asking = true },
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
    ) { Text(stringResource(R.string.delete_account)) }
    if (!asking) return
    AlertDialog(
        onDismissRequest = ::close,
        title = { Text(stringResource(R.string.delete_account)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.delete_account_confirm))
                SecretField(password, { password = it }, R.string.current_password, Modifier.fillMaxWidth(), container = MaterialTheme.colorScheme.surfaceContainerHighest)
                problem?.let { Text(serverProblem(it), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            ConfirmButton(R.string.delete_account, enabled = !busy && password.isNotEmpty(), destructive = true) {
                busy = true
                problem = null
                scope.launch {
                    try {
                        viewModel.deleteAccount(id, password)
                    } catch (error: ServerException) {
                        problem = error
                    }
                    busy = false
                }
            }
        },
        dismissButton = { CancelButton(::close) },
    )
}

/** Copies text and keeps it out of the clipboard preview. */
@Composable
fun CopyButton(text: String, secondary: Boolean = false) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val copy: () -> Unit = {
        val clip = ClipData.newPlainText("Wallos", text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        }
        scope.launch { clipboard.setClipEntry(ClipEntry(clip)) }
    }
    // Beside a dialog's primary button it is the secondary one.
    if (secondary) {
        FilledTonalButton(onClick = copy, shapes = ButtonDefaults.shapes()) { Text(stringResource(R.string.copy)) }
    } else {
        TextButton(onClick = copy) { Text(stringResource(R.string.copy)) }
    }
}

@Composable
private fun TwoFactorSection(enabled: Boolean, calls: ServerCalls) {
    var setup by remember { mutableStateOf<TotpSetup?>(null) }
    var backupCodes by remember { mutableStateOf<List<String>>(emptyList()) }
    var turningOff by rememberSaveable { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val context = LocalContext.current
    val noAuthenticator = stringResource(R.string.no_authenticator)
    fun forget() {
        code = ""
        password = ""
    }

    SectionTitle(R.string.two_factor)
    Text(stringResource(if (enabled) R.string.two_factor_on else R.string.two_factor_off))
    val pending = setup
    if (enabled) {
        FilledTonalButton(onClick = { forget(); turningOff = true }, shapes = ButtonDefaults.shapes()) {
            Text(stringResource(R.string.turn_off))
        }
    } else if (pending == null) {
        FilledTonalButton(onClick = { forget(); calls.run({ it.startTwoFactor() }) { setup = it } }, shapes = ButtonDefaults.shapes()) {
            Text(stringResource(R.string.set_up))
        }
    } else {
        // The authenticator is usually on this phone, so a QR code would be of no use.
        Text(stringResource(R.string.two_factor_steps))
        FilledTonalButton(
            onClick = {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, pending.link.toUri()))
                } catch (_: ActivityNotFoundException) {
                    calls.problem = ServerException(ServerException.Problem.REFUSED, noAuthenticator)
                }
            },
            shapes = ButtonDefaults.shapes(),
        ) { Text(stringResource(R.string.open_authenticator)) }
        SelectionContainer { Text(pending.secret, fontFamily = FontFamily.Monospace) }
        CopyButton(pending.secret)
        Field(
            code, { code = it }, R.string.authenticator_code, Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        SecretField(password, { password = it }, R.string.current_password, Modifier.fillMaxWidth())
        Button(
            onClick = {
                val entered = code.trim()
                val currentPassword = password
                calls.run({ it.enableTwoFactor(pending.secret, entered, currentPassword) }) {
                    backupCodes = it
                    setup = null
                    forget()
                }
            },
            enabled = !calls.busy && code.isNotBlank() && password.isNotEmpty(),
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(stringResource(R.string.turn_on)) }
        TextButton(onClick = { setup = null; forget() }) { Text(stringResource(R.string.cancel)) }
    }

    if (backupCodes.isNotEmpty()) {
        AlertDialog(
            // Closed by the button only: these are shown once.
            onDismissRequest = {},
            title = { Text(stringResource(R.string.backup_codes)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.backup_codes_hint))
                    SelectionContainer {
                        Text(backupCodes.joinToString("\n"), Modifier.padding(top = 8.dp), fontFamily = FontFamily.Monospace)
                    }
                }
            },
            confirmButton = { ConfirmButton(R.string.ok) { backupCodes = emptyList() } },
            dismissButton = { CopyButton(backupCodes.joinToString("\n"), secondary = true) },
        )
    }
    if (turningOff) {
        AlertDialog(
            onDismissRequest = { turningOff = false },
            title = { Text(stringResource(R.string.two_factor)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field(
                        code, { code = it }, R.string.code_or_backup, Modifier.fillMaxWidth(),
                        container = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                    SecretField(password, { password = it }, R.string.current_password, Modifier.fillMaxWidth(), container = MaterialTheme.colorScheme.surfaceContainerHighest)
                }
            },
            confirmButton = {
                ConfirmButton(R.string.turn_off, enabled = code.isNotBlank() && password.isNotEmpty(), destructive = true) {
                    val entered = code.trim()
                    val currentPassword = password
                    turningOff = false
                    calls.run({ it.disableTwoFactor(entered, currentPassword) }) { forget() }
                }
            },
            dismissButton = { CancelButton { turningOff = false } },
        )
    }
}
