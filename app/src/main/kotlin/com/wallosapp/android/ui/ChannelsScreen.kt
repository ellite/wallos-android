@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import androidx.compose.foundation.border
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.wallosapp.android.R
import com.wallosapp.core.Channel
import com.wallosapp.core.ChannelField
import com.wallosapp.core.ChannelState
import com.wallosapp.core.FieldKind
import com.wallosapp.core.NotificationSettings
import com.wallosapp.core.notificationSettings
import com.wallosapp.core.saveChannel
import com.wallosapp.core.saveNotificationDefaults
import com.wallosapp.core.switchChannel
import com.wallosapp.core.testChannel

private fun fieldLabel(channel: Channel, field: ChannelField): Int = when (field.key) {
    "smtpaddress" -> R.string.smtp_address
    "smtpport" -> R.string.smtp_port
    "encryption" -> R.string.encryption
    "smtpusername" -> R.string.smtp_username
    "smtppassword" -> R.string.smtp_password
    "fromemail" -> R.string.from_email
    "otheremails" -> R.string.other_emails
    "url", "webhook_url" -> R.string.webhook_url
    "gotify_url" -> R.string.server_url
    "host" -> R.string.host
    "topic" -> R.string.topic
    "headers" -> R.string.custom_headers
    "bot_username" -> R.string.bot_username
    "bot_avatar" -> R.string.bot_avatar
    "bot_icon_emoji" -> R.string.bot_emoji
    "bot_token" -> R.string.bot_token
    "chat_id" -> R.string.chat_id
    "user_key" -> R.string.user_key
    "sendkey" -> R.string.send_key
    "payload" -> R.string.payload
    "cancelation_payload" -> R.string.cancellation_payload
    "ignore_ssl" -> R.string.ignore_ssl
    else -> if (channel == Channel.PUSHPLUS || channel == Channel.PUSHOVER || channel == Channel.GOTIFY) R.string.token else R.string.value
}

/** What the server sends its own notifications through. */
@Composable
fun ChannelsScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    var open by rememberSaveable { mutableStateOf<Channel?>(null) }
    val close = { open = null }
    BackHandler(enabled = open != null, onBack = close)

    ServerPage(
        viewModel, open?.title ?: stringResource(R.string.server_channels), if (open == null) onBack else close,
        load = { it.notificationSettings() },
    ) { settings, calls ->
        val channel = open
        if (channel == null) {
            ChannelList(settings, calls) { open = it }
        } else {
            ChannelForm(channel, settings.channels.getValue(channel), calls)
        }
    }
}

@Composable
private fun ChannelList(settings: NotificationSettings, calls: ServerCalls, onOpen: (Channel) -> Unit) {
    Text(stringResource(R.string.server_channels_hint))
    SwitchRow(R.string.period_summary, settings.periodSummary) { on ->
        calls.run({ it.saveNotificationDefaults(settings.days, on) })
    }
    Group {
        val count = Channel.entries.size
        Channel.entries.forEachIndexed { index, channel ->
            val enabled = settings.channels.getValue(channel).enabled
            SegmentedListItem(
                onClick = { onOpen(channel) },
                shapes = segment(index, count),
                colors = segmentColors(),
                supportingContent = { Text(stringResource(if (enabled) R.string.enabled else R.string.disabled)) },
                trailingContent = { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) },
            ) { Text(channel.title) }
        }
    }
}

@Composable
private fun ChannelForm(channel: Channel, state: ChannelState, calls: ServerCalls) {
    var enabled by remember(channel) { mutableStateOf(state.enabled) }
    // Not saveable: some of these are secrets.
    val values = remember(channel) {
        mutableStateMapOf<String, String>().apply {
            putAll(state.values)
            if (channel == Channel.EMAIL && state.values["encryption"].isNullOrEmpty()) put("encryption", "tls")
        }
    }
    var edited by remember(channel) { mutableStateOf(false) }
    var confirming by remember(channel) { mutableStateOf(false) }
    val saved = stringResource(R.string.saved)
    val sent = stringResource(R.string.test_sent)
    // Saved secrets are not sent to the phone, so saving without one removes it.
    val removed = channel.fields.filter { it.key in state.storedSecrets && values[it.key].isNullOrEmpty() }

    fun set(key: String, value: String) {
        values[key] = value
        edited = true
    }

    fun save() {
        val fields = values.toMap()
        val on = enabled
        calls.run({ it.saveChannel(channel, on, fields) }, saved) { edited = false }
    }

    SwitchRow(R.string.enabled, enabled) { on ->
        enabled = on
        // With nothing else changed, the server can switch it and keep its secrets.
        val setUp = state.storedSecrets.isNotEmpty() || state.values.values.any { it.isNotEmpty() }
        if (setUp && !edited) {
            calls.run({ it.switchChannel(channel, on) }, saved)
        }
    }
    channel.fields.forEach { field ->
        val value = values[field.key].orEmpty()
        val label = fieldLabel(channel, field)
        when {
            field.kind == FieldKind.SWITCH -> SwitchRow(label, value == "1") { set(field.key, if (it) "1" else "0") }
            field.key == "encryption" -> MenuField(
                label, value, listOf("none" to stringResource(R.string.none), "tls" to "TLS", "ssl" to "SSL"),
                { set(field.key, it) }, Modifier.fillMaxWidth(),
            )
            field.kind == FieldKind.SECRET -> {
                SecretField(value, { set(field.key, it) }, label, Modifier.fillMaxWidth())
                if (field.key in state.storedSecrets) {
                    Text(stringResource(R.string.secret_saved), style = MaterialTheme.typography.bodySmall)
                }
            }
            else -> Field(
                value, { set(field.key, it) }, label, Modifier.fillMaxWidth(),
                singleLine = field.kind != FieldKind.MULTILINE,
                minLines = if (field.kind == FieldKind.MULTILINE) 3 else 1,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (field.kind == FieldKind.NUMBER) KeyboardType.Number else KeyboardType.Text,
                    autoCorrectEnabled = false,
                ),
            )
        }
    }
    Button(
        onClick = { if (removed.isEmpty()) save() else confirming = true },
        enabled = !calls.busy,
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(R.string.save)) }
    FilledTonalButton(
        onClick = {
            val fields = values.toMap()
            calls.run({ it.testChannel(channel, fields) }, sent)
        },
        enabled = !calls.busy,
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(R.string.send_test)) }

    if (confirming) {
        val names = removed.map { stringResource(fieldLabel(channel, it)) }.joinToString()
        AlertDialog(
            onDismissRequest = { confirming = false },
            text = { Text(stringResource(R.string.secret_remove, names)) },
            confirmButton = {
                ConfirmButton(R.string.save) { confirming = false; save() }
            },
            dismissButton = { CancelButton { confirming = false } },
        )
    }
}
