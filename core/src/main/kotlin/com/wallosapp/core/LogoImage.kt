package com.wallosapp.core

import kotlin.math.max
import kotlin.math.min

/**
 * What the server does to logos, with its thresholds: includes/gd_background_removal.php
 * and includes/logo_theme_variant.php. Pixels are 0xAARRGGBB, not premultiplied.
 */
class LogoImage(val width: Int, val height: Int, val pixels: IntArray) {

    /** Clears every pixel close to the colour of the top left corner, unless that is already clear. */
    fun withoutBackground(): LogoImage {
        val corner = pixels[0]
        if (corner.alpha == 0) return this
        val limit = 3 * BACKGROUND_FUZZ * BACKGROUND_FUZZ
        val cleared = IntArray(pixels.size) {
            val pixel = pixels[it]
            val red = pixel.red - corner.red
            val green = pixel.green - corner.green
            val blue = pixel.blue - corner.blue
            if (red * red + green * green + blue * blue <= limit) 0 else pixel
        }
        // A picture that is all background is better left alone than made invisible.
        return if (cleared.none { it.visible }) this else LogoImage(width, height, cleared)
    }

    /** Cut down to what is visible, with [padding] around it. */
    fun cropped(padding: Int = 2): LogoImage {
        var top = height
        var bottom = -1
        var left = width
        var right = -1
        for (y in 0 until height) {
            for (x in 0 until width) {
                if (!pixels[y * width + x].visible) continue
                top = min(top, y)
                bottom = max(bottom, y)
                left = min(left, x)
                right = max(right, x)
            }
        }
        if (bottom < 0) return this
        val fromX = max(0, left - padding)
        val fromY = max(0, top - padding)
        val newWidth = min(width - fromX, right - left + 1 + padding * 2)
        val newHeight = min(height - fromY, bottom - top + 1 + padding * 2)
        val out = IntArray(newWidth * newHeight)
        for (y in 0 until newHeight) {
            val start = (fromY + y) * width + fromX
            pixels.copyInto(out, y * newWidth, start, start + newWidth)
        }
        return LogoImage(newWidth, newHeight, out)
    }

    /**
     * "dark" for a logo with black ink, "light" with white ink, and null where
     * there is neither, so much of both that it is meant that way, or colour on a
     * backing of the logo's own, which reads on either theme as it is.
     */
    fun textColor(): String? {
        var visible = 0
        var black = 0
        var white = 0
        var coloured = 0
        var left = width
        var right = -1
        var top = height
        var bottom = -1
        pixels.forEachIndexed { index, pixel ->
            if (!pixel.visible) return@forEachIndexed
            visible++
            left = min(left, index % width)
            right = max(right, index % width)
            top = min(top, index / width)
            bottom = max(bottom, index / width)
            if (!pixel.grey) {
                coloured++
                return@forEachIndexed
            }
            val lightness = (pixel.red + pixel.green + pixel.blue) / 3.0
            if (lightness <= 60) black++ else if (lightness >= 200) white++
        }
        if (visible == 0) return null
        // A square or rounded square fills its box where a circle or lettering does not.
        // Inverting such a backing would put a light box on the dark theme.
        val coverage = visible.toDouble() / ((right - left + 1) * (bottom - top + 1))
        if (coverage >= 0.85 && coloured.toDouble() / visible >= 0.05) return null
        val dark = black.toDouble() / visible >= 0.05
        val light = white.toDouble() / visible >= 0.05
        if (!dark && !light) return null
        if (dark && light && min(black, white).toDouble() / max(black, white) > 0.3) return null
        return if (black > white) "dark" else "light"
    }

    /** The same logo for the other theme: greys inverted, colours and transparency untouched. */
    fun themedVariant(): LogoImage = LogoImage(
        width, height,
        IntArray(pixels.size) {
            val pixel = pixels[it]
            // Flipping the three colour bytes turns each into 255 minus itself.
            if (pixel.visible && pixel.grey) pixel xor 0x00FFFFFF else pixel
        },
    )
}

private const val BACKGROUND_FUZZ = 26

private val Int.alpha get() = ushr(24)
private val Int.red get() = shr(16) and 0xFF
private val Int.green get() = shr(8) and 0xFF
private val Int.blue get() = this and 0xFF
private val Int.visible get() = alpha > 4
private val Int.grey get() = maxOf(red, green, blue) - minOf(red, green, blue) <= 20
