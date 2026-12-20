package com.wallosapp.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UsageTest {

    @Test
    fun readsAllowances() {
        assertEquals(Usage(7, 100), usageFromLimits("100", " 93"))
        assertNull(usageFromLimits(null, "93"))
        val answer = """{"searches_per_month":250,"this_month_usage":3}"""
        assertEquals(Usage(3, 250), googleUsage("k", { _, _ -> answer }))
        assertNull(googleUsage("k", { _, _ -> """{"error":"Invalid API key."}""" }))
    }
}
