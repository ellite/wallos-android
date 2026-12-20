package com.wallosapp.core

import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/*
 * The web app's custom colour theme, as 0xRRGGBB, and the arithmetic that keeps
 * whatever is picked readable.
 */

fun parseHexColor(text: String): Int? =
    text.trim().removePrefix("#").takeIf { it.length == 6 && it.all { c -> c.digitToIntOrNull(16) != null } }?.toInt(16)

fun hexColor(color: Int): String = "#" + (color and 0xFFFFFF).toString(16).padStart(6, '0')

/** [amount] of [other] mixed into [color], from 0 (none) to 1 (all). */
fun mixColors(color: Int, other: Int, amount: Double): Int = listOf(16, 8, 0).fold(0) { out, shift ->
    val from = color shr shift and 0xFF
    val to = other shr shift and 0xFF
    out or ((from + (to - from) * amount).roundToInt().coerceIn(0, 255) shl shift)
}

private fun luminance(color: Int): Double {
    fun channel(shift: Int): Double {
        val value = (color shr shift and 0xFF) / 255.0
        return if (value <= 0.04045) value / 12.92 else ((value + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
}

/** The contrast ratio of WCAG, from 1 to 21. */
fun contrast(a: Int, b: Int): Double {
    val (low, high) = listOf(luminance(a), luminance(b)).sorted()
    return (high + 0.05) / (low + 0.05)
}

/** [color], moved towards black or white only as far as it takes to read as text on [page]. */
fun readableOn(color: Int, page: Int, ratio: Double = 4.5): Int {
    val end = if (contrast(0x000000, page) > contrast(0xFFFFFF, page)) 0x000000 else 0xFFFFFF
    return (0..20).asSequence().map { mixColors(color, end, it / 20.0) }.firstOrNull { contrast(it, page) >= ratio } ?: end
}

data class CustomColors(val main: Int, val accent: Int, val hover: Int) {
    fun encode() = "CUSTOM " + listOf(main, accent, hover).joinToString(" ", transform = ::hexColor)

    companion object {
        /** What the web app starts a custom theme from. */
        val DEFAULT = CustomColors(0x0000FF, 0x00FFFF, 0x00008B)

        /** Null when [text] is not a stored custom theme. */
        fun decode(text: String?): CustomColors? {
            val parts = text?.split(' ')?.takeIf { it.size == 4 && it[0] == "CUSTOM" } ?: return null
            val (main, accent, hover) = parts.drop(1).map { parseHexColor(it) ?: return null }
            return CustomColors(main, accent, hover)
        }
    }
}

/** What the web app's look is set to, beyond what the phone shares with it. */
data class WebTheme(val customCss: String, val colors: CustomColors?, val mobileNavigation: Boolean)

fun WallosServer.webTheme(): WebTheme {
    val settings = client.call("api/settings/get_settings.php")["settings"] as? JsonObject
        ?: throw ServerException(ServerException.Problem.NOT_WALLOS)
    fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
    val css = (settings["custom_css"] as? JsonObject)?.text("css").orEmpty()
    val colors = (settings["custom_colors"] as? JsonObject)?.let {
        val (main, accent, hover) = listOf("main_color", "accent_color", "hover_color")
            .map { key -> parseHexColor(it.text(key)) ?: return@let null }
        CustomColors(main, accent, hover)
    }
    return WebTheme(css, colors, (settings["mobile_nav"] as? JsonPrimitive)?.intOrNull == 1)
}

fun WallosServer.setCustomCss(css: String) {
    client.call("api/settings/set_settings.php", mapOf("css" to css))
}

fun WallosServer.setMobileNavigation(on: Boolean) {
    client.call("api/settings/set_settings.php", mapOf("mobile_nav" to if (on) "1" else "0"))
}

/**
 * Gives the web app a theme: [mode] 0 light, 1 dark, 2 as the system, and either
 * one of its colour themes or [colors] of one's own, which cover any theme.
 */
fun WallosServer.setWebTheme(mode: Int, colorTheme: String?, colors: CustomColors?) {
    val fields = buildMap {
        put("dark_theme", "$mode")
        if (colorTheme != null) put("color_theme", colorTheme)
        if (colors == null) {
            put("reset_custom_colors", "1")
        } else {
            put("main_color", hexColor(colors.main))
            put("accent_color", hexColor(colors.accent))
            put("hover_color", hexColor(colors.hover))
        }
    }
    client.call("api/settings/set_settings.php", fields)
}
