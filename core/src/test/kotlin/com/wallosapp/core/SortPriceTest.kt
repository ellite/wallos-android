package com.wallosapp.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SortPriceTest {

    @Test
    fun followsTheMonthlyPriceSetting() {
        // 120 a year is 10 a month, so it ranks below 15 a month only when monthly prices are shown.
        assertEquals(120.0, sortPrice(120.0, 1.0, Cycle.YEARS, 1, monthly = false), 0.001)
        assertEquals(10.0, sortPrice(120.0, 1.0, Cycle.YEARS, 1, monthly = true), 0.001)
        assertEquals(15.0, sortPrice(15.0, 1.0, Cycle.MONTHS, 1, monthly = true), 0.001)
    }

    @Test
    fun comparesInTheMainCurrency() {
        assertEquals(5.0, sortPrice(10.0, 2.0, Cycle.MONTHS, 1, monthly = false), 0.001)
        assertEquals(2.5, sortPrice(10.0, 2.0, Cycle.MONTHS, 2, monthly = true), 0.001)
        // Without a usable rate the raw price stands in.
        assertEquals(10.0, sortPrice(10.0, null, Cycle.MONTHS, 1, monthly = false), 0.001)
        assertEquals(10.0, sortPrice(120.0, null, Cycle.YEARS, 1, monthly = true), 0.001)
        assertEquals(10.0, sortPrice(120.0, 0.0, Cycle.YEARS, 1, monthly = true), 0.001)
    }

    @Test
    fun oneTimePurchasesKeepTheirFullPrice() {
        // They have no monthly price, but still rank among themselves.
        assertEquals(500.0, sortPrice(500.0, 1.0, Cycle.ONE_TIME, 1, monthly = true), 0.001)
        assertEquals(20.0, sortPrice(20.0, 1.0, Cycle.ONE_TIME, 1, monthly = false), 0.001)
    }

    @Test
    fun rowsShowOneTimePurchasesAtFullPrice() {
        assertEquals(49.0, listPrice(49.0, Cycle.ONE_TIME, 1, monthly = true), 0.001)
        assertEquals(10.0, listPrice(120.0, Cycle.YEARS, 1, monthly = true), 0.001)
        assertEquals(120.0, listPrice(120.0, Cycle.YEARS, 1, monthly = false), 0.001)
    }

    @Test
    fun treatsFrequencyZeroAsOne() {
        assertEquals(15.0, sortPrice(15.0, 1.0, Cycle.MONTHS, 0, monthly = true), 0.001)
    }
}
