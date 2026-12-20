package com.wallosapp.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeColorsTest {

    @Test
    fun storedThemesComeBackAndOthersDoNot() {
        val colors = CustomColors(0x0000FF, 0x00FFFF, 0x00008B)
        assertEquals("CUSTOM #0000ff #00ffff #00008b", colors.encode())
        assertEquals(colors, CustomColors.decode(colors.encode()))
        assertNull(CustomColors.decode("BLUE"))
        assertNull(CustomColors.decode("CUSTOM #0000ff nope #00008b"))
        assertNull(parseHexColor("-12345"))
    }

    @Test
    fun paleAndDarkPicksStayReadable() {
        for (pick in listOf(0xFFFF00, 0xFFFFFF, 0x000000, 0x00008B)) {
            for (page in listOf(0xFFFFFF, 0x0E1014)) {
                assertTrue(contrast(readableOn(pick, page), page) >= 4.5)
            }
        }
        // One that already reads is left alone.
        assertEquals(0x0000FF, readableOn(0x0000FF, 0xFFFFFF))
    }
}
