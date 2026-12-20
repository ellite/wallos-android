package com.wallosapp.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln

/*
 * The rest of the server's statistics page, from includes/stats_extra_calculations.php,
 * includes/price_histogram.php and includes/upcoming_cancellations.php.
 */

/** The monthly cost as it was recorded on one day. */
data class CostPoint(val date: LocalDate, val monthly: Double)

data class MonthTotal(val month: YearMonth, val total: Double)

data class Bin(val from: Double, val to: Double, val count: Int)

/** Change between the last two recorded costs; the percentage is null from nothing. */
data class Change(val amount: Double, val percentage: Double?)

data class Oldest(val name: String, val years: Double)

data class Trends(
    val history: List<CostPoint>,
    val change: Change?,
    /** What falls due in each of the twelve months from the next one. */
    val projection: List<MonthTotal>,
    /** Null without anything due, or without a monthly budget. */
    val monthsOverBudget: Int?,
    val priceDistribution: List<Bin>,
    val lifetimeSpend: Double,
    /** The ten that have cost the most, assuming today's prices. */
    val topLifetime: List<Share>,
    val oldest: Oldest?,
    val averageAgeYears: Double?,
    val newPerYear: List<Pair<Int, Int>>,
    val cancellations: Int,
    val cancellationMonthly: Double,
) {
    val heaviestMonth: MonthTotal? get() = projection.maxByOrNull { it.total }?.takeIf { it.total > 0 }
}

fun trends(items: List<StatItem>, today: LocalDate, history: List<CostPoint>, monthlyBudget: Double?): Trends {
    val converted = items.filter { it.price != null }
    val recurring = converted.filter { !it.inactive && it.cycle.recurring }

    val start = YearMonth.from(today).plusMonths(1)
    val end = start.plusMonths(12).atDay(1)
    val totals = LinkedHashMap<YearMonth, Double>()
    for (i in 0L until 12L) totals[start.plusMonths(i)] = 0.0
    for (item in recurring) {
        val every = maxOf(1, item.frequency).toLong()
        val day = BillingSchedule.anchorDay(item.anchor, item.nextPayment)
        var date = item.nextPayment
        var step = 0
        while (date < end && step < 1000) {
            totals.computeIfPresent(YearMonth.from(date)) { _, total -> total + item.price!! }
            step++
            date = when (item.cycle) {
                Cycle.MONTHS -> BillingSchedule.addMonths(item.nextPayment, step * every, day)
                Cycle.YEARS -> BillingSchedule.addMonths(item.nextPayment, step * every * 12, day)
                Cycle.WEEKS -> date.plusWeeks(every)
                else -> date.plusDays(every)
            }
        }
    }
    val projection = totals.map { MonthTotal(it.key, it.value) }

    val points = history.sortedBy { it.date }
    val change = if (points.size < 2) null else {
        val last = points[points.size - 1].monthly
        val before = points[points.size - 2].monthly
        Change(last - before, if (before > 0) (last - before) / before * 100 else null)
    }

    // Recurring ones with a start date that has come.
    val aged = recurring.filter { it.startDate != null && !it.startDate.isAfter(today) }.map {
        val days = ChronoUnit.DAYS.between(it.startDate, today)
        Triple(it.name, days / 365.25, it.monthly!! * (days / 30.44))
    }

    val cancelling = recurring.filter { it.cancellationDate != null && !it.cancellationDate.isBefore(today) }

    return Trends(
        history = points,
        change = change,
        projection = projection,
        monthsOverBudget = if (monthlyBudget != null && monthlyBudget > 0 && projection.any { it.total > 0 }) {
            projection.count { it.total > monthlyBudget }
        } else {
            null
        },
        priceDistribution = priceHistogram(recurring.map { it.monthly!! }),
        lifetimeSpend = aged.sumOf { it.third },
        topLifetime = aged.sortedByDescending { it.third }.take(10).map { Share(it.first, it.third) },
        oldest = aged.maxByOrNull { it.second }?.let { Oldest(it.first, it.second) },
        averageAgeYears = if (aged.isEmpty()) null else aged.sumOf { it.second } / aged.size,
        newPerYear = items.mapNotNull { it.startDate?.year }.groupingBy { it }.eachCount().toSortedMap().toList(),
        cancellations = cancelling.size,
        cancellationMonthly = cancelling.sumOf { it.monthly!! },
    )
}

/** Equal-width bins, as many as the number of prices suggests. */
fun priceHistogram(prices: List<Double>): List<Bin> {
    val valid = prices.filter { it.isFinite() && it >= 0 }
    if (valid.isEmpty()) return emptyList()
    val minimum = valid.min()
    val maximum = valid.max()
    if (minimum == maximum) return listOf(Bin(minimum, maximum, valid.size))
    val count = minOf(20, ceil(ln(valid.size.toDouble()) / ln(2.0) + 1).toInt())
    val width = (maximum - minimum) / count
    val counts = IntArray(count)
    for (price in valid) counts[floor((price - minimum) / width).toInt().coerceIn(0, count - 1)]++
    return List(count) { i ->
        Bin(minimum + i * width, if (i == count - 1) maximum else minimum + (i + 1) * width, counts[i])
    }
}
