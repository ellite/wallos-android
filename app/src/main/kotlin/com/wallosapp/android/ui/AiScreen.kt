@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import androidx.compose.foundation.layout.width
import androidx.compose.animation.animateContentSize
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import com.wallosapp.android.R
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wallosapp.core.AiException
import java.util.Locale
import kotlinx.coroutines.launch
import com.wallosapp.core.Ai
import com.wallosapp.core.AiProvider
import com.wallosapp.core.AiType
import com.wallosapp.core.Recommendation
import com.wallosapp.core.ai
import com.wallosapp.core.aiModels
import com.wallosapp.core.deleteRecommendation
import com.wallosapp.core.generateRecommendations
import com.wallosapp.core.saveAi

private const val CLOSED = -1

@Composable
fun AiScreen(viewModel: AppViewModel, connected: Boolean, onBack: () -> Unit) {
    if (connected) ServerAiScreen(viewModel, onBack) else LocalAiScreen(viewModel, onBack)
}

@Composable
private fun ServerAiScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    ServerPage(viewModel, stringResource(R.string.ai_recommendations), onBack, load = { it.ai() }) { ai, calls ->
        val saved = stringResource(R.string.saved)
        Providers(
            ai, calls.busy,
            store = { providers, active, enabled, schedule -> calls.run({ it.saveAi(providers, active, enabled, schedule) }, saved) },
            models = { type, key, host, _, done -> calls.run({ it.aiModels(type, key, host) }) { done(it) } },
            onServer = true,
        )
        if (ai.providers.isNotEmpty()) {
            val done = stringResource(R.string.recommendations_ready)
            Button(
                onClick = { calls.run({ it.generateRecommendations() }, done) },
                enabled = !calls.busy && ai.enabled,
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.generate_now)) }
            if (calls.busy) Text(stringResource(R.string.generate_hint))
        }
        ai.recommendations.forEach { recommendation ->
            RecommendationCard(recommendation) { calls.run({ it.deleteRecommendation(recommendation.id) }) }
        }
    }
}

/** The same page for an app without a server: the providers and recommendations are kept on the phone. */
@Composable
private fun LocalAiScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    val ai by viewModel.localAi.collectAsStateWithLifecycle()
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<AiException?>(null) }
    var modelProblem by remember { mutableStateOf<AiException?>(null) }
    val messages = remember { SnackbarHostState() }
    val done = stringResource(R.string.recommendations_ready)
    val saved = stringResource(R.string.saved)
    val language = LocalConfiguration.current.locales[0].getDisplayLanguage(Locale.ENGLISH)
    val hasActive = subscriptions.orEmpty().any { !it.subscription.inactive }

    Scaffold(
        topBar = { TopAppBar(colors = barColors(), title = { Text(stringResource(R.string.ai_recommendations)) }, navigationIcon = { BackButton(onBack) }) },
        snackbarHost = { MessageHost(messages) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            Column(
                Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val current = ai
                if (current == null) {
                    LoadingIndicator(Modifier.align(Alignment.CenterHorizontally))
                } else {
                    Providers(
                        current, busy,
                        store = { providers, active, _, _ ->
                            viewModel.saveLocalAi(providers, active)
                            scope.launch { messages.showSnackbar(saved) }
                        },
                        models = { type, key, host, id, onModels ->
                            busy = true
                            scope.launch {
                                try {
                                    onModels(viewModel.localAiModels(type, key, host, id))
                                } catch (error: AiException) {
                                    modelProblem = error
                                } finally {
                                    busy = false
                                }
                            }
                        },
                        onServer = false,
                    )
                    Text(stringResource(R.string.ai_local_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (current.providers.isNotEmpty()) {
                        Button(
                            onClick = {
                                busy = true
                                scope.launch {
                                    try {
                                        viewModel.generateLocalRecommendations(language)
                                        messages.showSnackbar(done)
                                    } catch (error: AiException) {
                                        problem = error
                                    } finally {
                                        busy = false
                                    }
                                }
                            },
                            enabled = !busy && hasActive,
                            shapes = ButtonDefaults.shapes(),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.generate_now)) }
                        if (!hasActive) Text(stringResource(R.string.ai_needs_subscriptions))
                        if (busy) Text(stringResource(R.string.generate_hint))
                    }
                    current.recommendations.forEach { recommendation ->
                        RecommendationCard(recommendation) { viewModel.deleteLocalRecommendation(recommendation.id) }
                    }
                }
            }
            if (busy) LinearWavyProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
        }
    }
    (problem ?: modelProblem)?.let { error ->
        AlertDialog(
            onDismissRequest = { problem = null; modelProblem = null },
            title = { Text(stringResource(R.string.ai_recommendations)) },
            text = { Text(aiProblemText(error)) },
            confirmButton = { TextButton(onClick = { problem = null; modelProblem = null }) { Text(stringResource(R.string.ok)) } },
        )
    }
}

@Composable
private fun aiProblemText(error: AiException): String = when (error.reason) {
    AiException.Reason.SETTINGS -> stringResource(R.string.ai_error_settings)
    AiException.Reason.UNREACHABLE -> stringResource(R.string.ai_error_unreachable)
    AiException.Reason.UNREADABLE -> stringResource(R.string.ai_error_unreadable)
    AiException.Reason.PROVIDER -> stringResource(R.string.ai_error_provider, error.message.orEmpty())
}

@Composable
fun RecommendationCard(recommendation: Recommendation, onDelete: () -> Unit) {
    // Asked here, so the dashboard and the settings page both do.
    var deleting by rememberSaveable(recommendation.id) { mutableStateOf(false) }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text(stringResource(R.string.delete_confirm, recommendation.title)) },
            text = { Text(stringResource(R.string.delete_confirm_body)) },
            confirmButton = {
                ConfirmButton(R.string.delete, destructive = true) {
                    deleting = false
                    onDelete()
                }
            },
            dismissButton = { CancelButton { deleting = false } },
        )
    }
    // The title and the saving; the rest on a tap.
    var open by rememberSaveable(recommendation.id) { mutableStateOf(false) }
    Card(onClick = { open = !open }, modifier = Modifier.fillMaxWidth(), colors = filledCard()) {
        Column(Modifier.animateContentSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(recommendation.title, style = MaterialTheme.typography.titleSmallEmphasized)
                    Text(recommendation.savings, color = MaterialTheme.colorScheme.primary)
                }
                // Points down while there is more to see, and turns over once it shows.
                val turn by animateFloatAsState(if (open) 270f else 90f)
                Icon(
                    painterResource(R.drawable.ic_chevron_right),
                    contentDescription = stringResource(if (open) R.string.hide_details else R.string.show_details),
                    modifier = Modifier.rotate(turn),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (open) {
                Text(recommendation.description, style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { deleting = true }, modifier = Modifier.align(Alignment.End)) {
                    Text(stringResource(R.string.delete))
                }
            }
        }
    }
}

@Composable
private fun Providers(
    ai: Ai,
    busy: Boolean,
    store: (providers: List<AiProvider>, active: Int, enabled: Boolean, schedule: String) -> Unit,
    /** Lists the provider's models: type, key, host and the id of the provider being edited, then the answer. */
    models: (AiType, String, String, Int, (List<String>) -> Unit) -> Unit,
    /** Only a server switches the recommendations on and off, and runs them on a schedule. */
    onServer: Boolean,
) {
    var editing by rememberSaveable { mutableStateOf(CLOSED) }

    if (ai.providers.isNotEmpty()) {
        if (onServer) {
            SwitchRow(R.string.enabled, ai.enabled) { store(ai.providers, ai.active, it, ai.schedule) }
            MenuField(
                R.string.schedule, ai.schedule,
                listOf(
                    "manual" to stringResource(R.string.schedule_manual),
                    "weekly" to stringResource(R.string.schedule_weekly),
                    "monthly" to stringResource(R.string.schedule_monthly),
                ),
                { store(ai.providers, ai.active, ai.enabled, it) }, Modifier.fillMaxWidth(),
            )
        }
        Group {
            ai.providers.forEachIndexed { index, provider ->
                SegmentedListItem(
                    onClick = { editing = index },
                    shapes = segment(index, ai.providers.size),
                    colors = segmentColors(),
                    leadingContent = {
                        RadioButton(index == ai.active, onClick = { store(ai.providers, index, ai.enabled, ai.schedule) })
                    },
                    supportingContent = { Text(provider.model) },
                ) { Text(provider.type.title) }
            }
        }
    } else {
        Text(stringResource(if (onServer) R.string.ai_hint else R.string.ai_hint_local))
    }
    FilledTonalButton(onClick = { editing = ai.providers.size }, shapes = ButtonDefaults.shapes()) {
        Text(stringResource(R.string.add_provider))
    }

    if (editing != CLOSED) {
        val existing = ai.providers.getOrNull(editing)
        ProviderDialog(
            existing, busy, models, onServer,
            onDismiss = { editing = CLOSED },
            onSave = { provider ->
                val list = if (existing == null) ai.providers + provider else ai.providers.map { if (it == existing) provider else it }
                // A first provider is switched on, ready to use.
                store(list, if (existing == null) list.lastIndex else ai.active, ai.enabled || ai.providers.isEmpty(), ai.schedule)
                editing = CLOSED
            },
            onDelete = existing?.let {
                {
                    val list = ai.providers - it
                    store(list, ai.active.coerceAtMost(list.lastIndex).coerceAtLeast(0), ai.enabled && list.isNotEmpty(), ai.schedule)
                    editing = CLOSED
                }
            },
        )
    }
}

@Composable
private fun ProviderDialog(
    existing: AiProvider?,
    busy: Boolean,
    fetchModels: (AiType, String, String, Int, (List<String>) -> Unit) -> Unit,
    onServer: Boolean,
    onDismiss: () -> Unit,
    onSave: (AiProvider) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var type by remember { mutableStateOf(existing?.type ?: AiType.CHATGPT) }
    var key by remember { mutableStateOf("") }
    var host by remember { mutableStateOf(existing?.host.orEmpty()) }
    var model by remember { mutableStateOf(existing?.model.orEmpty()) }
    var models by remember { mutableStateOf<List<String>>(emptyList()) }
    // The server keeps a saved key only while it would go to the same place.
    val keeps = existing != null && existing.hasKey && type == existing.type && (!type.needsHost || host.trim() == existing.host)
    val complete = model.isNotBlank() && (!type.needsKey || key.isNotBlank() || keeps) && (!type.needsHost || host.isNotBlank())
    val container = MaterialTheme.colorScheme.surfaceContainerHighest
    val plain = KeyboardOptions(autoCorrectEnabled = false)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing == null) R.string.add_provider else R.string.provider)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                MenuField(
                    R.string.provider, type, AiType.entries.map { it to it.title },
                    { type = it; models = emptyList() }, Modifier.fillMaxWidth(), container = container,
                )
                if (type.needsHost) {
                    Field(
                        host, { host = it }, R.string.server_url, Modifier.fillMaxWidth(), container = container,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
                    )
                }
                if (type != AiType.OLLAMA) {
                    SecretField(key, { key = it }, R.string.api_key, Modifier.fillMaxWidth(), container = container)
                    if (keeps) Text(stringResource(R.string.key_kept), style = MaterialTheme.typography.bodySmall)
                }
                Field(model, { model = it }, R.string.model, Modifier.fillMaxWidth(), container = container, keyboardOptions = plain)
                if (models.isNotEmpty()) {
                    SheetField(
                        R.string.available_models, model, models.map { Choice(it, it) }, setOf(model), { model = it },
                        Modifier.fillMaxWidth(), container = container,
                    )
                }
                FilledTonalButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = {
                        val chosen = type
                        val entered = key.trim()
                        val address = host.trim()
                        fetchModels(chosen, entered, address, existing?.id ?: 0) { models = it }
                    },
                    // The server needs the key itself to list models; the phone has the saved one.
                    enabled = !busy && (!type.needsKey || key.isNotBlank() || (!onServer && keeps)) && (!type.needsHost || host.isNotBlank()),
                ) { Text(stringResource(R.string.fetch_models)) }
            }
        },
        confirmButton = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                onDelete?.let {
                    TextButton(onClick = it, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                        Text(stringResource(R.string.delete))
                    }
                }
                Spacer(Modifier.weight(1f))
                CancelButton(onDismiss)
                Spacer(Modifier.width(8.dp))
                Button(
                    shapes = ButtonDefaults.shapes(),
                    onClick = {
                        onSave(
                            AiProvider(
                                id = existing?.id ?: 0, type = type, model = model.trim(),
                                host = if (type.needsHost) host.trim() else "", apiKey = key.trim(), hasKey = keeps,
                            ),
                        )
                    },
                    enabled = complete,
                ) { Text(stringResource(R.string.save)) }
            }
        },
    )
}
