@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.wallosapp.android.R
import com.wallosapp.core.ServerException
import com.wallosapp.core.WallosServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Runs calls for a page, one at a time, and asks it to read again afterwards. */
@Stable
class ServerCalls(
    private val viewModel: AppViewModel,
    private val scope: CoroutineScope,
    private val dismissKeyboard: () -> Unit,
    private val changed: () -> Unit,
) {
    var busy by mutableStateOf(false)
        private set
    var problem by mutableStateOf<ServerException?>(null)
    val messages = SnackbarHostState()

    fun <T> run(call: (WallosServer) -> T, message: String? = null, done: (T) -> Unit = {}) {
        if (busy) return
        // The form is sent; what comes of it should be in view.
        dismissKeyboard()
        busy = true
        scope.launch {
            try {
                val result = viewModel.onServer(call)
                busy = false
                done(result)
                changed()
                message?.let { messages.showSnackbar(it) }
            } catch (error: ServerException) {
                busy = false
                problem = error
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                busy = false
                problem = ServerException(ServerException.Problem.NOT_WALLOS)
            }
        }
    }
}

/** A page whose content lives on the server only: loading, failure and then the content. */
@Composable
fun <T : Any> ServerPage(
    viewModel: AppViewModel,
    title: String,
    onBack: () -> Unit,
    load: (WallosServer) -> T,
    content: @Composable ColumnScope.(T, ServerCalls) -> Unit,
) {
    var version by remember { mutableIntStateOf(0) }
    var data by remember { mutableStateOf<T?>(null) }
    var failure by remember { mutableStateOf<ServerException?>(null) }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val calls = remember { ServerCalls(viewModel, scope, { focus.clearFocus() }) { version++ } }

    LaunchedEffect(version) {
        failure = null
        try {
            data = viewModel.onServer(load)
        } catch (error: ServerException) {
            failure = error
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            failure = ServerException(ServerException.Problem.NOT_WALLOS)
        }
    }

    Scaffold(
        topBar = { TopAppBar(colors = barColors(), title = { Text(title) }, navigationIcon = { BackButton(onBack) }) },
        snackbarHost = { MessageHost(calls.messages) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
        Column(
            Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            failure?.let {
                Text(serverProblem(it))
                TextButton(onClick = { version++ }) { Text(stringResource(R.string.retry)) }
            }
            val loaded = data
            if (loaded != null) {
                content(loaded, calls)
            } else if (failure == null) {
                LoadingIndicator(Modifier.align(Alignment.CenterHorizontally))
            }
        }
        // Over the page: taking room for it would push everything down and back.
        if (calls.busy) LinearWavyProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
        }
    }
    calls.problem?.let { FailureDialog(it) { calls.problem = null } }
}

/** A password or key: hidden, and never kept with the screen's saved state. */
@Composable
fun SecretField(
    value: String,
    onChange: (String) -> Unit,
    label: Int,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
) {
    Field(
        value, onChange, label, modifier, container = container,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        visualTransformation = PasswordVisualTransformation(),
    )
}
