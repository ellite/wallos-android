package com.wallosapp.android.ui

import com.wallosapp.core.CustomColors
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wallosapp.android.R
import com.wallosapp.android.data.AppSettings

/** Light or dark, shown as small pictures of the app, and the web app's colour themes. */
@Composable
fun ThemeSection(viewModel: AppViewModel, settings: AppSettings) {
    val mode = themeModeOf(settings.themeMode)
    val custom = CustomColors.decode(settings.accent)
    val accent = accentOf(settings.accent)
    val accentName = settings.accent ?: Accent.BLUE.name
    val context = LocalContext.current
    val light = colorsFor(context, accent, dark = false, custom)
    val dark = colorsFor(context, accent, dark = true, custom)
    var picking by rememberSaveable { mutableStateOf(false) }

    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(CARD_GAP)) {
        ThemeMode.entries.forEach { option ->
            Choice(option == mode, { viewModel.setTheme(option.name, accentName) }, Modifier.weight(1f)) {
                Preview(
                    first = if (option == ThemeMode.DARK) dark else light,
                    second = dark.takeIf { option == ThemeMode.AUTO },
                )
                Text(stringResource(option.label), style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    // The phone's colours exist from Android 12.
    val phoneColours = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val accents: List<Accent?> = if (phoneColours) Accent.entries + null else Accent.entries
    // Null stands for the phone's colours; the custom tile follows them.
    val tiles: List<@Composable (Modifier) -> Unit> = accents.map { option ->
        @Composable { modifier: Modifier ->
            val colors = colorsFor(context, option, dark = false)
            val selected = custom == null && option == accent
            Choice(selected, { viewModel.setTheme(mode.name, option?.name ?: SYSTEM_ACCENT) }, modifier) {
                Swatch(option?.main ?: colors.primary, selected, option?.main ?: colors.tertiary)
                TileName(option?.label ?: R.string.color_system)
            }
        }
    } + @Composable { modifier: Modifier ->
        val saved = custom ?: CustomColors.decode(settings.customColors)
        Choice(custom != null, { picking = true }, modifier) {
            val shown = saved ?: CustomColors.DEFAULT
            Swatch(rgbColor(shown.main), custom != null, rgbColor(shown.accent))
            TileName(R.string.color_custom)
        }
    }
    Panel {
        Column(Modifier.padding(CARD_GAP).selectableGroup(), verticalArrangement = Arrangement.spacedBy(CARD_GAP)) {
            tiles.chunked(3).forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(CARD_GAP)) {
                    line.forEach { tile -> tile(Modifier.weight(1f)) }
                    repeat(3 - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

    if (picking) {
        ColorDialog(
            initial = custom ?: CustomColors.decode(settings.customColors) ?: CustomColors.DEFAULT,
            onDismiss = { picking = false },
            onSave = {
                picking = false
                viewModel.setTheme(mode.name, it.encode())
            },
        )
    }
    if (settings.isConnected) WebAppSection(viewModel, mode, accent, custom)
}

@Composable
private fun TileName(name: Int) {
    Text(stringResource(name), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
}

/** One option: a picture above its name, filled with the theme's colour when chosen. */
@Composable
private fun Choice(selected: Boolean, onClick: () -> Unit, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(
            Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick).padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

/** The dashboard in miniature. With [second], that scheme takes the half below the diagonal. */
@Composable
private fun Preview(first: ColorScheme, second: ColorScheme?) {
    Canvas(Modifier.fillMaxWidth().aspectRatio(0.66f).clip(MaterialTheme.shapes.medium)) {
        screen(first)
        if (second != null) {
            val below = Path().apply {
                moveTo(size.width, 0f)
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            clipPath(below) { screen(second) }
        }
    }
}

private fun DrawScope.screen(colors: ColorScheme) {
    // Everything is placed in hundredths of the width.
    val unit = size.width / 100f
    fun block(color: Color, x: Float, y: Float, width: Float, height: Float, radius: Float) = drawRoundRect(
        color, Offset(x * unit, y * unit), Size(width * unit, height * unit), CornerRadius(radius * unit),
    )

    drawRect(colors.background)
    block(colors.onBackground, 10f, 12f, 44f, 8f, 4f)
    for (card in 0..2) {
        val top = 32f + card * 29f
        block(colors.surfaceContainer, 8f, top, 84f, 24f, 8f)
        drawCircle(colors.primary, 6f * unit, Offset(21f * unit, (top + 12f) * unit))
        block(colors.onSurface, 33f, top + 6f, 36f, 4.5f, 2f)
        block(colors.onSurfaceVariant, 33f, top + 14f, 24f, 4.5f, 2f)
    }
    drawCircle(colors.primary, 11f * unit, Offset(79f * unit, size.height - 19f * unit))
}

/** A circle of one colour, or of two split along the diagonal. */
@Composable
private fun Swatch(color: Color, selected: Boolean, second: Color) {
    Box(
        Modifier.size(48.dp).clip(CircleShape)
            .drawBehind {
                drawRect(color)
                drawPath(
                    Path().apply {
                        moveTo(size.width, 0f)
                        lineTo(size.width, size.height)
                        lineTo(0f, size.height)
                        close()
                    },
                    second,
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Icon(painterResource(R.drawable.ic_done), contentDescription = null, tint = Color.White)
    }
}
