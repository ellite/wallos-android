@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import com.wallosapp.core.readableOn
import com.wallosapp.core.mixColors
import com.wallosapp.core.contrast
import com.wallosapp.core.CustomColors
import android.app.Activity
import android.content.Context
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.core.view.WindowCompat
import com.wallosapp.android.R

enum class ThemeMode(val label: Int) {
    LIGHT(R.string.theme_light),
    DARK(R.string.theme_dark),
    AUTO(R.string.theme_auto),
}

private class Tones(val primary: Long, val onPrimary: Long, val container: Long, val onContainer: Long)

/** The web app's colour themes. [main] and [soft] are its main and accent colours. */
enum class Accent(
    val label: Int,
    val main: Color,
    val soft: Color,
    private val light: Tones,
    private val dark: Tones,
) {
    // Where the web colour is too pale for text on white, a darker tone of it is primary.
    BLUE(
        R.string.color_blue, Color(0xFF2563EB), Color(0xFF93C5FD),
        Tones(0xFF2563EB, 0xFFFFFFFF, 0xFFDBE6FE, 0xFF0B2A70), Tones(0xFF93C5FD, 0xFF08285C, 0xFF1E3A8A, 0xFFDBEAFE),
    ),
    GREEN(
        R.string.color_green, Color(0xFF6B8E23), Color(0xFF9ACD32),
        Tones(0xFF556B2F, 0xFFFFFFFF, 0xFFE2F0C0, 0xFF1D2A00), Tones(0xFFB5D668, 0xFF233500, 0xFF3F5216, 0xFFE2F0C0),
    ),
    RED(
        R.string.color_red, Color(0xFFF45A40), Color(0xFFF79988),
        Tones(0xFFC2341F, 0xFFFFFFFF, 0xFFFFDAD3, 0xFF410600), Tones(0xFFFFB4A6, 0xFF5F1307, 0xFF8A2616, 0xFFFFDAD3),
    ),
    YELLOW(
        R.string.color_yellow, Color(0xFFFFAE00), Color(0xFFFAEA8F),
        Tones(0xFF8A5D00, 0xFFFFFFFF, 0xFFFFDF9E, 0xFF2B1B00), Tones(0xFFFFC24D, 0xFF3F2A00, 0xFF5C4000, 0xFFFFDF9E),
    ),
    PURPLE(
        R.string.color_purple, Color(0xFF6D4AFF), Color(0xFFB086FF),
        Tones(0xFF6D4AFF, 0xFFFFFFFF, 0xFFE7DEFF, 0xFF1F0060), Tones(0xFFC3B2FF, 0xFF2F0F94, 0xFF4B30B8, 0xFFE7DEFF),
    );

    fun scheme(isDark: Boolean): ColorScheme {
        val tones = if (isDark) dark else light
        return tinted(
            isDark, Color(tones.primary), Color(tones.onPrimary), Color(tones.container), Color(tones.onContainer),
            inverse = Color(if (isDark) light.primary else dark.primary),
        )
    }
}

/** The web page's surfaces with one colour of accent on them. */
private fun tinted(isDark: Boolean, primary: Color, onPrimary: Color, container: Color, onContainer: Color, inverse: Color) =
    (if (isDark) webDark else webLight).copy(
        primary = primary, onPrimary = onPrimary, primaryContainer = container, onPrimaryContainer = onContainer,
        secondary = primary, onSecondary = onPrimary, secondaryContainer = container, onSecondaryContainer = onContainer,
        tertiary = primary, onTertiary = onPrimary, tertiaryContainer = container, onTertiaryContainer = onContainer,
        surfaceTint = primary,
        inversePrimary = inverse,
    )

fun rgbColor(color: Int) = Color(0xFF000000.toInt() or color)

/** Someone's own colours, moved as far as it takes to keep text readable. */
private fun CustomColors.scheme(isDark: Boolean): ColorScheme {
    fun page(dark: Boolean) = if (dark) 0x0E1014 else 0xFFFFFF
    val primary = readableOn(main, page(isDark))
    val onPrimary = if (contrast(0xFFFFFF, primary) >= contrast(0x000000, primary)) 0xFFFFFF else 0x000000
    val container = mixColors(page(isDark), accent, if (isDark) 0.28 else 0.22)
    return tinted(
        isDark, rgbColor(primary), rgbColor(onPrimary), rgbColor(container), rgbColor(readableOn(main, container, 7.0)),
        inverse = rgbColor(readableOn(main, page(!isDark))),
    )
}

fun themeModeOf(name: String?): ThemeMode = ThemeMode.entries.firstOrNull { it.name == name } ?: ThemeMode.AUTO

/** Stored when the phone's own colours are chosen. */
const val SYSTEM_ACCENT = "SYSTEM"

/** Wallos blue unless chosen otherwise; null for the phone's colours. */
fun accentOf(name: String?): Accent? =
    if (name == SYSTEM_ACCENT) null else Accent.entries.firstOrNull { it.name == name } ?: Accent.BLUE

/*
 * A plain page with filled surfaces on it, and no outlines or shadows: the fill
 * alone sets a card off. Sheets share the page's tone so rows show on them too.
 */
private val webLight = lightColorScheme(
    background = Color.White, onBackground = Color(0xFF141A26),
    surface = Color.White, onSurface = Color(0xFF141A26),
    surfaceVariant = Color(0xFFE6E9F0), onSurfaceVariant = Color(0xFF596275),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color(0xFFF0F2F6),
    surfaceContainerHigh = Color(0xFFE8EBF1), surfaceContainerHighest = Color(0xFFDFE3EC),
    outline = Color(0xFF7C869A), outlineVariant = Color(0xFFDDE1E9),
    error = Color(0xFFC62828),
)

private val webDark = darkColorScheme(
    background = Color(0xFF0E1014), onBackground = Color(0xFFE8EBF2),
    surface = Color(0xFF0E1014), onSurface = Color(0xFFE8EBF2),
    surfaceVariant = Color(0xFF2A2F3A), onSurfaceVariant = Color(0xFF9EA6B7),
    surfaceContainerLowest = Color(0xFF0B0D11), surfaceContainerLow = Color(0xFF121419), surfaceContainer = Color(0xFF1B1E26),
    surfaceContainerHigh = Color(0xFF252934), surfaceContainerHighest = Color(0xFF2F3441),
    outline = Color(0xFF6B7488), outlineVariant = Color(0xFF2C313D),
)

/** The web app's typeface. */
private val barlow = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
)

private fun wallosTypography(): Typography {
    val base = Typography()
    fun TextStyle.brand() = copy(fontFamily = barlow)
    fun TextStyle.strong() = brand().copy(fontWeight = FontWeight.SemiBold)
    return base.copy(
        displayLarge = base.displayLarge.brand(), displayMedium = base.displayMedium.brand(), displaySmall = base.displaySmall.brand(),
        headlineLarge = base.headlineLarge.brand(), headlineMedium = base.headlineMedium.brand(), headlineSmall = base.headlineSmall.brand(),
        titleLarge = base.titleLarge.brand(), titleMedium = base.titleMedium.brand(), titleSmall = base.titleSmall.brand(),
        bodyLarge = base.bodyLarge.brand(), bodyMedium = base.bodyMedium.brand(), bodySmall = base.bodySmall.brand(),
        labelLarge = base.labelLarge.brand(), labelMedium = base.labelMedium.brand(), labelSmall = base.labelSmall.brand(),
        displayLargeEmphasized = base.displayLargeEmphasized.brand(), displayMediumEmphasized = base.displayMediumEmphasized.brand(),
        displaySmallEmphasized = base.displaySmallEmphasized.brand(), headlineLargeEmphasized = base.headlineLargeEmphasized.strong(),
        headlineMediumEmphasized = base.headlineMediumEmphasized.strong(), headlineSmallEmphasized = base.headlineSmallEmphasized.strong(),
        titleLargeEmphasized = base.titleLargeEmphasized.strong(), titleMediumEmphasized = base.titleMediumEmphasized.strong(),
        titleSmallEmphasized = base.titleSmallEmphasized.strong(), bodyLargeEmphasized = base.bodyLargeEmphasized.brand(),
        bodyMediumEmphasized = base.bodyMediumEmphasized.brand(), bodySmallEmphasized = base.bodySmallEmphasized.brand(),
        labelLargeEmphasized = base.labelLargeEmphasized.brand(), labelMediumEmphasized = base.labelMediumEmphasized.brand(),
        labelSmallEmphasized = base.labelSmallEmphasized.brand(),
    )
}

/** The dot and triangle of the logo. */
private val LocalLogoColors = staticCompositionLocalOf { Accent.BLUE.main to Accent.BLUE.soft }

/**
 * What the app is painted with: [custom] colours where set, else [accent], where
 * null means the phone's colours, on a phone that has them.
 */
fun colorsFor(context: Context, accent: Accent?, dark: Boolean, custom: CustomColors? = null): ColorScheme = when {
    custom != null -> custom.scheme(dark)
    accent == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    else -> (accent ?: Accent.BLUE).scheme(dark)
}

/** [accent] null means the phone's own colours (Android 12 and later); [custom] overrides it. */
@Composable
fun WallosTheme(mode: ThemeMode, accent: Accent?, custom: CustomColors? = null, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.AUTO -> isSystemInDarkTheme()
    }
    val dynamic = custom == null && accent == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val colors = colorsFor(LocalContext.current, accent, dark, custom)
    val logo = when {
        custom != null -> rgbColor(custom.main) to rgbColor(custom.accent)
        dynamic -> colors.primary to colors.inversePrimary
        else -> (accent ?: Accent.BLUE).let { it.main to it.soft }
    }

    // Status and navigation bar icons follow the app's theme, not only the phone's.
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }

    CompositionLocalProvider(LocalLogoColors provides logo) {
        MaterialExpressiveTheme(
            colorScheme = colors,
            typography = wallosTypography(),
            motionScheme = MotionScheme.expressive(),
            content = content,
        )
    }
}

/** The Wallos wordmark, coloured by the theme like the web app's. */
@Composable
fun WallosLogo(height: Dp, modifier: Modifier = Modifier) {
    val (main, soft) = LocalLogoColors.current
    val name = stringResource(R.string.app_name)
    Box(modifier.height(height).aspectRatio(2146f / 798f).semantics { contentDescription = name }) {
        listOf(
            R.drawable.logo_triangle to soft,
            R.drawable.logo_dot to main,
            R.drawable.logo_text to MaterialTheme.colorScheme.onSurface,
        ).forEach { (layer, color) ->
            Image(painterResource(layer), contentDescription = null, Modifier.fillMaxSize(), colorFilter = ColorFilter.tint(color))
        }
    }
}
