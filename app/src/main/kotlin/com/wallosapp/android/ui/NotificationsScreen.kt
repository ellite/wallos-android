@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.border
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wallosapp.android.R
import com.wallosapp.android.data.AppSettings
import com.wallosapp.android.sendTestNotification
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** The longest notice the web form offers. */
private const val MAX_NOTICE_DAYS = 180

@Composable
fun noticeName(days: Int): String =
    if (days == 0) stringResource(R.string.on_due_date) else pluralStringResource(R.plurals.days_before, days, days)

/** Choices for how long before a payment; [defaultDays] adds "as in settings" as -1. */
@Composable
fun noticeChoices(defaultDays: Int?): List<Choice<Int>> {
    val first = defaultDays?.let { listOf(Choice(-1, stringResource(R.string.notify_default, noticeName(it)))) }.orEmpty()
    return first + (0..MAX_NOTICE_DAYS).map { Choice(it, noticeName(it)) }
}

@Composable
fun NotificationsScreen(viewModel: AppViewModel, settings: AppSettings, onBack: () -> Unit, onChannels: () -> Unit) {
    val context = LocalContext.current
    val permission = rememberNotificationPermission(fallBackToSettings = true)
    var choosingTime by rememberSaveable { mutableStateOf(false) }
    val time = LocalTime.ofSecondOfDay(settings.notifyMinute * 60L)

    Scaffold(
        topBar = { TopAppBar(colors = barColors(), title = { Text(stringResource(R.string.notifications)) }, navigationIcon = { BackButton(onBack) }) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!permission.granted) {
                Card(Modifier.fillMaxWidth(), colors = filledCard()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.notifications_blocked))
                        Button(onClick = permission.request, shapes = ButtonDefaults.shapes()) {
                            Text(stringResource(R.string.allow_notifications))
                        }
                    }
                }
            }
            Text(stringResource(R.string.notifications_hint))
            if (settings.isConnected) Text(stringResource(R.string.notifications_server))
            SheetField(
                R.string.notify_me, noticeName(settings.notifyDays), noticeChoices(null), setOf(settings.notifyDays),
                { viewModel.setReminders(it, settings.notifyMinute) }, Modifier.fillMaxWidth(),
            )
            SegmentedListItem(
                onClick = { choosingTime = true },
                shapes = segment(0, 1),
                colors = segmentColors(),
                overlineContent = { Text(stringResource(R.string.reminder_time)) },
            ) { Text(time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))) }
            FilledTonalButton(
                onClick = { sendTestNotification(context) },
                enabled = permission.granted,
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(R.string.send_test)) }
            if (settings.isConnected) {
                SegmentedListItem(
                    onClick = onChannels,
                    shapes = segment(0, 1),
                    colors = segmentColors(),
                    trailingContent = { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) },
                ) { Text(stringResource(R.string.server_channels)) }
            }
        }
    }

    if (choosingTime) {
        val state = rememberTimePickerState(time.hour, time.minute, DateFormat.is24HourFormat(context))
        AlertDialog(
            onDismissRequest = { choosingTime = false },
            text = { TimePicker(state) },
            confirmButton = {
                ConfirmButton(R.string.ok) {
                    viewModel.setReminders(settings.notifyDays, state.hour * 60 + state.minute)
                    choosingTime = false
                }
            },
            dismissButton = { CancelButton { choosingTime = false } },
        )
    }
}
