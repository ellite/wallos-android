package com.wallosapp.core

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportsTest {

    private val item = ExportItem(
        id = 4, name = "Films, and \"more\"", price = 1234.5, symbol = "$", cycle = Cycle.MONTHS, frequency = 3,
        nextPayment = LocalDate.of(2027, 1, 31), categories = listOf("A", "B"), notes = "one\ntwo; é".repeat(1),
    )

    @Test
    fun theListAsTheWebExportsIt() {
        val csv = subscriptionsCsv(listOf(item))
        assertTrue(csv.startsWith("\uFEFFName,Payment Cycle,Next Payment,Renewal,"))
        assertTrue(csv.contains("\"Films  and \"\"more\"\"\",Every 3 Months,2027-01-31,Automatic,A / B,,,$1234.5,\"one\ntwo; é\""))
        assertTrue(subscriptionsJson(listOf(item)).contains("\"Payment Cycle\":\"Every 3 Months\""))
    }

    @Test
    fun theCalendarEscapesFoldsAndLeavesOutInactiveOnes() {
        val long = item.copy(notes = "é".repeat(100), notifyDaysBefore = -1)
        val file = calendarFile(listOf(long, item.copy(id = 5, inactive = true)), 7, Instant.parse("2026-12-08T10:00:00Z"))
        assertEquals(1, Regex("BEGIN:VEVENT").findAll(file).count())
        assertTrue(file.contains("SUMMARY:Films\\, and \"more\"\r\n"))
        assertTrue(file.contains("DTSTAMP:20261208T100000Z"))
        assertTrue(file.contains("TRIGGER:-P7D"))
        assertTrue(file.split("\r\n").all { it.toByteArray().size <= 76 })
        assertTrue(file.replace("\r\n ", "").contains("é".repeat(100)))
    }

    @Test
    fun theCalendarReminderFollowsTheSubscriptionsSetting() {
        fun trigger(before: Int?) = calendarFile(listOf(item.copy(notifyDaysBefore = before)), 5, Instant.EPOCH)
            .split("\r\n").single { it.startsWith("TRIGGER:") }
        assertEquals("TRIGGER:-P5D", trigger(-1))
        assertEquals("TRIGGER:-P0D", trigger(0))
        assertEquals("TRIGGER:-P3D", trigger(3))
        assertEquals("TRIGGER:-P1D", trigger(null))
    }

    @Test
    fun theCalendarLinksToTheServerWhenThereIsOne() {
        fun links(url: String?) = calendarFile(listOf(item), 5, Instant.EPOCH, url)
            .split("\r\n").filter { it.startsWith("URL:") || it.startsWith("ATTENDEE") }
        assertEquals(emptyList<String>(), links(null))
        assertEquals(listOf("URL:https://wallos.example.com"), links("https://wallos.example.com"))
        assertEquals(listOf("URL:https://a.test/ATTENDEE:x"), links("https://a.test/\r\nATTENDEE:x"))
    }
}
