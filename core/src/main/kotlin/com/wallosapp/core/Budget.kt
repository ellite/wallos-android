package com.wallosapp.core

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

enum class PeriodType(val id: String) {
    WEEKLY("weekly"), FORTNIGHTLY("fortnightly"), SEMIMONTHLY("semimonthly"), MONTHLY("monthly");

    companion object {
        fun fromId(id: String?) = entries.firstOrNull { it.id == id } ?: MONTHLY
    }
}

/** Both days included. */
data class Period(val start: LocalDate, val end: LocalDate) {
    val isCalendarMonth get() = start.dayOfMonth == 1 && end == YearMonth.from(start).atEndOfMonth()
}

/** The budget as the server stores it: two amounts, and how the pay period runs. */
data class Budget(
    val monthly: Double? = null,
    val period: Double? = null,
    val type: PeriodType = PeriodType.MONTHLY,
    /** A day a period starts on; null follows the calendar month. */
    val anchor: LocalDate? = null,
    /** The second payday of a semi-monthly period; 31 is the last day. */
    val secondDay: Int = 16,
    /** Frame statistics and the calendar by the period. */
    val usePeriod: Boolean = false,
) {
    /** The period containing [today]; a port of the server's getActiveBudgetPeriod. */
    fun periodAt(today: LocalDate): Period {
        val anchor = anchor ?: today.withDayOfMonth(1)
        fun clamped(month: YearMonth, day: Int) = month.atDay(day.coerceIn(1, month.lengthOfMonth()))
        return when (type) {
            PeriodType.WEEKLY, PeriodType.FORTNIGHTLY -> {
                val length = if (type == PeriodType.WEEKLY) 7L else 14L
                val start = anchor.plusDays(Math.floorDiv(ChronoUnit.DAYS.between(anchor, today), length) * length)
                Period(start, start.plusDays(length - 1))
            }
            PeriodType.SEMIMONTHLY -> {
                val days = listOf(anchor.dayOfMonth, secondDay).sorted()
                val starts = (-1L..1L)
                    .flatMap { offset -> days.map { clamped(YearMonth.from(today).plusMonths(offset), it) } }
                    .distinct().sorted()
                val index = starts.indexOfLast { !it.isAfter(today) }.coerceAtLeast(0)
                val start = starts[index]
                val end = starts.getOrNull(index + 1)?.minusDays(1) ?: start.plusMonths(1).minusDays(1)
                Period(start, end)
            }
            PeriodType.MONTHLY -> {
                var month = YearMonth.from(today)
                if (today.isBefore(clamped(month, anchor.dayOfMonth))) month = month.minusMonths(1)
                Period(clamped(month, anchor.dayOfMonth), clamped(month.plusMonths(1), anchor.dayOfMonth).minusDays(1))
            }
        }
    }

    /** Whether the period takes over from the calendar month. */
    fun scopes(today: LocalDate) = usePeriod && !periodAt(today).isCalendarMonth

    fun toJson(): JsonObject = buildJsonObject {
        put("monthly", monthly ?: 0.0)
        put("period", period ?: 0.0)
        put("period_type", type.id)
        anchor?.let { put("period_anchor_date", it.toString()) }
        put("period_second_day", secondDay)
        put("use_custom_period", usePeriod)
    }

    companion object {
        fun fromJson(json: JsonObject?): Budget {
            fun text(key: String) = (json?.get(key) as? JsonPrimitive)?.content
            fun amount(key: String) = text(key)?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
            return Budget(
                monthly = amount("monthly"),
                period = amount("period"),
                type = PeriodType.fromId(text("period_type")),
                anchor = text("period_anchor_date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                secondDay = text("period_second_day")?.toIntOrNull()?.takeIf { it in 1..31 } ?: 16,
                usePeriod = text("use_custom_period") == "true",
            )
        }
    }
}
