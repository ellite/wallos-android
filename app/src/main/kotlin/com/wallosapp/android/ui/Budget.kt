@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.wallosapp.android.R
import com.wallosapp.android.data.AppSettings
import com.wallosapp.android.data.Currency
import com.wallosapp.android.data.SubscriptionDetails
import com.wallosapp.core.BillingSchedule
import com.wallosapp.core.Budget
import com.wallosapp.core.Period
import com.wallosapp.core.PeriodType
import com.wallosapp.core.toMainCurrency
import java.time.LocalDate

fun periodName(period: Period): String = formatDate(period.start) + " – " + formatDate(period.end)

/** What still has to be paid from [from] to [to], in the main currency. */
fun amountDue(subscriptions: List<SubscriptionDetails>, from: LocalDate, to: LocalDate): Double =
    subscriptions.filterNot { it.subscription.inactive }.sumOf { item ->
        with(item.subscription) {
            val times = BillingSchedule.stillDue(nextPayment, cycle, frequency, anchorDate, autoRenew, paidAt, from, to, startDate).size
            times * (toMainCurrency(price, item.currency.rate) ?: 0.0)
        }
    }

/** The current pay period, shown as the web app does: when it says more than the calendar month. */
@Composable
fun PeriodSection(budget: Budget, subscriptions: List<SubscriptionDetails>, today: LocalDate, currency: Currency?) {
    val period = budget.periodAt(today)
    val amount = budget.period?.takeIf { !period.isCalendarMonth }
    if (amount == null && !budget.scopes(today)) return
    val needed = amountDue(subscriptions, today, period.end)
    SectionTitle(if (amount != null) R.string.period_budget else R.string.payment_period)
    Text(periodName(period))
    Figures({ Figure(R.string.needed_this_period, formatMoney(needed, currency), it) })
    amount?.let { BudgetCard(it, needed, currency) }
}

/** [PeriodSection] as the dashboard shows it. */
@Composable
fun PeriodTiles(budget: Budget, subscriptions: List<SubscriptionDetails>, today: LocalDate, currency: Currency?) {
    val period = budget.periodAt(today)
    val amount = budget.period?.takeIf { !period.isCalendarMonth }
    if (amount == null && !budget.scopes(today)) return
    SectionTitle(if (amount != null) R.string.period_budget else R.string.payment_period)
    Text(periodName(period), color = MaterialTheme.colorScheme.onSurfaceVariant)
    TileRow { BudgetTiles(R.string.needed_this_period, amountDue(subscriptions, today, period.end), amount, currency) }
}

@Composable
fun BudgetScreen(viewModel: AppViewModel, settings: AppSettings, onBack: () -> Unit) {
    val current = settings.budget
    val today = LocalDate.now()
    var monthly by rememberSaveable { mutableStateOf(current.monthly?.let(::plainNumber).orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(current.period?.let(::plainNumber).orEmpty()) }
    var type by rememberSaveable { mutableStateOf(current.type) }
    var anchor by rememberSaveable { mutableStateOf((current.anchor ?: today.withDayOfMonth(1)).toString()) }
    var secondDay by rememberSaveable { mutableStateOf(current.secondDay) }
    var usePeriod by rememberSaveable { mutableStateOf(current.usePeriod) }

    fun valid(text: String) = text.isBlank() || text.trim() == "0" || parseAmount(text) != null
    val edited = Budget(parseAmount(monthly), parseAmount(amount), type, LocalDate.parse(anchor), secondDay, usePeriod)
    val numbers = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    val types = listOf(
        PeriodType.WEEKLY to stringResource(R.string.period_weekly),
        PeriodType.FORTNIGHTLY to stringResource(R.string.period_fortnightly),
        PeriodType.SEMIMONTHLY to stringResource(R.string.period_semimonthly),
        PeriodType.MONTHLY to stringResource(R.string.period_monthly),
    )

    Scaffold(
        topBar = { TopAppBar(colors = barColors(), title = { Text(stringResource(R.string.budget)) }, navigationIcon = { BackButton(onBack) }) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.budget_help))
            Field(monthly, { monthly = it }, R.string.monthly_budget, Modifier.fillMaxWidth(), keyboardOptions = numbers)
            SectionTitle(R.string.payment_period)
            Text(stringResource(R.string.period_help))
            Field(amount, { amount = it }, R.string.period_budget, Modifier.fillMaxWidth(), keyboardOptions = numbers)
            MenuField(R.string.period_length, type, types, { type = it }, Modifier.fillMaxWidth())
            DateField(R.string.period_starts, anchor, { picked -> picked?.let { anchor = it } })
            if (type == PeriodType.SEMIMONTHLY) {
                MenuField(
                    R.string.second_day,
                    secondDay,
                    (1..31).map { it to if (it == 31) stringResource(R.string.last_day) else it.toString() },
                    { secondDay = it },
                    Modifier.fillMaxWidth(),
                )
            }
            Text(stringResource(R.string.current_period, periodName(edited.periodAt(today))))
            SwitchRow(R.string.use_period, usePeriod) { usePeriod = it }
            Button(
                onClick = {
                    viewModel.setBudget(edited)
                    onBack()
                },
                enabled = valid(monthly) && valid(amount),
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(stringResource(R.string.save)) }
        }
    }
}
