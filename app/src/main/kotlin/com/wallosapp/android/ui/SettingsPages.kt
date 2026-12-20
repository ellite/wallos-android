@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import com.wallosapp.core.Usage
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.LoadingIndicator
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.wallosapp.core.ServerException
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wallosapp.android.R
import com.wallosapp.android.data.AppSettings

/** A page reached from the settings list: a title, a way back and one scrolling column. */
@Composable
fun SubPage(title: Int, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Scaffold(
        topBar = { TopAppBar(colors = barColors(), title = { Text(stringResource(title)) }, navigationIcon = { BackButton(onBack) }) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
fun ThemeScreen(viewModel: AppViewModel, settings: AppSettings, onBack: () -> Unit) {
    SubPage(R.string.theme, onBack) { ThemeSection(viewModel, settings) }
}

@Composable
fun DisplayScreen(viewModel: AppViewModel, display: com.wallosapp.core.DisplaySettings, onBack: () -> Unit) {
    SubPage(R.string.display, onBack) { DisplaySection(viewModel, display) }
}

@Composable
fun DataScreen(viewModel: AppViewModel, connected: Boolean, onBack: () -> Unit) {
    SubPage(R.string.your_data, onBack) { DataSection(viewModel, connected) }
}

/** The SerpAPI key that adds Google to the logo search; a server keeps its own. */
@Composable
fun SearchKeyScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    // Not saved with the screen's state, which can reach disk.
    var key by remember { mutableStateOf("") }
    var configured by remember { mutableStateOf<Boolean?>(null) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<Throwable?>(null) }
    LaunchedEffect(Unit) {
        runCatching { viewModel.googleSearchConfigured() }.onSuccess { configured = it }.onFailure { problem = it }
    }
    fun store(value: String) {
        focus.clearFocus()
        busy = true
        problem = null
        scope.launch {
            viewModel.setGoogleSearchKey(value)
                .onSuccess {
                    configured = value.isNotEmpty()
                    key = ""
                }
                .onFailure { problem = it }
            busy = false
        }
    }

    SubPage(R.string.google_search, onBack) {
        Text(stringResource(R.string.google_search_info))
        if (configured == true) {
            Text(stringResource(R.string.google_search_on), color = MaterialTheme.colorScheme.primary)
            val usage by produceState<Usage?>(null) { value = viewModel.googleSearchUsage() }
            usage?.let { UsageBar(it) }
        }
        Field(
            key, { key = it }, R.string.api_key, Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            visualTransformation = PasswordVisualTransformation(),
        )
        problem?.let {
            val server = it as? ServerException
            Text(
                if (server != null) serverProblem(server) else stringResource(R.string.google_key_failed),
                color = MaterialTheme.colorScheme.error,
            )
        }
        if (busy) {
            LoadingIndicator()
        } else {
            Button(
                onClick = { store(key.trim()) },
                enabled = key.isNotBlank(),
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.save)) }
            if (configured == true) TextButton(onClick = { store("") }) { Text(stringResource(R.string.remove_key)) }
        }
        val web = LocalUriHandler.current
        TextButton(onClick = { runCatching { web.openUri("https://serpapi.com/users/sign_up?plan=free") } }) {
            Text(stringResource(R.string.get_key))
        }
    }
}

/** The connection to the self-hosted Wallos server, or the offer to make one. */
@Composable
fun ConnectionScreen(viewModel: AppViewModel, settings: AppSettings, onBack: () -> Unit, onConnect: () -> Unit) {
    var disconnecting by rememberSaveable { mutableStateOf(false) }

    SubPage(R.string.connection, onBack) {
        Panel {
            PanelRow(settings.serverUrl ?: stringResource(R.string.mode_standalone_name), overline = stringResource(R.string.mode))
        }
        if (settings.isConnected) {
            settings.lastSync?.let { Text(stringResource(R.string.last_sync, formatDateTime(it))) }
            FilledTonalButton(onClick = { viewModel.syncNow() }, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.sync_now))
            }
            Text(
                stringResource(R.string.sync_info),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            var hasLocal by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { hasLocal = viewModel.hasLocalData() }
            if (hasLocal) {
                var copying by rememberSaveable { mutableStateOf(false) }
                TextButton(onClick = { copying = true }) { Text(stringResource(R.string.copy_to_server)) }
                if (copying) {
                    CopyOffer(
                        onCopy = {
                            copying = false
                            viewModel.copyToServer()
                        },
                        onDismiss = { copying = false },
                    )
                }
            }
            TextButton(onClick = onConnect) { Text(stringResource(R.string.edit_connection)) }
            TextButton(onClick = { disconnecting = true }) { Text(stringResource(R.string.sign_out)) }
        } else {
            FilledTonalButton(onClick = onConnect, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.connect_title))
            }
        }
        var resetting by rememberSaveable { mutableStateOf(false) }
        TextButton(
            onClick = { resetting = true },
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) { Text(stringResource(R.string.reset_app)) }
        if (resetting) {
            ReplaceDialog(
                title = R.string.reset_title,
                body = if (settings.isConnected) R.string.reset_body_connected else R.string.reset_body,
                confirm = R.string.reset_confirm,
                onConfirm = {
                    resetting = false
                    viewModel.reset()
                },
                onDismiss = { resetting = false },
            )
        }
    }
    if (disconnecting) SignOutDialog(viewModel) { disconnecting = false }
}

/** Leaves the account; the server stays configured for the next sign-in. */
@Composable
fun SignOutDialog(viewModel: AppViewModel, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.sign_out)) },
        text = { Text(stringResource(R.string.disconnect_body)) },
        confirmButton = {
            ConfirmButton(R.string.sign_out) {
                onDismiss()
                viewModel.disconnect()
            }
        },
        dismissButton = { CancelButton(onDismiss) },
    )
}

/** The app itself: who made it, under which license, and where to report problems. */
@Composable
fun AboutScreen(onBack: () -> Unit, onGame: () -> Unit) {
    // Taps on the version in quick succession.
    var taps by remember { mutableIntStateOf(0) }
    var lastTap by remember { mutableLongStateOf(0L) }
    val context = LocalContext.current
    val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    SubPage(R.string.about, onBack) {
        WallosLogo(56.dp)
        Panel {
            // The version answers a tap like a button, but nothing hints at it beforehand.
            Box(
                Modifier.clickable {
                    val now = SystemClock.elapsedRealtime()
                    taps = if (now - lastTap < 1000) taps + 1 else 1
                    lastTap = now
                    if (taps == 5) {
                        taps = 0
                        onGame()
                    }
                },
            ) { PanelRow(version, overline = stringResource(R.string.version)) }
        }
        val web = LocalUriHandler.current
        Panel {
            listOf(
                R.string.project_page to "https://github.com/ellite/Wallos",
                R.string.license to "https://www.gnu.org/licenses/gpl-3.0.en.html",
                R.string.issues to "https://github.com/ellite/Wallos/issues",
                R.string.author to "https://henrique.pt/",
                R.string.credit_payment_icons to "https://www.figma.com/file/5IMW8JfoXfB5GRlPNdTyeg/Credit-Cards-and-Payment-Methods-Icons-(Community)",
                R.string.credit_material to "https://fonts.google.com/icons",
                R.string.credit_barlow to "https://github.com/jpt-type/Barlow",
            ).forEach { (label, address) ->
                PanelRow(stringResource(label), R.drawable.ic_open) { runCatching { web.openUri(address) } }
            }
        }
        // Placeholder until the store page exists; the application ID is still undecided.
        Panel {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.rate_prompt), style = MaterialTheme.typography.bodyLarge)
                ConfirmButton(R.string.rate_button) {
                    runCatching { web.openUri("https://play.google.com/store/apps/details?id=${context.packageName}") }
                }
            }
        }
        Text(
            stringResource(R.string.disclaimer),
            Modifier.padding(horizontal = 8.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
