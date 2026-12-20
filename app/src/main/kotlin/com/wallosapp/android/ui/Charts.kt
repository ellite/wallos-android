@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.wallosapp.android.R

/*
 * Single-series charts: one colour, the title names it, and a tap reads a value.
 * Screen readers get every value as text.
 */

class ChartPoint(val label: String, val value: Double, val text: String)

@Composable
fun BarChart(title: String, points: List<ChartPoint>, reference: Double? = null, note: String? = null) {
    if (points.isEmpty()) return
    // Starts on the tallest.
    var selected by remember(points.size) { mutableIntStateOf(points.indices.maxByOrNull { points[it].value } ?: 0) }
    val bar = MaterialTheme.colorScheme.primary
    val faded = bar.copy(alpha = 0.45f)
    val axis = MaterialTheme.colorScheme.outlineVariant
    val mark = MaterialTheme.colorScheme.onSurfaceVariant
    ChartCard(title, points, selected.coerceIn(points.indices), note) {
        Canvas(
            it.pointerInput(points.size) {
                detectTapGestures { tap -> selected = (tap.x / (size.width.toFloat() / points.size)).toInt().coerceIn(points.indices) }
            },
        ) {
            val top = maxOf(points.maxOf { point -> point.value }, reference ?: 0.0).takeIf { max -> max > 0 } ?: 1.0
            val slot = size.width / points.size
            val width = minOf(24.dp.toPx(), slot - 2.dp.toPx())
            val radius = CornerRadius(minOf(4.dp.toPx(), width / 2))
            points.forEachIndexed { index, point ->
                val height = (point.value / top * size.height).toFloat()
                if (height <= 0f) return@forEachIndexed
                val left = slot * index + (slot - width) / 2
                // Rounded at the data end, square on the baseline.
                val shape = Path().apply {
                    addRoundRect(RoundRect(Rect(Offset(left, size.height - height), Size(width, height)), topLeft = radius, topRight = radius))
                }
                drawPath(shape, if (index == selected) bar else faded)
            }
            drawLine(axis, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            reference?.let { value ->
                val y = size.height - (value / top * size.height).toFloat()
                drawLine(mark, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)))
            }
        }
    }
}

@Composable
fun LineChart(title: String, points: List<ChartPoint>) {
    if (points.size < 2) return
    // Starts on the latest.
    var selected by remember(points.size) { mutableIntStateOf(points.lastIndex) }
    val line = MaterialTheme.colorScheme.primary
    val axis = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surfaceContainer
    ChartCard(title, points, selected.coerceIn(points.indices), null) {
        Canvas(
            it.pointerInput(points.size) {
                detectTapGestures { tap ->
                    selected = Math.round(tap.x / size.width * points.lastIndex).coerceIn(points.indices)
                }
            },
        ) {
            val inset = 5.dp.toPx()
            // From zero, so the rise and fall are not exaggerated.
            val top = points.maxOf { point -> point.value }.takeIf { max -> max > 0 } ?: 1.0
            fun at(index: Int) = Offset(
                inset + (size.width - 2 * inset) * index / points.lastIndex,
                inset + (size.height - 2 * inset) * (1 - (points[index].value / top).toFloat()),
            )
            drawLine(axis, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            val path = Path().apply {
                moveTo(at(0).x, at(0).y)
                for (index in 1..points.lastIndex) lineTo(at(index).x, at(index).y)
            }
            drawPath(path, line, style = Stroke(2.dp.toPx()))
            val chosen = selected.coerceIn(points.indices)
            drawLine(axis, Offset(at(chosen).x, 0f), Offset(at(chosen).x, size.height), 1.dp.toPx())
            drawCircle(surface, 6.dp.toPx(), at(chosen))
            drawCircle(line, 4.dp.toPx(), at(chosen))
        }
    }
}

@Composable
private fun ChartCard(title: String, points: List<ChartPoint>, selected: Int, note: String?, chart: @Composable (Modifier) -> Unit) {
    val spoken = points.joinToString("; ") { "${it.label}: ${it.text}" }
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmallEmphasized)
            Text(
                stringResource(R.string.chart_value, points[selected].label, points[selected].text),
                style = MaterialTheme.typography.bodyMedium,
            )
            chart(Modifier.fillMaxWidth().height(140.dp).semantics { contentDescription = spoken })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val ends = MaterialTheme.typography.labelSmall
                Text(points.first().label, style = ends, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(points.last().label, style = ends, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}
