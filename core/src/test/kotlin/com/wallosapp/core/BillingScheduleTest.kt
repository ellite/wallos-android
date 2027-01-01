package com.wallosapp.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BillingScheduleTest {

    @Test
    fun matchesTheServer() {
        val lines = javaClass.getResource("/billing_fixtures.tsv")!!.readText().trim().lines()
        assertEquals(3000, lines.size)
        for (line in lines) {
            val f = line.split('\t')
            fun date(i: Int) = f[i].takeIf { it.isNotEmpty() }?.let(LocalDate::parse)
            val cycle = Cycle.fromId(f[0].toInt())!!
            val every = f[1].toInt()
            val next = date(2)!!
            val anchor = date(3)
            val today = date(4)!!

            assertEquals(line, date(7)!! to date(8)!!, BillingSchedule.period(next, cycle, every, anchor, today))
            assertEquals(line, f[9] == "1", BillingSchedule.isPaidThisCycle(date(5), next, cycle, every, anchor, today))
            assertEquals(line, f[10].toInt(), BillingSchedule.progressPercent(next, cycle, every, anchor, today))
            assertEquals(line, date(11), BillingSchedule.advance(next, every, cycle, today, false, anchor))
            assertEquals(line, date(12), BillingSchedule.advance(next, every, cycle, today, true, anchor))
            assertEquals(line, date(13), BillingSchedule.anchorDate(date(6), next, cycle, every))
            assertEquals(line, date(14), BillingSchedule.currentAnchor(anchor, next))
        }
    }

    @Test
    fun paymentDatesMatchTheServer() {
        val lines = javaClass.getResource("/occurrence_fixtures.tsv")!!.readText().trimEnd('\n').lines()
        assertEquals(1500, lines.size)
        for (line in lines) {
            val f = line.split('\t')
            val dates = f[7].split(',').filter { it.isNotEmpty() }.map(LocalDate::parse)
            val result = BillingSchedule.occurrences(
                LocalDate.parse(f[2]), Cycle.fromId(f[0].toInt())!!, f[1].toInt(),
                f[3].takeIf { it.isNotEmpty() }?.let(LocalDate::parse), f[4] == "1",
                LocalDate.parse(f[5]), LocalDate.parse(f[6]),
            )
            assertEquals(line, dates, result)
        }
    }

    @Test
    fun monthEndReturnsAfterAShortMonth() {
        val january = LocalDate.parse("2027-01-31")
        val february = BillingSchedule.advance(january, 1, Cycle.MONTHS, january, renew = true, anchor = january)!!
        assertEquals(LocalDate.parse("2027-02-28"), february)
        assertEquals(LocalDate.parse("2027-03-31"), BillingSchedule.advance(february, 1, Cycle.MONTHS, february, true, january))
    }

    @Test
    fun unusableSchedulesDoNotAdvance() {
        val day = LocalDate.parse("2027-01-01")
        assertNull(BillingSchedule.advance(day, 0, Cycle.MONTHS, day))
        assertNull(BillingSchedule.advance(day, 1, Cycle.ONE_TIME, day))
        assertNull(BillingSchedule.advance(LocalDate.parse("0001-01-01"), 1, Cycle.DAYS, day))
    }

    @Test
    fun monthlyCostEstimates() {
        assertEquals(10.0, pricePerMonth(120.0, Cycle.YEARS, 1), 0.001)
        assertEquals(43.5, pricePerMonth(10.0, Cycle.WEEKS, 1), 0.001)
        assertEquals(0.0, pricePerMonth(10.0, Cycle.ONE_TIME, 1), 0.001)
        assertNull(toMainCurrency(10.0, null))
        assertEquals(5.0, toMainCurrency(10.0, 2.0)!!, 0.001)
    }

    @Test
    fun nothingIsDueBeforeTheStartDate() {
        val next = LocalDate.parse("2030-01-05")
        val start = LocalDate.parse("2030-01-20")
        assertEquals(
            listOf(LocalDate.parse("2030-01-26")),
            BillingSchedule.stillDue(next, Cycle.WEEKS, 1, null, true, null, LocalDate.parse("2030-01-01"), LocalDate.parse("2030-01-31"), start),
        )
    }
}
