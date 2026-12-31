package com.wallosapp.core

import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryTotalsTest {

    private fun cost(price: Double, currency: Long, rate: Double?, vararg categories: Long, cycle: Cycle = Cycle.MONTHS) =
        CategoryCost(price, cycle, 1, currency, rate, categories.toList())

    @Test
    fun convertsAndSplitsAcrossCategories() {
        val totals = categoryTotals(listOf(cost(10.0, 1, 1.0, 7), cost(22.0, 2, 1.1, 7, 8)), mainCurrencyId = 1)
        assertEquals(20.0, totals.getValue(7).amount, 0.001)
        assertEquals(1L, totals.getValue(7).currencyId)
        assertEquals(10.0, totals.getValue(8).amount, 0.001)
    }

    @Test
    fun leavesOutOneTimePurchases() {
        assertEquals(emptyMap<Long, CategoryTotal>(), categoryTotals(listOf(cost(49.0, 1, 1.0, 7, cycle = Cycle.ONE_TIME)), 1))
    }

    @Test
    fun mixedCurrenciesWithoutARateHaveNoTotal() {
        for (rate in listOf(null, 1.0)) {
            val totals = categoryTotals(listOf(cost(10.0, 1, 1.0, 7), cost(22.0, 2, rate, 7, 8)), 1)
            assertEquals(null, totals[7L])
            // All of it in one currency, so it is totalled in that.
            assertEquals(CategoryTotal(11.0, 2), totals[8L])
        }
    }
}
