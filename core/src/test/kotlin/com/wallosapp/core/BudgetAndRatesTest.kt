package com.wallosapp.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class BudgetAndRatesTest {

    @Test
    fun periodsMatchTheServer() {
        javaClass.getResource("/server_periods.tsv")!!.readText().trim().lines().forEach { line ->
            val (type, anchor, second, today, start, end) = line.split("\t").let { Row(it) }
            val budget = Budget(type = PeriodType.fromId(type), anchor = LocalDate.parse(anchor), secondDay = second.toInt())
            assertEquals(line, Period(LocalDate.parse(start), LocalDate.parse(end)), budget.periodAt(LocalDate.parse(today)))
        }
    }

    private class Row(val cells: List<String>) {
        operator fun component1() = cells[0]
        operator fun component2() = cells[1]
        operator fun component3() = cells[2]
        operator fun component4() = cells[3]
        operator fun component5() = cells[4]
        operator fun component6() = cells[5]
    }

    @Test
    fun aBudgetSurvivesItsJson() {
        val budget = Budget(100.0, 40.5, PeriodType.FORTNIGHTLY, LocalDate.of(2027, 2, 1), 31, true)
        assertEquals(budget, Budget.fromJson(budget.toJson()))
        assertEquals(Budget(), Budget.fromJson(null))
        assertEquals(false, Budget().scopes(LocalDate.of(2027, 2, 10)))
    }

    @Test
    fun readsEachProvider() {
        fun answering(status: Int, body: String) = { _: String, _: Map<String, String> -> HttpAnswer(status, body) }
        val codes = listOf("EUR", "USD", "GBP", "x!")

        assertEquals(
            mapOf("EUR" to 1.0, "USD" to 1.1),
            fetchRates(RateProvider.FRANKFURTER, "eur", codes, get = answering(200, """[{"quote":"USD","rate":1.1}]""")),
        )
        assertEquals(
            mapOf("USD" to 1.0, "EUR" to 0.9),
            fetchRates(
                RateProvider.ALLRATESTODAY, "USD", codes,
                get = answering(200, """{"result":"success","rates":{"EUR":0.9,"JPY":150}}"""),
            ),
        )
        // Priced in euros, restated against dollars.
        val fixer = fetchRates(
            RateProvider.APILAYER, "USD", codes, "key",
            get = answering(200, """{"success":true,"rates":{"EUR":1,"USD":1.25,"GBP":0.8}}"""),
        )
        assertEquals(0.8, fixer.getValue("EUR"), 1e-9)
        assertEquals(0.64, fixer.getValue("GBP"), 1e-9)
        assertEquals(1.0, fixer.getValue("USD"), 1e-9)

        val refused = assertThrows(RateException::class.java) {
            fetchRates(RateProvider.FIXER, "EUR", codes, "bad", get = answering(200, """{"success":false,"error":{"info":"Bad key"}}"""))
        }
        assertEquals("Bad key", refused.message)
    }

    @Test
    fun frankfurterRetriesWithoutRefusedCodes() {
        val asked = mutableListOf<String>()
        val rates = fetchRates(RateProvider.FRANKFURTER, "EUR", listOf("USD", "ETH")) { url, _ ->
            asked += url
            if (asked.size == 1) HttpAnswer(422, """{"message":"invalid currency: ETH"}""")
            else HttpAnswer(200, """[{"quote":"USD","rate":1.1}]""")
        }
        assertEquals(2, asked.size)
        assertEquals(false, "ETH" in asked[1])
        assertEquals(setOf("EUR", "USD"), rates.keys)
    }
}
