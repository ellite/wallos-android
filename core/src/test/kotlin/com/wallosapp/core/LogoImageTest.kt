package com.wallosapp.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LogoImageTest {

    private val white = 0xFFFFFFFF.toInt()
    private val black = 0xFF000000.toInt()
    private val red = 0xFFCC2020.toInt()
    private val offWhite = 0xFFF5F5F5.toInt()

    /** A page of [background] with [ink] in a block in the middle. */
    private fun picture(background: Int, vararg ink: Int, size: Int = 12) = LogoImage(
        size, size,
        IntArray(size * size) {
            val x = it % size
            val y = it / size
            if (x in 4..7 && y in 4..7) ink[(x - 4) % ink.size] else background
        },
    )

    @Test
    fun clearsWhatIsCloseToTheCornerAndCrops() {
        val source = picture(white, black, red, offWhite, black)
        val cut = source.withoutBackground().cropped()
        assertEquals(8, cut.width)
        assertEquals(8, cut.height)
        assertEquals(0, cut.pixels[0])
        assertEquals(black, cut.pixels[2 * 8 + 2])
        assertEquals(red, cut.pixels[2 * 8 + 3])
        // Nearly the background's colour counts as background.
        assertEquals(0, cut.pixels[2 * 8 + 4])
        // Nothing but background stays as it was.
        val blank = LogoImage(4, 4, IntArray(16) { white })
        assertArrayEquals(blank.pixels, blank.withoutBackground().pixels)
    }

    @Test
    fun tellsDarkInkFromLightAndLeavesColourAlone() {
        // Gaps between the strokes, as lettering has.
        val dark = picture(0, black, 0, red, 0)
        assertEquals("dark", dark.textColor())
        assertEquals("light", picture(0, white, 0, red, 0).textColor())
        assertNull(picture(0, red).textColor())
        assertNull(picture(0, black, white).textColor())

        val variant = dark.themedVariant()
        assertEquals(white, variant.pixels[4 * 12 + 4])
        assertEquals(red, variant.pixels[4 * 12 + 6])
        assertEquals(0, variant.pixels[0])
    }

    @Test
    fun leavesColourOnItsOwnBackingAlone() {
        val dark = 0xFF28282A.toInt()
        // A dark tile with a coloured mark in the middle.
        assertNull(picture(dark, red).textColor())
        // The same with nothing round it still counts as black ink.
        assertEquals("dark", picture(0, dark).textColor())
    }
}
