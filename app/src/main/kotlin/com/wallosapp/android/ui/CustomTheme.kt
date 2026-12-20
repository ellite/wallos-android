@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.wallosapp.android.R
import com.wallosapp.core.CustomColors
import com.wallosapp.core.ServerException
import com.wallosapp.core.WallosServer
import com.wallosapp.core.WebTheme
import com.wallosapp.core.hexColor
import com.wallosapp.core.parseHexColor
import com.wallosapp.core.setCustomCss
import com.wallosapp.core.setMobileNavigation
import com.wallosapp.core.setWebTheme
import com.wallosapp.core.webTheme
import kotlinx.coroutines.launch

/** The web app's three custom colours, each picked by its sliders or typed. */
@Composable
fun ColorDialog(initial: CustomColors, onDismiss: () -> Unit, onSave: (CustomColors) -> Unit) {
    var main by rememberSaveable { mutableIntStateOf(initial.main) }
    var accent by rememberSaveable { mutableIntStateOf(initial.accent) }
    var hover by rememberSaveable { mutableIntStateOf(initial.hover) }
    var which by rememberSaveable { mutableIntStateOf(0) }
    val names = listOf(R.string.main_color, R.string.accent_color, R.string.hover_color)
    val values = listOf(main, accent, hover)
    fun set(color: Int) = when (which) {
        0 -> main = color
        1 -> accent = color
        else -> hover = color
    }
    val same = main == accent

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.custom_colors)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    values.forEach { color ->
                        Box(Modifier.weight(1f).height(40.dp).clip(MaterialTheme.shapes.medium).background(rgbColor(color)))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    names.forEachIndexed { index, name ->
                        FilterChip(
                            selected = which == index,
                            onClick = { which = index },
                            label = { Text(stringResource(name)) },
                            border = null,
                        )
                    }
                }
                ColorSliders(which, values[which], ::set)
                if (same) Text(stringResource(R.string.colors_must_differ), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { ConfirmButton(R.string.save, enabled = !same) { onSave(CustomColors(main, accent, hover)) } },
        dismissButton = { CancelButton(onDismiss) },
    )
}

@Composable
private fun ColorSliders(which: Int, color: Int, onChange: (Int) -> Unit) {
    // Kept apart from the colour: grey has no hue to read back.
    val hsv = remember(which) { FloatArray(3).also { AndroidColor.colorToHSV(0xFF000000.toInt() or color, it) } }
    var text by remember(which) { mutableStateOf(hexColor(color)) }
    var moved by remember(which) { mutableIntStateOf(0) }
    val labels = listOf(R.string.hue, R.string.saturation, R.string.brightness)
    labels.forEachIndexed { index, label ->
        val name = stringResource(label)
        Text(name, style = MaterialTheme.typography.labelMedium)
        Slider(
            // Read through [moved] so that the knob follows.
            value = moved.let { hsv[index] },
            onValueChange = {
                hsv[index] = it
                moved++
                val picked = AndroidColor.HSVToColor(hsv) and 0xFFFFFF
                text = hexColor(picked)
                onChange(picked)
            },
            valueRange = 0f..if (index == 0) 359f else 1f,
            modifier = Modifier.semantics { contentDescription = name },
        )
    }
    Field(
        text,
        {
            text = it
            parseHexColor(it)?.let { typed ->
                AndroidColor.colorToHSV(0xFF000000.toInt() or typed, hsv)
                moved++
                onChange(typed)
            }
        },
        R.string.hex_color, Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
        container = MaterialTheme.colorScheme.surfaceContainerHighest,
    )
}

/** The look of the web app, which is the account's own and apart from the phone's. */
@Composable
fun WebAppSection(viewModel: AppViewModel, mode: ThemeMode, accent: Accent?, custom: CustomColors?) {
    var web by remember { mutableStateOf<WebTheme?>(null) }
    var problem by remember { mutableStateOf<ServerException?>(null) }
    var version by remember { mutableIntStateOf(0) }
    var sent by remember(mode, accent, custom) { mutableStateOf(false) }
    var editing by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun send(call: (WallosServer) -> Unit, done: () -> Unit = {}) {
        scope.launch {
            try {
                viewModel.onServer(call)
                done()
                version++
            } catch (error: ServerException) {
                problem = error
            }
        }
    }
    LaunchedEffect(version) {
        try {
            web = viewModel.onServer { it.webTheme() }
        } catch (error: ServerException) {
            problem = error
        }
    }

    SectionTitle(R.string.web_app)
    // The phone's colours mean nothing to a browser.
    val shareable = custom != null || accent != null
    Panel {
        PanelRow(
            stringResource(R.string.theme_on_web), R.drawable.ic_upload,
            overline = when {
                !shareable -> stringResource(R.string.theme_not_for_web)
                sent -> stringResource(R.string.saved)
                else -> null
            },
            onClick = {
                if (shareable) {
                    val number = when (mode) {
                        ThemeMode.LIGHT -> 0
                        ThemeMode.DARK -> 1
                        ThemeMode.AUTO -> 2
                    }
                    val name = accent?.name?.lowercase().takeIf { custom == null }
                    send({ it.setWebTheme(number, name, custom) }) { sent = true }
                }
            },
        )
        PanelRow(stringResource(R.string.custom_css), R.drawable.ic_edit) { if (web != null) editing = true }
    }
    web?.let { current ->
        SwitchRow(R.string.mobile_navigation, current.mobileNavigation) { on -> send({ it.setMobileNavigation(on) }) }
    }

    val current = web
    if (editing && current != null) {
        var css by rememberSaveable { mutableStateOf(current.customCss) }
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text(stringResource(R.string.custom_css)) },
            text = {
                Field(
                    css, { css = it }, R.string.custom_css, Modifier.fillMaxWidth().height(240.dp), singleLine = false,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                    container = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
            },
            confirmButton = {
                ConfirmButton(R.string.save) {
                    val text = css
                    editing = false
                    send({ it.setCustomCss(text) })
                }
            },
            dismissButton = { CancelButton { editing = false } },
        )
    }
    problem?.let { FailureDialog(it) { problem = null } }
}
