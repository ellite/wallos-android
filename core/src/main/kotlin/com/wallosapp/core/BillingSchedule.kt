package com.wallosapp.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.floor

/** Billing units, numbered as the server numbers them. */
enum class Cycle(val id: Int) {
    DAYS(1), WEEKS(2), MONTHS(3), YEARS(4), ONE_TIME(5);

    val recurring get() = this != ONE_TIME

    companion object {
        fun fromId(id: Int): Cycle? = entries.firstOrNull { it.id == id }
    }
}

const val MAX_FREQUENCY = 366
private const val MAX_STEPS = 10_000

/*
 * A port of the server's includes/payment_schedule.php; keep the two in step.
 *
 * Monthly and yearly schedules remember the day they are billed on (the anchor
 * date). A month too short for that day uses its last day, and the following
 * months go back to it: 31 Jan, 28 Feb, 31 Mar.
 */
object BillingSchedule {

    fun addMonths(date: LocalDate, months: Long, day: Int): LocalDate {
        val month = YearMonth.from(date).plusMonths(months)
        return month.atDay(minOf(day, month.lengthOfMonth()))
    }

    /** The anchor is only believed while the next payment agrees with it. */
    fun anchorDay(anchor: LocalDate?, next: LocalDate): Int {
        val day = next.dayOfMonth
        if (anchor == null) return day
        return if (minOf(anchor.dayOfMonth, next.lengthOfMonth()) == day) anchor.dayOfMonth else day
    }

    /** The anchor date to keep when a schedule moves on from this next payment. */
    fun currentAnchor(anchor: LocalDate?, next: LocalDate): LocalDate =
        if (anchor == null || anchorDay(anchor, next) == next.dayOfMonth) next else anchor

    /** The anchor for a newly entered next payment date. */
    fun anchorDate(start: LocalDate?, next: LocalDate, cycle: Cycle, frequency: Int): LocalDate {
        if ((cycle != Cycle.MONTHS && cycle != Cycle.YEARS) || start == null || !start.isBefore(next)) return next
        val months = (next.year - start.year) * 12L + next.monthValue - start.monthValue
        val step = maxOf(1, frequency) * if (cycle == Cycle.YEARS) 12L else 1L
        val onSchedule = months % step == 0L && addMonths(start, months, start.dayOfMonth) == next
        return if (onSchedule) start else next
    }

    /** The next payment date moved by whole billing cycles, negative for earlier ones. */
    fun shift(next: LocalDate, cycles: Long, cycle: Cycle, frequency: Int, anchor: LocalDate?): LocalDate {
        val step = cycles * frequency
        return when (cycle) {
            Cycle.MONTHS -> addMonths(next, step, anchorDay(anchor, next))
            Cycle.YEARS -> addMonths(next, step * 12, anchorDay(anchor, next))
            Cycle.WEEKS -> next.plusWeeks(step)
            else -> next.plusDays(step)
        }
    }

    /**
     * The billing period measured against today: the one containing it, or the
     * one that ended on the next payment date when that is already past.
     */
    fun period(next: LocalDate, cycle: Cycle, frequency: Int, anchor: LocalDate?, today: LocalDate): Pair<LocalDate, LocalDate>? {
        if (!cycle.recurring || frequency < 1) return null
        var back = 1L
        while (!today.isAfter(next) && back < MAX_STEPS && shift(next, -back, cycle, frequency, anchor).isAfter(today)) back++
        return shift(next, -back, cycle, frequency, anchor) to shift(next, 1 - back, cycle, frequency, anchor)
    }

    fun isPaidThisCycle(paidAt: LocalDate?, next: LocalDate, cycle: Cycle, frequency: Int, anchor: LocalDate?, today: LocalDate): Boolean {
        if (paidAt == null) return false
        val period = period(next, cycle, frequency, anchor, today) ?: return false
        // Overdue: the window runs forward from the missed payment.
        if (today.isAfter(next)) {
            return !paidAt.isBefore(next) && !paidAt.isAfter(shift(next, 1, cycle, frequency, anchor))
        }
        return !paidAt.isBefore(period.first) && !paidAt.isAfter(next)
    }

    /** Percentage of the current billing period that has passed, above 100 when overdue. */
    fun progressPercent(next: LocalDate, cycle: Cycle, frequency: Int, anchor: LocalDate?, today: LocalDate): Int {
        val (start, end) = period(next, cycle, frequency, anchor, today) ?: return 0
        val passed = abs(ChronoUnit.DAYS.between(start, today))
        val length = maxOf(1L, abs(ChronoUnit.DAYS.between(start, end)))
        // Floating point in this order, as on the server, so the two round alike.
        return floor(passed.toDouble() / length * 100).toInt()
    }

    /**
     * The payment dates between [from] and [to], both included, as the server's
     * getSubscriptionOccurrencesInRange. Only automatic renewals repeat.
     */
    fun occurrences(
        next: LocalDate, cycle: Cycle, frequency: Int, anchor: LocalDate?, autoRenew: Boolean,
        from: LocalDate, to: LocalDate,
    ): List<LocalDate> {
        if (!cycle.recurring || !autoRenew) return if (next in from..to) listOf(next) else emptyList()
        val every = maxOf(1, frequency).toLong()
        val day = anchorDay(anchor, next)
        // Counted from the next payment date, so short months do not carry over.
        fun date(step: Long): LocalDate = when (cycle) {
            Cycle.MONTHS -> addMonths(next, step * every, day)
            Cycle.YEARS -> addMonths(next, step * every * 12, day)
            Cycle.WEEKS -> next.plusWeeks(step * every)
            else -> next.plusDays(step * every)
        }
        var step = 0L
        var guard = 0
        while (date(step).isAfter(from)) { step--; if (++guard > MAX_STEPS) return emptyList() }
        while (date(step).isBefore(from)) { step++; if (++guard > MAX_STEPS) return emptyList() }
        val dates = mutableListOf<LocalDate>()
        while (!date(step).isAfter(to) && dates.size <= MAX_STEPS) dates += date(step++)
        return dates
    }

    /**
     * The payments from [today] to [to] that are still to be made, the one rule
     * behind every "amount due": nothing before the recorded next payment, and
     * not that one once it has been marked as paid, and nothing before [start].
     */
    fun stillDue(
        next: LocalDate, cycle: Cycle, frequency: Int, anchor: LocalDate?, autoRenew: Boolean,
        paidAt: LocalDate?, today: LocalDate, to: LocalDate, start: LocalDate? = null,
    ): List<LocalDate> {
        val paid = isPaidThisCycle(paidAt, next, cycle, frequency, anchor, today)
        return occurrences(next, cycle, frequency, anchor, autoRenew, today, to)
            .filter { !it.isBefore(next) && !(paid && it == next) && (start == null || !it.isBefore(start)) }
    }

    /**
     * The first payment date on or after [today]; with [renew], at least one
     * cycle later than now. Null for schedules that cannot advance.
     */
    fun advance(next: LocalDate, frequency: Int, cycle: Cycle, today: LocalDate, renew: Boolean = false, anchor: LocalDate? = null): LocalDate? {
        if (!cycle.recurring || frequency !in 1..MAX_FREQUENCY) return null
        val day = anchorDay(anchor, next)
        var result = next
        var steps = 0L
        while (result.isBefore(today) || (renew && result == next)) {
            if (++steps > MAX_STEPS) return null
            result = when (cycle) {
                // Counted from the original date, so a short month does not carry over.
                Cycle.MONTHS -> addMonths(next, steps * frequency, day)
                Cycle.YEARS -> addMonths(next, steps * frequency * 12, day)
                Cycle.WEEKS -> result.plusWeeks(frequency.toLong())
                else -> result.plusDays(frequency.toLong())
            }
        }
        return result
    }
}
