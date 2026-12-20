@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wallosapp.android.R
import com.wallosapp.core.BrickBreaker

/** The easter egg behind the version number. */
@Composable
fun BrickBreakerScreen(onBack: () -> Unit) {
    // The screen stays on while playing without being touched.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    var frame by remember { mutableLongStateOf(0L) }
    var game by remember { mutableStateOf<BrickBreaker?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                colors = barColors(),
                navigationIcon = { BackButton(onBack) },
                title = {
                    // The game is not observed; each frame says to look again.
                    val shown = frame.let { game }
                    if (shown != null) Text(stringResource(R.string.game_score, shown.score, shown.lives))
                },
            )
        },
    ) { padding ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
            val unit = constraints.maxWidth / BrickBreaker.WIDTH
            val field = constraints.maxHeight / unit
            val current = remember(field) { BrickBreaker(field).also { game = it } }

            LaunchedEffect(current) {
                var last = withFrameNanos { it }
                while (true) {
                    withFrameNanos { now ->
                        // A long pause, such as another app on top, is not played through.
                        current.advance(((now - last) / 1e9f).coerceAtMost(1f / 30))
                        last = now
                        frame = now
                    }
                }
            }

            // The wall wears the five colour themes.
            val rows = Accent.entries.map { it.main }
            val ball = MaterialTheme.colorScheme.primary
            val bat = MaterialTheme.colorScheme.onSurface
            Canvas(
                Modifier.fillMaxSize()
                    .pointerInput(current) { detectTapGestures { current.tap() } }
                    .pointerInput(current) { detectHorizontalDragGestures { _, distance -> current.steer(distance / unit) } },
            ) {
                frame // Redrawn every frame.
                fun block(color: Color, left: Float, top: Float, width: Float, height: Float) =
                    drawRoundRect(color, Offset(left * unit, top * unit), Size(width * unit, height * unit), CornerRadius(unit))
                current.bricks.forEach {
                    block(rows[it.row % rows.size], it.left, it.top, BrickBreaker.BRICK_WIDTH, BrickBreaker.BRICK_HEIGHT)
                }
                block(bat, current.bat - BrickBreaker.BAT_WIDTH / 2, current.batTop, BrickBreaker.BAT_WIDTH, BrickBreaker.BAT_HEIGHT)
                drawCircle(ball, BrickBreaker.RADIUS * unit, Offset(current.x * unit, current.y * unit))
            }

            val message = when (frame.let { current.phase }) {
                BrickBreaker.Phase.READY -> R.string.game_ready
                BrickBreaker.Phase.WON -> R.string.game_won
                BrickBreaker.Phase.LOST -> R.string.game_lost
                BrickBreaker.Phase.PLAYING -> null
            }
            message?.let {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(it), style = MaterialTheme.typography.titleMediumEmphasized, textAlign = TextAlign.Center)
                }
            }
        }
    }
}
