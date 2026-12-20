package com.wallosapp.android.ui

import android.text.format.DateFormat
import java.util.Locale
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.wallosapp.android.R
import com.wallosapp.android.data.Currency
import com.wallosapp.core.Cycle
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit

fun formatMoney(amount: Double, currency: Currency?): String {
    val iso = currency?.let { runCatching { java.util.Currency.getInstance(it.code) }.getOrNull() }
    return if (iso != null) {
        NumberFormat.getCurrencyInstance().apply {
            this.currency = iso
            minimumFractionDigits = iso.defaultFractionDigits
            maximumFractionDigits = iso.defaultFractionDigits
        }.format(amount)
    } else {
        "${currency?.symbol.orEmpty()} ${NumberFormat.getNumberInstance().format(amount)}".trim()
    }
}

fun formatDateTime(millis: Long): String = java.time.format.DateTimeFormatter
    .ofLocalizedDateTime(java.time.format.FormatStyle.MEDIUM, java.time.format.FormatStyle.SHORT)
    .format(java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()))

fun formatDate(date: LocalDate): String = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(date)

/** "Dec 5", with the year when it is not this one. */
fun shortDate(date: LocalDate, today: LocalDate): String {
    val locale = Locale.getDefault()
    val skeleton = if (date.year == today.year) "MMMd" else "yMMMd"
    return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(date)
}

@Composable
fun cycleName(cycle: Cycle): String = stringResource(
    when (cycle) {
        Cycle.DAYS -> R.string.cycle_days
        Cycle.WEEKS -> R.string.cycle_weeks
        Cycle.MONTHS -> R.string.cycle_months
        Cycle.YEARS -> R.string.cycle_years
        Cycle.ONE_TIME -> R.string.cycle_one_time
    },
)

@Composable
fun scheduleName(cycle: Cycle, frequency: Int): String {
    // "Daily" and the like are words of their own: in some languages the plural
    // form for one is also the one for 21.
    val (once, plural) = when (cycle) {
        Cycle.DAYS -> R.string.schedule_daily to R.plurals.every_days
        Cycle.WEEKS -> R.string.period_weekly to R.plurals.every_weeks
        Cycle.MONTHS -> R.string.period_monthly to R.plurals.every_months
        Cycle.YEARS -> R.string.schedule_yearly to R.plurals.every_years
        Cycle.ONE_TIME -> return stringResource(R.string.cycle_one_time)
    }
    return if (frequency == 1) stringResource(once) else pluralStringResource(plural, frequency, frequency)
}

@Composable
fun dueText(next: LocalDate, today: LocalDate): String {
    val days = ChronoUnit.DAYS.between(today, next).toInt()
    return when {
        days == 0 -> stringResource(R.string.due_today)
        days == 1 -> stringResource(R.string.due_tomorrow)
        days > 1 -> pluralStringResource(R.plurals.due_in, days, days)
        else -> pluralStringResource(R.plurals.overdue_by, -days, -days)
    }
}
