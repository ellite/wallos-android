package com.wallosapp.core

import org.junit.Assert.assertEquals
import org.junit.Test

class NaturalOrderTest {
    @Test
    fun `numbers inside names compare by value`() {
        assertEquals(
            listOf("1Password", "Plan 2", "plan 9", "Plan 10", "Plan 10 Plus"),
            listOf("Plan 10 Plus", "plan 9", "Plan 10", "1Password", "Plan 2").sortedWith(naturalOrder),
        )
    }
}
