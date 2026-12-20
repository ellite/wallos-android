@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wallosapp.android.R
import com.wallosapp.android.data.AppSettings
import com.wallosapp.android.data.Currency
import com.wallosapp.android.data.SubscriptionDetails
import com.wallosapp.core.CostPoint
import com.wallosapp.core.Filters
import com.wallosapp.core.Share
import com.wallosapp.core.StatItem
import com.wallosapp.core.Trends
import com.wallosapp.core.statistics
import com.wallosapp.core.toMainCurrency
import com.wallosapp.core.trends
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The subscriptions the filters keep, each with the share of it that counts:
 * half, say, when only one of its two payers is chosen.
 */
private fun filtered(items: List<SubscriptionDetails>, filters: Filters, noCategory: Long): List<StatItem> =
    items.mapNotNull { item ->
        val payers = item.payers.map { it.id }
        val categories = item.categories.map { it.id }.ifEmpty { listOf(noCategory) }
        val kept = (filters.members.isEmpty() || payers.any(filters.members::contains)) &&
            (filters.categories.isEmpty() || categories.any(filters.categories::contains)) &&
            (filters.paymentMethods.isEmpty() || item.subscription.paymentMethodId in filters.paymentMethods)
        if (!kept) return@mapNotNull null
        var share = 1.0
        if (filters.members.isNotEmpty()) share *= payers.count(filters.members::contains).toDouble() / payers.size
        if (filters.categories.isNotEmpty()) share *= categories.count(filters.categories::contains).toDouble() / categories.size
        item.statItem().copy(share = share)
    }

@Composable
fun StatisticsScreen(viewModel: AppViewModel, settings: AppSettings, bottomBar: @Composable () -> Unit) {
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val currencies by viewModel.currencies.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val history by viewModel.costHistory.collectAsStateWithLifecycle()
    val today by viewModel.today.collectAsStateWithLifecycle()
    var filtering by rememberSaveable { mutableStateOf(false) }
    var filters by rememberSaveable(stateSaver = FiltersSaver) { mutableStateOf(Filters()) }
    val main = currencies.firstOrNull { it.code == settings.mainCurrencyCode }

    val all = subscriptions.orEmpty().map { it.statItem() }
    val items = filtered(subscriptions.orEmpty(), filters, categories.firstOrNull()?.id ?: 0)
    val stats = statistics(items, today, all)
    // Recorded in whatever was the main currency then.
    val points = history.mapNotNull { record ->
        val rate = if (record.currencyCode == settings.mainCurrencyCode) {
            1.0
        } else {
            currencies.firstOrNull { it.code == record.currencyCode }?.rate
        }
        toMainCurrency(record.cost / 12, rate)?.let { CostPoint(record.date, it) }
    }
    val more = trends(items, today, points, settings.monthlyBudget)

    if (filtering) {
        FilterSheet(viewModel, subscriptions.orEmpty(), today, filters, { filters = it }, { filtering = false }, forStatistics = true)
    }

    TabPage(
        bottomBar,
        actions = {
            IconButton(onClick = { filtering = true }) {
                BadgedBox(badge = { if (!filters.isEmpty) Badge() }) {
                    Icon(painterResource(R.drawable.ic_filter), contentDescription = stringResource(R.string.filter))
                }
            }
        },
    ) {
        if (stats.notConverted > 0) {
            Text(
                pluralStringResource(R.plurals.not_converted, stats.notConverted, stats.notConverted),
                color = MaterialTheme.colorScheme.error,
            )
        }

        SectionTitle(R.string.overview)
        // The first of an odd number leads, across the whole panel.
        Figures(
            { Figure(R.string.monthly_cost, formatMoney(stats.monthly, main), it) },
            { Figure(R.string.yearly_cost, formatMoney(stats.yearly, main), it) },
            { Figure(R.string.active_subscriptions, stats.activeCount.toString(), it) },
            { Figure(R.string.cost_per_day, formatMoney(stats.daily, main), it) },
            { Figure(R.string.average_monthly, formatMoney(stats.averageMonthly, main), it) },
            { Figure(R.string.due_this_month, formatMoney(stats.dueThisMonth, main), it) },
            { Figure(R.string.manual_renewals, stats.manualRenewals.toString(), it) },
            {
                Figure(R.string.most_expensive, formatMoney(stats.mostExpensive?.monthly ?: 0.0, main), it, stats.mostExpensive?.name)
            },
            { Figure(R.string.cheapest, formatMoney(stats.cheapest?.monthly ?: 0.0, main), it, stats.cheapest?.name) },
        )

        TrendsSection(more, settings.monthlyBudget, main)

        settings.monthlyBudget?.let {
            SectionTitle(R.string.monthly_budget)
            BudgetCard(it, stats.monthly, main)
        }
        PeriodSection(settings.budget, subscriptions.orEmpty(), today, main)

        // A split with one part says nothing.
        if (stats.byMember.size > 1) Split(R.string.household_split, stats.byMember, R.string.none, main)
        Split(R.string.category_split, stats.byCategory, R.string.no_category, main)
        Split(R.string.payment_method_split, stats.byPaymentMethod, R.string.none, main)
        val cycles = stats.byCycle.map { (cycle, monthly) -> Share(scheduleName(cycle, 1), monthly) }
        Split(R.string.billing_cycle_split, cycles, R.string.none, main)
        if (stats.byCurrency.size > 1) Split(R.string.currency_split, stats.byCurrency, R.string.none, main)
        if (more.priceDistribution.sumOf { it.count } >= 3) {
            BarChart(
                stringResource(R.string.price_distribution),
                more.priceDistribution.map {
                    val label = if (it.from == it.to) formatMoney(it.from, main) else "${formatMoney(it.from, main)} – ${formatMoney(it.to, main)}"
                    ChartPoint(label, it.count.toDouble(), it.count.toString())
                },
            )
        }

        HistorySection(more, main)

        if (more.cancellations > 0) {
            SectionTitle(R.string.upcoming_cancellations)
            Figures(
                { Figure(R.string.to_cancel, more.cancellations.toString(), it) },
                { Figure(R.string.potential_monthly, formatMoney(more.cancellationMonthly, main), it) },
                { Figure(R.string.potential_yearly, formatMoney(more.cancellationMonthly * 12, main), it) },
            )
        }

        if (stats.inactiveCount > 0) {
            SectionTitle(R.string.your_savings)
            // Replacements can cost more than what they replaced; that is no saving.
            if (stats.monthlySavings > 0) {
                Figures(
                    { Figure(R.string.inactive_subscriptions, stats.inactiveCount.toString(), it) },
                    { Figure(R.string.monthly_savings, formatMoney(stats.monthlySavings, main), it) },
                    { Figure(R.string.yearly_savings, formatMoney(stats.monthlySavings * 12, main), it) },
                )
            } else {
                Figures({ Figure(R.string.inactive_subscriptions, stats.inactiveCount.toString(), it) })
            }
        }
    }
}

@Composable
private fun TrendsSection(trends: Trends, budget: Double?, currency: Currency?) {
    val heaviest = trends.heaviestMonth
    if (heaviest == null && trends.history.isEmpty()) return
    val locale = LocalLocale.current.platformLocale
    val month = DateTimeFormatter.ofPattern("MMM yy", locale)
    SectionTitle(R.string.trends_forecast)
    val figures = buildList<@Composable (Modifier) -> Unit> {
        trends.change?.let { change ->
            val sign = if (change.amount >= 0) "+" else "−"
            add { modifier ->
                Figure(
                    R.string.vs_last_record, sign + formatMoney(kotlin.math.abs(change.amount), currency), modifier,
                    change.percentage?.let { sign + String.format(locale, "%.1f%%", kotlin.math.abs(it)) },
                )
            }
        }
        heaviest?.let { add { modifier -> Figure(R.string.heaviest_month, formatMoney(it.total, currency), modifier, month.format(it.month)) } }
        trends.monthsOverBudget?.let { add { modifier -> Figure(R.string.months_over_budget, it.toString(), modifier) } }
    }
    Figures(*figures.toTypedArray())
    if (trends.history.size > 1) {
        LineChart(
            stringResource(R.string.cost_trend),
            trends.history.map { ChartPoint(formatDate(it.date), it.monthly, formatMoney(it.monthly, currency)) },
        )
    } else {
        Text(stringResource(R.string.cost_trend_hint), style = MaterialTheme.typography.bodySmall)
    }
    if (heaviest != null) {
        BarChart(
            stringResource(R.string.projected_cost),
            trends.projection.map { ChartPoint(month.format(it.month), it.total, formatMoney(it.total, currency)) },
            reference = budget,
            note = budget?.let { stringResource(R.string.budget_line, formatMoney(it, currency)) },
        )
    }
}

@Composable
private fun HistorySection(trends: Trends, currency: Currency?) {
    if (trends.oldest == null && trends.newPerYear.size < 2) return
    fun years(value: Double) = String.format(Locale.getDefault(), "%.1f", value)
    SectionTitle(R.string.history_lifetime)
    trends.oldest?.let { oldest ->
        Figures(
            { Figure(R.string.all_time_spend, formatMoney(trends.lifetimeSpend, currency), it) },
            { Figure(R.string.oldest_years, years(oldest.years), it, oldest.name) },
            { Figure(R.string.average_years, years(trends.averageAgeYears ?: 0.0), it) },
        )
    }
    if (trends.newPerYear.size > 1) {
        BarChart(
            stringResource(R.string.new_per_year),
            trends.newPerYear.map { (year, count) -> ChartPoint(year.toString(), count.toDouble(), count.toString()) },
        )
    }
    if (trends.topLifetime.size > 1) {
        Split(R.string.lifetime_spend, trends.topLifetime, R.string.none, currency)
        Text(stringResource(R.string.lifetime_hint), style = MaterialTheme.typography.bodySmall)
    }
}

/** An amount per group, each with its share of the total as a bar. */
@Composable
private fun Split(title: Int, shares: List<Share>, unnamed: Int, currency: Currency?) {
    if (shares.isEmpty()) return
    val total = shares.sumOf { it.monthly }.takeIf { it > 0 } ?: 1.0
    SectionTitle(title)
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            shares.forEach { share ->
                Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(share.name ?: stringResource(unnamed), Modifier.weight(1f))
                        Text(formatMoney(share.monthly, currency), style = MaterialTheme.typography.titleSmallEmphasized)
                    }
                    LinearProgressIndicator(
                        progress = { (share.monthly / total).toFloat() },
                        modifier = Modifier.fillMaxWidth(),
                        drawStopIndicator = {},
                    )
                }
            }
        }
    }
}
