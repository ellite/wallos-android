@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import com.wallosapp.core.normalizeServerUrl
import androidx.activity.compose.BackHandler
import androidx.compose.ui.platform.LocalConfiguration
import com.wallosapp.android.data.Defaults
import com.wallosapp.core.Registration
import com.wallosapp.core.SERVER_LANGUAGES
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.border
import android.content.ActivityNotFoundException
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.net.toUri
import com.wallosapp.android.R
import com.wallosapp.android.data.AppSettings
import com.wallosapp.core.Header
import com.wallosapp.core.LoginOptions
import com.wallosapp.core.ServerException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** What went wrong, in words, with the server's own where it gave any. */
@Composable
fun serverProblem(error: ServerException): String = when (error.problem) {
    ServerException.Problem.ADDRESS -> stringResource(R.string.problem_address)
    ServerException.Problem.HEADER -> stringResource(R.string.problem_header, error.message.orEmpty())
    ServerException.Problem.UNREACHABLE -> stringResource(R.string.problem_unreachable)
    ServerException.Problem.REDIRECTED -> stringResource(R.string.problem_redirected, error.message.orEmpty())
    ServerException.Problem.BLOCKED -> stringResource(R.string.problem_blocked)
    ServerException.Problem.NOT_WALLOS -> stringResource(R.string.problem_not_wallos)
    ServerException.Problem.TOO_OLD -> stringResource(R.string.problem_too_old)
    ServerException.Problem.KEY_REJECTED -> stringResource(R.string.problem_key_rejected)
    ServerException.Problem.REFUSED -> when (error.code) {
        "email_not_verified" -> stringResource(R.string.user_email_waiting_verification)
        "password_mismatch" -> stringResource(R.string.passwords_dont_match)
        "username_exists" -> stringResource(R.string.username_exists)
        "email_exists" -> stringResource(R.string.email_exists)
        "registration_failed", "invalid_currency" -> stringResource(R.string.registration_failed)
        else -> error.message ?: stringResource(R.string.problem_refused)
    }
}

private enum class ConnectStep { SERVER, LOGIN, TOTP, REGISTER }

/**
 * As the web app does it, one step at a time: the server's address and headers,
 * checked by asking it how one signs in; then the login page, with registration
 * where the server offers it (and nothing else on a server with no users yet);
 * then the two-factor code, if the account has one.
 *
 * For a connection that already exists, [current] holds it: its address and
 * headers can be changed and kept, or [signInAgain] goes straight to signing in.
 * After signing out, the server last used is checked again and its login follows.
 */
@Composable
fun ConnectScreen(viewModel: AppViewModel, current: AppSettings, onBack: () -> Unit, signInAgain: Boolean = false) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val editing = current.isConnected
    // Signed out of a server: it is still the one to sign in to.
    val remembered = !editing && current.lastServerUrl != null
    // Where a server is known the login comes first; the address is for changing it.
    val startsAtLogin = signInAgain || remembered
    var step by rememberSaveable { mutableStateOf(if (startsAtLogin) ConnectStep.LOGIN else ConnectStep.SERVER) }
    var address by rememberSaveable { mutableStateOf(current.serverUrl ?: current.lastServerUrl.orEmpty()) }
    // Secrets are not saved with the screen's state, which can reach disk.
    var key by remember { mutableStateOf("") }
    var withKey by rememberSaveable { mutableStateOf(false) }
    var username by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    // What the server at this address offers, once asked.
    var options by remember { mutableStateOf<LoginOptions?>(null) }
    val headers = remember {
        mutableStateListOf<Header>().apply {
            if (editing) addAll(viewModel.headersOf(current)) else if (remembered) addAll(viewModel.savedHeadersOf(current))
        }
    }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<ServerException?>(null) }
    var noBrowser by remember { mutableStateOf(false) }
    var notice by rememberSaveable { mutableStateOf<Int?>(null) }
    val insecure = address.trim().startsWith("http://", ignoreCase = true)

    val focus = LocalFocusManager.current
    // Tells the password manager the form was sent, so that it offers to keep what was typed.
    val autofill = LocalAutofillManager.current

    fun attempt(failed: () -> Unit = {}, action: suspend () -> Unit) {
        // Or the keyboard comes back with the screen, over the buttons.
        focus.clearFocus()
        busy = true
        error = null
        noBrowser = false
        scope.launch {
            try {
                action()
            } catch (failure: ServerException) {
                if (failure.code == "totp_required") {
                    step = ConnectStep.TOTP
                } else {
                    // A code is good only once.
                    if (failure.code == "invalid_totp") code = ""
                    error = failure
                    failed()
                }
            } catch (failure: ActivityNotFoundException) {
                noBrowser = true
            } catch (failure: CancellationException) {
                throw failure
            } catch (failure: Exception) {
                error = ServerException(ServerException.Problem.NOT_WALLOS)
                failed()
            }
            busy = false
        }
    }

    /** Asks the server how one signs in; an answer means the address and headers work. */
    fun check() = attempt(failed = { step = ConnectStep.SERVER }) {
        val offered = viewModel.loginOptions(address, headers.toList())
        options = offered
        step = if (offered.noUsers) ConnectStep.REGISTER else ConnectStep.LOGIN
    }

    // The login, or registration, needs to know what the server offers: ask while the page shows its spinner.
    LaunchedEffect(step, options == null) {
        if (step != ConnectStep.SERVER && options == null && !busy) check()
    }

    // The first page of a remembered server has nowhere to go back to: the app is set up for it.
    val rootPage = remembered && (step == ConnectStep.LOGIN || (step == ConnectStep.REGISTER && options?.noUsers == true))
    val leave: () -> Unit = {
        error = null
        when (step) {
            ConnectStep.TOTP -> {
                code = ""
                step = ConnectStep.LOGIN
            }
            ConnectStep.REGISTER -> if (options?.noUsers == false) step = ConnectStep.LOGIN else if (startsAtLogin) onBack() else step = ConnectStep.SERVER
            ConnectStep.LOGIN -> if (startsAtLogin) onBack() else step = ConnectStep.SERVER
            // Back to the login it came from, or to what is next to it.
            ConnectStep.SERVER -> if (startsAtLogin) step = ConnectStep.LOGIN else onBack()
        }
    }
    BackHandler(enabled = (step != ConnectStep.SERVER || startsAtLogin) && !rootPage, onBack = leave)

    val title = when (step) {
        ConnectStep.SERVER -> if (editing) R.string.edit_connection else R.string.connect_title
        ConnectStep.LOGIN -> if (signInAgain) R.string.sign_in_again else R.string.sign_in
        ConnectStep.TOTP -> R.string.two_factor
        ConnectStep.REGISTER -> R.string.register
    }
    Scaffold(
        topBar = { TopAppBar(colors = barColors(), title = { Text(stringResource(title)) }, navigationIcon = { if (!rootPage) BackButton(leave) }) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            WallosLogo(64.dp)
            when (step) {
                ConnectStep.SERVER -> {
                    Text(stringResource(if (editing) R.string.edit_connection_hint else R.string.connect_hint))
                    Field(
                        address,
                        {
                            address = it
                            options = null
                        },
                        R.string.server_address, Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                    )
                    if (insecure) Text(stringResource(R.string.insecure_warning), color = MaterialTheme.colorScheme.error)
                    error?.let { Text(serverProblem(it), color = MaterialTheme.colorScheme.error) }
                    if (busy) {
                        LoadingIndicator()
                    } else {
                        // Changing the address or headers needs no new sign-in.
                        if (editing) {
                            Button(
                                onClick = { attempt { viewModel.changeConnection(address, headers.toList()) } },
                                enabled = address.isNotBlank(),
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(stringResource(R.string.save_connection)) }
                            TextButton(onClick = { check() }, enabled = address.isNotBlank()) { Text(stringResource(R.string.sign_in_again)) }
                        } else {
                            Button(
                                onClick = { check() },
                                enabled = address.isNotBlank(),
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(stringResource(R.string.connect)) }
                        }
                    }
                    headers.forEachIndexed { index, header ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Field(
                                    header.name, { headers[index] = header.copy(name = it) }, R.string.header_name, Modifier.fillMaxWidth(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                                )
                                SecretField(header.value, { headers[index] = header.copy(value = it) }, R.string.header_value, Modifier.fillMaxWidth())
                            }
                            IconButton(onClick = { headers.removeAt(index) }) {
                                Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.remove_header))
                            }
                        }
                    }
                    TextButton(onClick = { headers.add(Header("", "")) }) { Text(stringResource(R.string.add_header)) }
                }

                ConnectStep.LOGIN -> {
                    val offered = options
                    Text(address.trim(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (signInAgain) Text(stringResource(R.string.sign_in_again_hint))
                    notice?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.primary) }
                    if (withKey) {
                        SecretField(key, { key = it }, R.string.api_key, Modifier.fillMaxWidth())
                    } else if (offered?.passwordLogin == true) {
                        // Named for password managers.
                        Field(
                            username, { username = it },
                            R.string.username, Modifier.fillMaxWidth().semantics { contentType = ContentType.Username },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false),
                        )
                        SecretField(password, { password = it }, R.string.password, Modifier.fillMaxWidth().semantics { contentType = ContentType.Password })
                    }
                    if (insecure) Text(stringResource(R.string.insecure_warning), color = MaterialTheme.colorScheme.error)
                    error?.let { Text(serverProblem(it), color = MaterialTheme.colorScheme.error) }
                    if (noBrowser) Text(stringResource(R.string.no_browser), color = MaterialTheme.colorScheme.error)
                    if (busy || offered == null) {
                        LoadingIndicator()
                    } else {
                        if (withKey) {
                            Button(
                                onClick = { attempt { viewModel.connect(address, key, headers.toList()) } },
                                enabled = key.isNotBlank(),
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(stringResource(R.string.connect)) }
                        } else if (offered.passwordLogin) {
                            Button(
                                onClick = {
                                    autofill?.commit()
                                    attempt { viewModel.signIn(address, username, password, "", headers.toList()) }
                                },
                                enabled = username.isNotBlank() && password.isNotEmpty(),
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(stringResource(R.string.sign_in)) }
                        }
                        offered.ssoName?.let { name ->
                            FilledTonalButton(
                                onClick = {
                                    attempt {
                                        val page = viewModel.startBrowserSignIn(address, headers.toList())
                                        CustomTabsIntent.Builder().build().launchUrl(context, page.toUri())
                                    }
                                },
                                shapes = ButtonDefaults.shapes(),
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text(stringResource(R.string.login_with, name)) }
                        }
                        if (offered.passwordReset) {
                            // The web app's own page: it sends mail with a link back to it.
                            TextButton(onClick = {
                                attempt { CustomTabsIntent.Builder().build().launchUrl(context, "${normalizeServerUrl(address)}/passwordreset.php".toUri()) }
                            }) { Text(stringResource(R.string.forgot_password)) }
                        }
                        if (offered.registration) {
                            TextButton(onClick = {
                                notice = null
                                error = null
                                step = ConnectStep.REGISTER
                            }) { Text(stringResource(R.string.register)) }
                        }
                        TextButton(onClick = {
                            withKey = !withKey
                            error = null
                        }) { Text(stringResource(if (withKey) R.string.use_password else R.string.use_api_key)) }
                        if (!signInAgain) {
                            TextButton(onClick = {
                                error = null
                                step = ConnectStep.SERVER
                            }) { Text(stringResource(R.string.edit_connection)) }
                        }
                    }
                }

                ConnectStep.TOTP -> {
                    Text(stringResource(R.string.two_factor_code_hint))
                    Field(
                        // The authenticator's code: the hint password managers with a code of their own look for.
                        code, { code = it }, R.string.two_factor_code,
                        Modifier.fillMaxWidth().semantics { contentType = ContentType("2faAppOTPCode") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                    )
                    error?.let { Text(serverProblem(it), color = MaterialTheme.colorScheme.error) }
                    if (busy) {
                        LoadingIndicator()
                    } else {
                        Button(
                            onClick = {
                                autofill?.commit()
                                attempt { viewModel.signIn(address, username, password, code, headers.toList()) }
                            },
                            enabled = code.isNotBlank(),
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.sign_in)) }
                    }
                }

                ConnectStep.REGISTER -> {
                    var firstName by rememberSaveable { mutableStateOf("") }
                    var lastName by rememberSaveable { mutableStateOf("") }
                    var email by rememberSaveable { mutableStateOf("") }
                    var confirm by remember { mutableStateOf("") }
                    val locale = LocalConfiguration.current.locales[0]
                    var currency by rememberSaveable {
                        mutableStateOf(
                            runCatching { java.util.Currency.getInstance(locale).currencyCode }.getOrNull()
                                ?.takeIf { code -> Defaults.currencies.any { it.first == code } } ?: "USD",
                        )
                    }
                    var language by rememberSaveable {
                        mutableStateOf(SERVER_LANGUAGES.firstOrNull { it.first == locale.language }?.first ?: "en")
                    }
                    Text(address.trim(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Field(
                        username, { username = it }, R.string.username, Modifier.fillMaxWidth().semantics { contentType = ContentType.NewUsername },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false),
                    )
                    Field(firstName, { firstName = it }, R.string.first_name, Modifier.fillMaxWidth())
                    Field(lastName, { lastName = it }, R.string.last_name, Modifier.fillMaxWidth())
                    Field(
                        email, { email = it }, R.string.email, Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false),
                    )
                    SecretField(password, { password = it }, R.string.password, Modifier.fillMaxWidth().semantics { contentType = ContentType.NewPassword })
                    SecretField(confirm, { confirm = it }, R.string.repeat_password, Modifier.fillMaxWidth())
                    val mismatch = confirm.isNotEmpty() && confirm != password
                    if (mismatch) Text(stringResource(R.string.passwords_dont_match), color = MaterialTheme.colorScheme.error)
                    MenuField(
                        R.string.currency, currency,
                        Defaults.currencies.map { it.first to "${it.first} · ${it.second}" },
                        { currency = it }, Modifier.fillMaxWidth(),
                    )
                    MenuField(R.string.language, language, SERVER_LANGUAGES.map { it.first to it.second }, { language = it }, Modifier.fillMaxWidth())
                    if (insecure) Text(stringResource(R.string.insecure_warning), color = MaterialTheme.colorScheme.error)
                    error?.let { Text(serverProblem(it), color = MaterialTheme.colorScheme.error) }
                    if (busy) {
                        LoadingIndicator()
                    } else {
                        Button(
                            onClick = {
                                autofill?.commit()
                                attempt {
                                    val mustVerify = viewModel.register(
                                        address, headers.toList(),
                                        Registration(username, firstName, lastName, email, password, confirm, currency, language),
                                    )
                                    // As the web app: back to the login page, the new account's name in place.
                                    password = ""
                                    notice = if (mustVerify) R.string.user_email_waiting_verification else R.string.registration_successful
                                    options = options?.copy(noUsers = false)
                                    step = ConnectStep.LOGIN
                                }
                            },
                            enabled = username.isNotBlank() && email.isNotBlank() && password.isNotEmpty() && confirm == password,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.register)) }
                        if (options?.noUsers == false) {
                            TextButton(onClick = {
                                error = null
                                step = ConnectStep.LOGIN
                            }) { Text(stringResource(R.string.sign_in)) }
                        } else {
                            // No login to go back to: a wrong server is changed here.
                            TextButton(onClick = {
                                error = null
                                step = ConnectStep.SERVER
                            }) { Text(stringResource(R.string.edit_connection)) }
                        }
                    }
                }
            }
        }
    }
}

/** Over whichever screen the app comes back to from the browser. */
@Composable
fun BrowserReturnDialog(state: BrowserReturn, onDismiss: () -> Unit) {
    when (state) {
        BrowserReturn.Working -> Dialog(onDismissRequest = {}) { LoadingIndicator() }
        is BrowserReturn.Failed -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.sign_in_failed)) },
            text = { Text(serverProblem(state.error)) },
            confirmButton = { ConfirmButton(R.string.ok, onClick = onDismiss) },
        )
    }
}

/** Shown on the sections while the server cannot be reached, or turns the app away. */
@Composable
fun SyncProblem(error: ServerException, sync: Sync) {
    Card(Modifier.fillMaxWidth(), colors = filledCard()) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.showing_copy), style = MaterialTheme.typography.titleSmall)
            Text(serverProblem(error), style = MaterialTheme.typography.bodySmall)
            // What a new sign-in, or new headers, would mend.
            val mendable = error.problem == ServerException.Problem.KEY_REJECTED ||
                error.problem == ServerException.Problem.BLOCKED || error.problem == ServerException.Problem.REDIRECTED
            Row {
                if (mendable) TextButton(onClick = sync.signIn) { Text(stringResource(R.string.sign_in_again)) }
                TextButton(onClick = sync.refresh) { Text(stringResource(R.string.retry)) }
            }
        }
    }
}

@Composable
fun FailureDialog(error: ServerException, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.change_failed)) },
        text = { Text(serverProblem(error)) },
        confirmButton = { ConfirmButton(R.string.ok, onClick = onDismiss) },
    )
}

/** Offers to put the phone's own data on the server, in place of what is there. */
@Composable
fun CopyOffer(onCopy: () -> Unit, onDismiss: () -> Unit) {
    ReplaceDialog(R.string.copy_title, R.string.copy_body, R.string.replace_server_data, onCopy, onDismiss)
}
