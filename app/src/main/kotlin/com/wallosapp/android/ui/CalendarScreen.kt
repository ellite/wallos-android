@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import com.wallosapp.core.calendarFeedUrl
import com.wallosapp.core.ServerException
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wallosapp.android.R
import com.wallosapp.android.data.AppSettings
import com.wallosapp.android.data.SubscriptionDetails
import com.wallosapp.core.BillingSchedule
import com.wallosapp.core.Period
import com.wallosapp.core.toMainCurrency
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle

/** Payment dates in a month or pay period, as the web calendar lists them. */
private fun paymentsIn(range: Period, subscriptions: List<SubscriptionDetails>): Map<LocalDate, List<SubscriptionDetails>> =
    subscriptions.filterNot { it.subscription.inactive }
        .flatMap { item ->
            with(item.subscription) {
                BillingSchedule.occurrences(nextPayment, cycle, frequency, anchorDate, autoRenew, range.start, range.end)
                    .filter { date -> startDate == null || !date.isBefore(startDate) }
                    .map { it to item }
            }
        }
        .groupBy({ it.first }, { it.second })

@Composable
fun CalendarScreen(viewModel: AppViewModel, settings: AppSettings, bottomBar: @Composable () -> Unit, onOpen: (Long) -> Unit) {
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val currencies by viewModel.currencies.collectAsStateWithLifecycle()
    val today by viewModel.today.collectAsStateWithLifecycle()
    val main = currencies.firstOrNull { it.code == settings.mainCurrencyCode }
    val locale = LocalConfiguration.current.locales[0]

    // A day inside the month or period on show.
    var shownText by rememberSaveable { mutableStateOf(today.toString()) }
    var selectedText by rememberSaveable { mutableStateOf<String?>(today.toString()) }
    // Someone who opted into a pay period gets it instead of the calendar month.
    val byPeriod = settings.budget.scopes(today)
    fun rangeOf(day: LocalDate) = if (byPeriod) {
        settings.budget.periodAt(day)
    } else {
        YearMonth.from(day).let { Period(it.atDay(1), it.atEndOfMonth()) }
    }
    val range = rangeOf(LocalDate.parse(shownText))
    val current = today in range.start..range.end
    val selected = selectedText?.let(LocalDate::parse)?.takeIf { it in range.start..range.end }
    val payments = paymentsIn(range, subscriptions.orEmpty())

    fun show(day: LocalDate) {
        shownText = day.toString()
        selectedText = if (today in rangeOf(day).let { it.start..it.end }) today.toString() else null
    }

    val amounts = payments.flatMap { (date, items) ->
        items.map { Triple(date, it, toMainCurrency(it.subscription.price, it.currency.rate) ?: 0.0) }
    }
    val total = amounts.sumOf { it.third }
    val stillDue = amounts.filter { (date, item, _) ->
        with(item.subscription) {
            date in BillingSchedule.stillDue(nextPayment, cycle, frequency, anchorDate, autoRenew, paidAt, today, range.end, startDate)
        }
    }.sumOf { it.third }

    TabPage(bottomBar) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (byPeriod) {
                    periodName(range)
                } else {
                    DateTimeFormatter.ofPattern("LLLL yyyy", locale).format(range.start).replaceFirstChar { it.titlecase(locale) }
                },
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
            if (!current) {
                TextButton(onClick = { show(today) }) { Text(stringResource(R.string.today)) }
            }
            IconButton(onClick = { show(range.start.minusDays(1)) }) {
                Icon(painterResource(R.drawable.ic_chevron_left), contentDescription = stringResource(if (byPeriod) R.string.previous_period else R.string.previous_month))
            }
            IconButton(onClick = { show(range.end.plusDays(1)) }) {
                Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = stringResource(if (byPeriod) R.string.next_period else R.string.next_month))
            }
        }

        val firstDay = if (settings.weekStartsSunday) DayOfWeek.SUNDAY else DayOfWeek.MONDAY
        val leading = (range.start.dayOfWeek.value - firstDay.value + 7) % 7
        val days = generateSequence(range.start) { it.plusDays(1) }.takeWhile { !it.isAfter(range.end) }
        val cells: List<LocalDate?> = List<LocalDate?>(leading) { null } + days.toList()
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row {
                repeat(7) {
                    Text(
                        firstDay.plus(it.toLong()).getDisplayName(TextStyle.SHORT, locale),
                        Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            cells.chunked(7).forEach { week ->
                Row {
                    week.forEach { date ->
                        if (date == null) {
                            Spacer(Modifier.weight(1f))
                        } else {
                            Day(date, date == today, date == selected, payments[date]?.size ?: 0, Modifier.weight(1f)) {
                                selectedText = date.toString()
                            }
                        }
                    }
                    repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        if (selected != null) {
            Text(formatDate(selected), style = MaterialTheme.typography.titleMediumEmphasized)
            val items = payments[selected].orEmpty()
            if (items.isEmpty()) Text(stringResource(R.string.nothing_on_this_day))
            Group {
                items.forEachIndexed { index, item ->
                    SegmentedListItem(
                        onClick = { onOpen(item.subscription.id) },
                        shapes = segment(index, items.size),
                        colors = segmentColors(),
                        leadingContent = { SubscriptionIcon(item.subscription) },
                        supportingContent = {
                            Text(stringResource(if (item.subscription.autoRenew) R.string.auto_renew else R.string.manual_renewal))
                        },
                        trailingContent = { Text(formatMoney(item.subscription.price, item.currency)) },
                    ) { Text(item.subscription.name) }
                }
            }
        }

        SectionTitle(if (byPeriod) R.string.this_period else R.string.this_month)
        val notConverted = payments.values.flatten().filter { it.currency.rate == null }.distinctBy { it.subscription.id }.size
        if (notConverted > 0) {
            Text(pluralStringResource(R.plurals.not_converted, notConverted, notConverted), color = MaterialTheme.colorScheme.error)
        }
        Figures(
            { Figure(R.string.payments, amounts.size.toString(), it) },
            { Figure(R.string.total_cost, formatMoney(total, main), it) },
            { Figure(R.string.amount_due, formatMoney(stillDue, main), it) },
        )
        CalendarExport(viewModel, settings.isConnected)
        val budget = if (byPeriod) settings.budget.period else settings.monthlyBudget
        if (budget != null && total > budget) {
            Card(Modifier.fillMaxWidth(), colors = filledCard()) {
                Text(
                    stringResource(R.string.over_budget_warning, formatMoney(total - budget, main)),
                    Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

/** The web app's iCalendar export: the server's feed when there is one, and the file. */
@Composable
private fun CalendarExport(viewModel: AppViewModel, connected: Boolean) {
    var open by rememberSaveable { mutableStateOf(false) }
    val file = saveList(viewModel, ListFormat.CALENDAR)
    FilledTonalButton(onClick = { open = true }, shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.export_calendar))
    }
    if (!open) return

    var feed by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<ServerException?>(null) }
    if (connected) {
        LaunchedEffect(Unit) {
            try {
                feed = viewModel.onServer { it.calendarFeedUrl() }
            } catch (error: ServerException) {
                problem = error
            }
        }
    }
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.export_calendar)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(if (connected) R.string.calendar_feed_hint else R.string.calendar_file_hint))
                feed?.let {
                    SelectionContainer { Text(it, style = MaterialTheme.typography.bodySmall) }
                    CopyButton(it)
                }
                problem?.let { Text(serverProblem(it), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            ConfirmButton(R.string.save_file) {
                file()
                open = false
            }
        },
        dismissButton = { CancelButton { open = false } },
    )
}

@Composable
private fun Day(date: LocalDate, isToday: Boolean, isSelected: Boolean, count: Int, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val description = formatDate(date) + ", " + pluralStringResource(R.plurals.payment_count, count, count)
    Box(
        modifier
            .aspectRatio(1f)
            .padding(2.dp)
            .clip(CircleShape)
            .background(if (isSelected) colors.primary else Color.Transparent)
            .then(if (isToday) Modifier.border(2.dp, colors.primary, CircleShape) else Modifier)
            .selectable(isSelected, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        val content = if (isSelected) colors.onPrimary else colors.onSurface
        val dot = if (isSelected) colors.onPrimary else colors.primary
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(date.dayOfMonth.toString(), color = content, style = MaterialTheme.typography.bodyMedium)
            // One dot a payment, up to three.
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(minOf(count, 3)) { Box(Modifier.size(5.dp).background(dot, CircleShape)) }
            }
        }
    }
}
