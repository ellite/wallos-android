@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wallosapp.android.R

/** What a new account sees where its subscriptions would be: a way to start. */
@Composable
fun FirstSubscription(onAdd: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SavingsIllustration()
        Text(
            stringResource(R.string.empty_title),
            Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.headlineMediumEmphasized,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.empty_body),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onAdd, modifier = Modifier.padding(top = 8.dp), shapes = ButtonDefaults.shapes()) {
            Icon(painterResource(R.drawable.ic_add), null, Modifier.size(ButtonDefaults.IconSize))
            Text(stringResource(R.string.add_first_subscription), Modifier.padding(start = ButtonDefaults.IconSpacing))
        }
    }
}

/** Three subscription cards fanned out under a coin, in the theme's colours. */
@Composable
private fun SavingsIllustration() {
    val colors = MaterialTheme.colorScheme
    val back = colors.surfaceContainerHighest
    val middle = colors.primaryContainer
    val front = colors.primary
    val page = colors.background
    val coin = colors.tertiary
    val onCoin = colors.onTertiary
    Canvas(Modifier.fillMaxWidth().height(180.dp)) {
        val card = Size(size.height * 0.95f, size.height * 0.58f)
        val centre = Offset(size.width / 2, size.height * 0.56f)
        val corner = CornerRadius(card.height * 0.22f)
        fun draw(angle: Float, shift: Float, color: androidx.compose.ui.graphics.Color, ink: androidx.compose.ui.graphics.Color) {
            rotate(angle, centre) {
                val top = Offset(centre.x - card.width / 2, centre.y - card.height / 2 + shift)
                drawRoundRect(color, top, card, corner)
                // A logo square and two lines of text, like a row in the list.
                val unit = card.height * 0.2f
                drawRoundRect(ink.copy(alpha = 0.3f), top + Offset(unit, unit), Size(unit * 1.8f, unit * 1.8f), CornerRadius(unit * 0.5f))
                drawRoundRect(ink.copy(alpha = 0.3f), top + Offset(unit * 3.2f, unit * 1.1f), Size(card.width * 0.38f, unit * 0.7f), CornerRadius(unit * 0.35f))
                drawRoundRect(ink.copy(alpha = 0.2f), top + Offset(unit * 3.2f, unit * 2.1f), Size(card.width * 0.24f, unit * 0.6f), CornerRadius(unit * 0.3f))
            }
        }
        draw(-10f, 0f, back, colors.onSurface)
        draw(7f, 8f, middle, colors.onPrimaryContainer)
        draw(-1.5f, 18f, front, colors.onPrimary)
        // The coin that is saved, with a tick drawn in it.
        val radius = size.height * 0.2f
        val at = Offset(centre.x + card.width * 0.34f, centre.y - card.height * 0.42f)
        // A ring in the page colour keeps the coin apart from the card, whatever the theme.
        drawCircle(page, radius * 1.18f, at)
        drawCircle(coin, radius, at)
        val stroke = radius * 0.16f
        val tick = androidx.compose.ui.graphics.Path().apply {
            moveTo(at.x - radius * 0.4f, at.y + radius * 0.02f)
            lineTo(at.x - radius * 0.1f, at.y + radius * 0.32f)
            lineTo(at.x + radius * 0.42f, at.y - radius * 0.3f)
        }
        drawPath(
            tick, onCoin,
            style = androidx.compose.ui.graphics.drawscope.Stroke(
                stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round,
            ),
        )
    }
}
