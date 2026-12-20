package com.wallosapp.core

import java.time.LocalDate
import java.time.YearMonth

/** One subscription as the figures see it. Money is in the main currency, null without an exchange rate. */
data class StatItem(
    val name: String,
    val price: Double?,
    val cycle: Cycle,
    val frequency: Int,
    val nextPayment: LocalDate,
    val autoRenew: Boolean,
    val inactive: Boolean,
    val categories: List<String>,
    val paymentMethod: String?,
    val currencyCode: String,
    val id: Long = 0,
    /** What took its place, for an inactive one. */
    val replacementId: Long? = null,
    val startDate: LocalDate? = null,
    val anchor: LocalDate? = null,
    val cancellationDate: LocalDate? = null,
    val payers: List<String> = emptyList(),
    /** How much of it counts in the totals while the figures are filtered by who pays or by category. */
    val share: Double = 1.0,
) {
    val monthly: Double? get() = price?.let { pricePerMonth(it, cycle, frequency) }
}

data class Share(val name: String?, val monthly: Double)

data class Statistics(
    val activeCount: Int,
    val monthly: Double,
    val averageMonthly: Double,
    val mostExpensive: Share?,
    val cheapest: Share?,
    val dueThisMonth: Double,
    val manualRenewals: Int,
    val inactiveCount: Int,
    val monthlySavings: Double,
    /** Null names stand for "none". */
    val byMember: List<Share>,
    val byCategory: List<Share>,
    val byPaymentMethod: List<Share>,
    val byCycle: List<Pair<Cycle, Double>>,
    val byCurrency: List<Share>,
    /** Subscriptions left out for lack of an exchange rate. */
    val notConverted: Int,
) {
    val yearly get() = monthly * 12
    val daily get() = monthly * 12 / 365.25
}

/** The server's statistics page, from includes/stats_calculations.php and stats_extra_calculations.php. */
fun statistics(items: List<StatItem>, today: LocalDate, all: List<StatItem> = items): Statistics {
    val converted = items.filter { it.price != null }
    val (inactive, active) = converted.partition { it.inactive }
    val recurring = active.filter { it.cycle.recurring }
    fun StatItem.counted() = monthly!! * share
    val monthly = active.sumOf { it.counted() }
    val endOfMonth = YearMonth.from(today).atEndOfMonth()

    val due = recurring.filter { it.nextPayment in today..endOfMonth }.sumOf { item ->
        // Whole payments only: later ones before the month ends count too.
        val payments = BillingSchedule.occurrences(
            item.nextPayment, item.cycle, item.frequency, null, true, item.nextPayment, endOfMonth,
        ).size
        val repeats = item.cycle == Cycle.DAYS || item.cycle == Cycle.WEEKS
        item.price!! * item.share * if (repeats) payments else 1
    }

    fun shares(pairs: List<Pair<String?, Double>>) = pairs
        .groupBy({ it.first }, { it.second })
        .map { Share(it.key, it.value.sum()) }
        .filter { it.monthly > 0 }
        .sortedByDescending { it.monthly }

    // Counts include what has no exchange rate; only the money leaves it out.
    val allRecurring = items.filter { !it.inactive && it.cycle.recurring }

    return Statistics(
        activeCount = allRecurring.size,
        monthly = monthly,
        averageMonthly = if (recurring.isEmpty()) 0.0 else monthly / recurring.size,
        mostExpensive = active.filter { it.counted() > 0 }.maxByOrNull { it.counted() }?.let { Share(it.name, it.counted()) },
        cheapest = recurring.minByOrNull { it.monthly!! }?.let { Share(it.name, it.monthly!!) },
        dueThisMonth = due,
        manualRenewals = allRecurring.count { !it.autoRenew },
        inactiveCount = items.count { it.inactive },
        // Less what the replacements cost, each counted once.
        monthlySavings = inactive.sumOf { it.counted() } -
            inactive.mapNotNull { it.replacementId }.distinct().sumOf { id -> all.firstOrNull { it.id == id }?.monthly ?: 0.0 },
        // Split evenly between payers and between categories, so they add up to the total.
        byMember = shares(active.flatMap { item -> item.payers.map { it to item.monthly!! / item.payers.size } }),
        byCategory = shares(active.flatMap { item ->
            val names: List<String?> = item.categories.ifEmpty { listOf(null) }
            names.map { it to item.monthly!! / names.size }
        }),
        byPaymentMethod = shares(active.map { it.paymentMethod to it.monthly!! }),
        byCycle = active.groupBy { it.cycle }
            .map { entry -> entry.key to entry.value.sumOf { it.monthly!! } }
            .filter { it.second > 0 }
            .sortedByDescending { it.second },
        byCurrency = shares(active.map { it.currencyCode to it.monthly!! }),
        notConverted = items.count { it.price == null && !it.inactive },
    )
}
