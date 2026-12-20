@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wallosapp.android.R
import com.wallosapp.android.data.Subscription
import com.wallosapp.android.data.SubscriptionDetails
import com.wallosapp.core.BillingSchedule
import com.wallosapp.core.Cycle
import com.wallosapp.core.MAX_FREQUENCY
import java.time.LocalDate
import kotlinx.coroutines.launch

/** Waits for the data the form starts from, so its saved state is only set once. */
@Composable
fun EditScreen(viewModel: AppViewModel, id: Long, mainCurrencyCode: String, onDone: () -> Unit) {
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val currencies by viewModel.currencies.collectAsStateWithLifecycle()
    val existing = subscriptions?.firstOrNull { it.subscription.id == id }
    val main = currencies.firstOrNull { it.code == mainCurrencyCode }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = barColors(),
                title = { Text(stringResource(if (id == 0L) R.string.add_subscription else R.string.edit_subscription)) },
                navigationIcon = { BackButton(onDone) },
            )
        },
    ) { padding ->
        val ready = main != null && (id == 0L || existing != null)
        if (!ready) {
            Box(Modifier.fillMaxSize().padding(padding), Alignment.Center) { LoadingIndicator() }
        } else {
            Form(viewModel, existing, main!!.id, Modifier.padding(padding), onDone)
        }
    }
}

private fun parsePrice(text: String): Double? =
    text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }

@Composable
private fun Form(
    viewModel: AppViewModel,
    existing: SubscriptionDetails?,
    mainCurrencyId: Long,
    modifier: Modifier,
    onDone: () -> Unit,
) {
    val currencies by viewModel.currencies.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val methods by viewModel.paymentMethods.collectAsStateWithLifecycle()
    val members by viewModel.members.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val old = existing?.subscription

    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var price by rememberSaveable { mutableStateOf(old?.price?.let { it.toBigDecimal().stripTrailingZeros().toPlainString() }.orEmpty()) }
    var currencyId by rememberSaveable { mutableLongStateOf(old?.currencyId ?: mainCurrencyId) }
    var frequency by rememberSaveable { mutableStateOf((old?.frequency ?: 1).toString()) }
    var cycle by rememberSaveable { mutableStateOf(old?.cycle ?: Cycle.MONTHS) }
    var next by rememberSaveable { mutableStateOf((old?.nextPayment ?: LocalDate.now()).toString()) }
    var start by rememberSaveable { mutableStateOf(old?.startDate?.toString()) }
    var autoRenew by rememberSaveable { mutableStateOf(old?.autoRenew ?: true) }
    var inactive by rememberSaveable { mutableStateOf(old?.inactive ?: false) }
    var methodId by rememberSaveable { mutableStateOf(old?.paymentMethodId) }
    var categoryIds by rememberSaveable { mutableStateOf(existing?.categories?.map { it.id }.orEmpty().toLongArray()) }
    var url by rememberSaveable { mutableStateOf(old?.url.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(old?.notes.orEmpty()) }
    var logo by rememberSaveable { mutableStateOf(old?.logo) }
    var payerIds by rememberSaveable { mutableStateOf(existing?.payers?.map { it.id }.orEmpty().toLongArray()) }
    var folderId by rememberSaveable { mutableStateOf(old?.folderId) }
    var replacementId by rememberSaveable { mutableStateOf(old?.replacementSubscriptionId) }
    var notify by rememberSaveable { mutableStateOf(old?.notify ?: false) }
    var notifyDays by rememberSaveable { mutableStateOf(old?.notifyDaysBefore ?: -1) }
    var cancellation by rememberSaveable { mutableStateOf(old?.cancellationDate?.toString()) }
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val permission = rememberNotificationPermission()
    var submitted by rememberSaveable { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val priceValue = parsePrice(price)
    val frequencyValue = frequency.toIntOrNull()?.takeIf { it in 1..MAX_FREQUENCY }
    val valid = name.isNotBlank() && priceValue != null && (!cycle.recurring || frequencyValue != null)
    val field = Modifier.fillMaxWidth()

    // The save button stays put below the scrolling fields.
    Column(modifier.fillMaxSize().imePadding()) {
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
            // Same order as the web form.
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(
                name, { name = it }, R.string.name, Modifier.weight(1f),
                error = R.string.required.takeIf { submitted && name.isBlank() },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            )
            LogoField(viewModel, name, logo) { logo = it }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Field(
                price, { price = it }, R.string.price, Modifier.weight(1f),
                error = R.string.invalid_number.takeIf { submitted && priceValue == null },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
            SheetField(
                R.string.currency, currencies.firstOrNull { it.id == currencyId }?.code.orEmpty(),
                currencies.map { Choice(it.id, it.name, it.code) }, setOf(currencyId), { currencyId = it }, Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (cycle.recurring) {
                Field(
                    frequency, { frequency = it.filter(Char::isDigit).take(3) }, R.string.every, Modifier.weight(1f),
                    error = R.string.invalid_frequency.takeIf { submitted && frequencyValue == null },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            }
            MenuField(R.string.period, cycle, Cycle.entries.map { it to cycleName(it) }, { cycle = it }, Modifier.weight(1f))
        }
        if (cycle.recurring) SwitchRow(R.string.auto_renew, autoRenew) { autoRenew = it }
        DateField(R.string.start_date, start, { start = it }, clearable = true)
        val startDate = start?.let(LocalDate::parse)
        DateField(
            if (cycle.recurring) R.string.next_payment else R.string.payment_date, next, { next = it!! },
            // The first date after today on the schedule that began on the start date.
            onCalculate = if (startDate == null || !cycle.recurring || frequencyValue == null) {
                null
            } else {
                {
                    BillingSchedule.advance(startDate, frequencyValue, cycle, LocalDate.now().plusDays(1), anchor = startDate)
                        ?.let { next = it.toString() }
                }
            },
        )
        val none = stringResource(R.string.none)
        SheetField(
            R.string.payment_method, methods.firstOrNull { it.id == methodId }?.name ?: none,
            listOf(Choice<Long?>(null, none)) + methods.filter { it.enabled }.map { Choice<Long?>(it.id, it.name, image = it.icon) },
            setOf(methodId), { methodId = it }, field,
        )
        if (members.isNotEmpty()) {
            SheetField(
                R.string.paid_by,
                members.filter { it.id in payerIds }.joinToString { it.name }.ifEmpty { none },
                members.map { Choice(it.id, it.name) }, payerIds.toSet(),
                { id -> payerIds = if (id in payerIds) payerIds.filter { it != id }.toLongArray() else payerIds + id },
                field, multiple = true,
            )
        }
        // "No category" is what having none selected means.
        val choosable = categories.drop(1)
        SheetField(
            R.string.category,
            choosable.filter { it.id in categoryIds }.joinToString { it.name }.ifEmpty { none },
            choosable.map { Choice(it.id, it.name) }, categoryIds.toSet(),
            { id -> categoryIds = if (id in categoryIds) categoryIds.filter { it != id }.toLongArray() else categoryIds + id },
            field, multiple = true,
        )
        if (folders.isNotEmpty()) {
            SheetField(
                R.string.folder, folders.firstOrNull { it.id == folderId }?.name ?: none,
                listOf(Choice<Long?>(null, none)) + folders.map { Choice<Long?>(it.id, it.name) },
                setOf(folderId), { folderId = it }, field,
            )
        }
        SwitchRow(R.string.enable_notifications, notify) {
            notify = it
            if (it) permission.request()
        }
        if (notify) {
            val defaultDays = settings?.notifyDays ?: 1
            val choices = noticeChoices(defaultDays)
            SheetField(
                R.string.notify_me, choices.first { it.key == notifyDays.coerceIn(-1, 180) }.title,
                choices, setOf(notifyDays), { notifyDays = it }, field,
            )
        }
        if (cycle.recurring) {
            DateField(R.string.cancellation_notification, cancellation, {
                cancellation = it
                if (it != null) permission.request()
            }, clearable = true)
        }
        if ((notify || cancellation != null) && !permission.granted) {
            Text(stringResource(R.string.notifications_blocked), color = MaterialTheme.colorScheme.error)
        }
        Field(url, { url = it }, R.string.url, field, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
        Field(notes, { notes = it }, R.string.notes, field, singleLine = false, minLines = 3)
        SwitchRow(R.string.inactive, inactive) { inactive = it }
        val others = subscriptions.orEmpty().map { it.subscription }.filter { it.id != old?.id && !it.inactive }
        if (inactive && others.isNotEmpty()) {
            SheetField(
                R.string.replaced_with, others.firstOrNull { it.id == replacementId }?.name ?: none,
                listOf(Choice<Long?>(null, none)) + others.map { Choice<Long?>(it.id, it.name) },
                setOf(replacementId), { replacementId = it }, field,
            )
        }
    }

        Button(
            onClick = {
                submitted = true
                if (!valid || saving) return@Button
                val row = 
                    (old ?: Subscription(name = "", price = 0.0, currencyId = currencyId, cycle = cycle, frequency = 1, nextPayment = LocalDate.parse(next))).copy(
                        name = name.trim(),
                        price = priceValue!!,
                        currencyId = currencyId,
                        cycle = cycle,
                        frequency = frequencyValue ?: 1,
                        nextPayment = LocalDate.parse(next),
                        startDate = start?.let(LocalDate::parse),
                        autoRenew = autoRenew,
                        inactive = inactive,
                        paymentMethodId = methodId,
                        url = url.trim(),
                        notes = notes.trim(),
                        logo = logo,
                        // The themed variant belongs to the logo it was made from.
                        logoVariant = old?.logoVariant.takeIf { logo == old?.logo },
                        logoTextColor = old?.logoTextColor.takeIf { logo == old?.logo },
                        folderId = folderId,
                        replacementSubscriptionId = replacementId.takeIf { inactive },
                        notify = notify,
                        notifyDaysBefore = notifyDays.takeIf { notify },
                        cancellationDate = cancellation?.takeIf { cycle.recurring }?.let(LocalDate::parse),
                    )
                saving = true
                // A server's copy may hold "No category", which is never listed here, so drop it.
                val chosen = categoryIds.toSet() - setOfNotNull(categories.firstOrNull()?.id)
                scope.launch {
                    if (viewModel.save(row, chosen, payerIds.toSet())) onDone()
                    saving = false
                }
            },
            // Stays as it is while saving, with the progress in it: a greyed-out button looks like nothing is happening.
            shapes = ButtonDefaults.shapes(),
            modifier = field.padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            if (saving) {
                LoadingIndicator(Modifier.size(24.dp), color = MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.width(12.dp))
            }
            Text(stringResource(R.string.save))
        }
    }
}
