@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import java.time.ZoneOffset
import com.wallosapp.core.eventDescription
import com.wallosapp.android.data.SubscriptionDetails
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import android.provider.CalendarContract
import android.content.Intent
import android.content.Context
import android.content.ActivityNotFoundException
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.Card
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.Alignment
import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.produceState
import com.wallosapp.android.data.Subscription
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.Surface
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import com.wallosapp.android.R

@Composable
fun DetailsScreen(viewModel: AppViewModel, id: Long, onBack: () -> Unit, onEdit: () -> Unit, showBack: Boolean = true) {
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val today by viewModel.today.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val notifyDays = viewModel.settings.collectAsStateWithLifecycle().value?.notifyDays ?: 1
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val item = subscriptions?.firstOrNull { it.subscription.id == id }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = barColors(),
                // A little less than the usual 64dp, which is a lot of room above the logo.
                expandedHeight = 56.dp,
                title = {},
                navigationIcon = { if (showBack) BackButton(onBack) },
                actions = {
                    IconButton(onClick = onEdit, enabled = item != null) {
                        Icon(painterResource(R.drawable.ic_edit), contentDescription = stringResource(R.string.edit))
                    }
                    val context = LocalContext.current
                    IconButton(onClick = { item?.let { addToCalendar(context, it) } }, enabled = item != null) {
                        Icon(painterResource(R.drawable.ic_calendar), contentDescription = stringResource(R.string.add_to_calendar))
                    }
                    IconButton(
                        onClick = dropUnlessResumed {
                            viewModel.clone(id)
                            onBack()
                        },
                        enabled = item != null,
                    ) {
                        Icon(painterResource(R.drawable.ic_copy), contentDescription = stringResource(R.string.clone))
                    }
                    IconButton(onClick = { confirmDelete = true }, enabled = item != null) {
                        Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(R.string.delete))
                    }
                },
            )
        },
        bottomBar = {
            item?.subscription?.url?.takeIf { it.isNotBlank() }?.let { WebsiteButton(it) }
        },
    ) { padding ->
        if (item == null) return@Scaffold
        val subscription = item.subscription
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // The subscription on its own, then what it costs, then when it is due, then the rest.
            // Without a logo of its own there is nothing to show: a lone letter in a big box is no picture.
            val hasLogo = subscription.logo?.let(LocalLogoFile.current)?.isFile == true
            if (!hasLogo) {
                Spacer(Modifier.height(4.dp))
            } else {
                // Tall and square logos fit a square; a wide one has room to spread.
                val shape = rememberLogoShape(subscription)
                if (shape != null && shape > 1.3f) {
                    // As wide as the screen allows without growing taller than 100dp, so the frame is the picture and no more.
                    val width = minOf(288.dp, 100.dp * shape)
                    SubscriptionIcon(subscription, Modifier.widthIn(max = width).fillMaxWidth().aspectRatio(shape).trimmed(bottom = 12.dp), size = 100.dp)
                } else {
                    SubscriptionIcon(subscription, Modifier.trimmed(bottom = 12.dp), size = 128.dp)
                }
            }
            Text(
                subscription.name, Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.headlineMediumEmphasized, textAlign = TextAlign.Center,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // The web panel's chips.
                if (subscription.inactive) Chip(R.string.inactive)
                if (subscription.cycle.recurring && !subscription.inactive && item.isPaid(today)) Chip(R.string.paid)
                Chip(
                    when {
                        !subscription.cycle.recurring -> R.string.renewal_one_time
                        subscription.autoRenew -> R.string.renewal_automatic
                        else -> R.string.renewal_manual
                    },
                )
            }
            Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.primaryContainer) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        formatMoney(subscription.price, item.currency),
                        style = MaterialTheme.typography.displayMediumEmphasized, color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                    if (subscription.cycle.recurring) {
                        Text(
                            scheduleName(subscription.cycle, subscription.frequency),
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                        )
                    }
                }
            }

            val current = subscription.cycle.recurring && !subscription.inactive
            if (current) {
                val progress = item.progress(today)
                Panel {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(dueText(subscription.nextPayment, today), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            Text(formatDate(subscription.nextPayment), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        LinearProgressIndicator(progress = { (progress / 100f).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(8.dp), drawStopIndicator = {})
                        Text(stringResource(R.string.billing_progress, progress), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                val paid = item.isPaid(today)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { viewModel.setPaid(id, !paid) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) {
                        Icon(painterResource(R.drawable.ic_check), contentDescription = null, Modifier.padding(end = 8.dp))
                        Text(stringResource(if (paid) R.string.unmark_paid else R.string.mark_paid))
                    }
                    if (!subscription.autoRenew) {
                        FilledTonalButton(onClick = { viewModel.renew(id) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.weight(1f)) {
                            Icon(painterResource(R.drawable.ic_renew), contentDescription = null, Modifier.padding(end = 8.dp))
                            Text(stringResource(R.string.renew))
                        }
                    }
                }
            }

            // One panel, a row for each, the next payment already shown above where there is one.
            val rows = buildList {
                if (!current) add((if (subscription.cycle.recurring) R.string.next_payment else R.string.payment_date) to formatDate(subscription.nextPayment))
                subscription.startDate?.let { add(R.string.start_date to formatDate(it)) }
                item.paymentMethod?.let { add(R.string.payment_method to it.name) }
                if (item.payers.isNotEmpty()) add(R.string.paid_by to item.payers.joinToString { it.name })
                if (item.categories.isNotEmpty()) add(R.string.categories to item.categories.joinToString { it.name })
                folders.firstOrNull { it.id == subscription.folderId }?.let { add(R.string.folder to it.name) }
                subscriptions?.firstOrNull { it.subscription.id == subscription.replacementSubscriptionId }
                    ?.let { add(R.string.replaced_with to it.subscription.name) }
                if (subscription.notify) {
                    add(R.string.notify_me to noticeName(subscription.notifyDaysBefore?.takeIf { it >= 0 } ?: notifyDays))
                }
                subscription.cancellationDate?.let { add(R.string.cancellation_notification to formatDate(it)) }
            }
            if (rows.isNotEmpty()) {
                Panel {
                    rows.forEachIndexed { index, (label, value) ->
                        if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                        val icon = item.paymentMethod?.takeIf { label == R.string.payment_method && it.icon != null }
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(stringResource(label), Modifier.weight(0.4f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(Modifier.weight(0.6f), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                                icon?.let { SubscriptionIcon(it.name, it.icon, size = 28.dp) }
                                Text(value, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.End)
                            }
                        }
                    }
                }
            }
            if (subscription.notes.isNotBlank()) {
                Panel {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.notes), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        SelectionContainer { Text(subscription.notes, style = MaterialTheme.typography.bodyLarge) }
                    }
                }
            }
        }

        if (confirmDelete) {
            AlertDialog(
                onDismissRequest = { confirmDelete = false },
                title = { Text(stringResource(R.string.delete_confirm, subscription.name)) },
                text = { Text(stringResource(R.string.delete_confirm_body)) },
                confirmButton = {
                    ConfirmButton(R.string.delete, destructive = true) {
                        confirmDelete = false
                        viewModel.delete(id)
                        onBack()
                    }
                },
                dismissButton = { CancelButton { confirmDelete = false } },
            )
        }
    }
}

/** The logo's width over its height, once read from the file; null without a picture. */
@Composable
private fun rememberLogoShape(subscription: Subscription): Float? {
    val file = subscription.logo?.let(LocalLogoFile.current)?.takeIf { it.isFile }
    return produceState<Float?>(null, file) {
        value = file?.let {
            withContext(Dispatchers.IO) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(it.path, bounds)
                if (bounds.outHeight > 0) bounds.outWidth.toFloat() / bounds.outHeight else null
            }
        }
    }.value
}

/** Takes space off the bottom of what it is on, so that what follows moves up. */
private fun Modifier.trimmed(bottom: Dp) = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, (placeable.height - bottom.roundToPx()).coerceAtLeast(0)) { placeable.place(0, 0) }
}

/** Opens the subscription's website, from the foot of the screen. */
@Composable
private fun WebsiteButton(url: String) {
    val browser = LocalUriHandler.current
    val address = url.trim().let {
        if (it.startsWith("http://", true) || it.startsWith("https://", true)) it else "https://$it"
    }
    // Nothing to do on a phone without a browser, or with an address that is none.
    FilledTonalButton(
        onClick = { runCatching { browser.openUri(address) } },
        shapes = ButtonDefaults.shapes(),
        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Icon(painterResource(R.drawable.ic_open), contentDescription = null, Modifier.padding(end = 8.dp))
        Text(stringResource(R.string.url))
    }
}

@Composable
private fun Chip(label: Int) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
        Text(
            stringResource(label), Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

/** A new entry in the phone's calendar, filled in; nothing is added until it is saved there. */
private fun addToCalendar(context: Context, item: SubscriptionDetails) {
    val start = item.subscription.nextPayment.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val entry = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.Events.TITLE, item.subscription.name)
        .putExtra(CalendarContract.Events.DESCRIPTION, eventDescription(item.exportItem()))
        .putExtra(CalendarContract.Events.EVENT_LOCATION, item.subscription.url)
        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, true)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start)
    try {
        context.startActivity(entry)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.no_calendar, Toast.LENGTH_LONG).show()
    }
}
