package com.wallosapp.core

import java.time.LocalDate
import java.time.YearMonth
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrendsTest {

    @Test
    fun matchesTheServer() {
        val data = Json.parseToJsonElement(javaClass.getResource("/server_stats.json")!!.readText()).jsonObject
        fun JsonElement?.text() = this?.takeIf { it != JsonNull }?.jsonPrimitive?.content
        val items = data.getValue("subscriptions").jsonArray.map { element ->
            val it = element.jsonObject
            StatItem(
                name = it["name"].text()!!, price = it.getValue("price").jsonPrimitive.double,
                cycle = Cycle.fromId(it.getValue("cycle").jsonPrimitive.int)!!, frequency = it.getValue("frequency").jsonPrimitive.int,
                nextPayment = LocalDate.parse(it["next_payment"].text()), autoRenew = it["auto_renew"].text() == "1",
                inactive = it["inactive"].text() == "1", categories = emptyList(), paymentMethod = null, currencyCode = "EUR",
                startDate = it["start_date"].text()?.let(LocalDate::parse), anchor = it["anchor_date"].text()?.let(LocalDate::parse),
            )
        }
        val result = trends(items, LocalDate.parse(data["today"].text()), emptyList(), data.getValue("budget").jsonPrimitive.double)
        fun numbers(key: String) = data.getValue(key).jsonArray.map { it.jsonPrimitive.double }
        fun same(key: String, actual: List<Double>) {
            val expected = numbers(key)
            assertEquals(key, expected.size, actual.size)
            expected.zip(actual).forEach { (a, b) -> assertEquals(key, a, b, 0.006) }
        }
        same("projection", result.projection.map { it.total })
        same("top_lifetime", result.topLifetime.map { it.monthly })
        same("new_per_year", result.newPerYear.map { it.second.toDouble() })
        same("histogram", result.priceDistribution.map { it.count.toDouble() })
        assertEquals(data.getValue("months_over_budget").jsonPrimitive.int, result.monthsOverBudget)
        assertEquals(data.getValue("lifetime").jsonPrimitive.double, result.lifetimeSpend, 0.001)
        assertEquals(data.getValue("oldest").jsonPrimitive.double, result.oldest!!.years, 0.001)
        assertEquals(data.getValue("average_age").jsonPrimitive.double, result.averageAgeYears!!, 0.001)
    }

    private fun item(price: Double, cancellation: LocalDate? = null) = StatItem(
        name = "A", price = price, cycle = Cycle.MONTHS, frequency = 1, nextPayment = LocalDate.of(2026, 12, 20),
        autoRenew = true, inactive = false, categories = emptyList(), paymentMethod = null, currencyCode = "EUR",
        cancellationDate = cancellation,
    )

    @Test
    fun changeAndCancellations() {
        val today = LocalDate.of(2026, 12, 7)
        val history = listOf(CostPoint(today, 30.0), CostPoint(today.minusWeeks(1), 20.0))
        val result = trends(listOf(item(10.0, today), item(5.0, today.minusDays(1)), item(2.0)), today, history, null)
        assertEquals(10.0, result.change!!.amount, 0.0)
        assertEquals(50.0, result.change!!.percentage!!, 0.0)
        assertEquals(1, result.cancellations)
        assertEquals(10.0, result.cancellationMonthly, 0.0)
        assertEquals(YearMonth.of(2027, 1), result.projection.first().month)
        assertNull(result.monthsOverBudget)
    }
}
