package com.wallosapp.android.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wallosapp.android.R
import com.wallosapp.android.data.Currency
import com.wallosapp.android.data.SubscriptionDetails
import com.wallosapp.core.DisplaySettings
import java.time.LocalDate

/* The web app's dashboard: rows of near-square tiles that scroll sideways. */

private val TILE_WIDTH = 156.dp

/** Lets a row run to the screen's edges although its page is padded. */
private fun Modifier.bleed(edge: Dp) = layout { measurable, constraints ->
    val extra = edge.roundToPx() * 2
    val placeable = measurable.measure(constraints.copy(minWidth = constraints.maxWidth + extra, maxWidth = constraints.maxWidth + extra))
    layout(constraints.maxWidth, placeable.height) { placeable.place(-extra / 2, 0) }
}

@Composable
fun TileRow(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .bleed(16.dp)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            // All as tall as the tallest, which large text can stretch.
            .height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
private fun Tile(height: Dp, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val modifier = Modifier.width(TILE_WIDTH).fillMaxHeight().heightIn(min = height)
    val shape = MaterialTheme.shapes.large
    val color = MaterialTheme.colorScheme.surfaceContainer
    if (onClick == null) {
        Surface(modifier, shape = shape, color = color, content = content)
    } else {
        Surface(onClick, modifier, shape = shape, color = color, content = content)
    }
}

@Composable
fun FigureTile(label: Int, value: String, error: Boolean = false) {
    Tile(116.dp) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Text(
                stringResource(label), maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
            )
            val color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            val style = MaterialTheme.typography.headlineSmallEmphasized.copy(color = color)
            // Long amounts get smaller rather than cut off.
            BasicText(
                value, Modifier.fillMaxWidth().padding(top = 8.dp), style = style, maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = style.fontSize),
            )
        }
    }
}

/** A name and its number on one line, for a list on a [Panel]. */
@Composable
fun FigureLine(label: Int, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(label), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(value, style = MaterialTheme.typography.titleLargeEmphasized)
    }
}

/** The logo, or the name without one, over the date and the price. */
@Composable
private fun PaymentTile(item: SubscriptionDetails, price: ShownPrice, today: LocalDate, overdue: Boolean, onClick: () -> Unit) {
    val subscription = item.subscription
    Tile(148.dp, onClick) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
            if (subscription.logo == null) {
                Text(
                    subscription.name, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
            } else {
                SubscriptionLogo(subscription, width = 124.dp, height = 48.dp)
            }
            Column(Modifier.padding(top = 12.dp)) {
                Text(
                    shortDate(subscription.nextPayment, today), style = MaterialTheme.typography.bodyLarge,
                    color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(price.text, maxLines = 1, style = MaterialTheme.typography.titleLargeEmphasized)
                price.original?.let {
                    Text(it, maxLines = 1, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun Payments(
    items: List<SubscriptionDetails>, display: DisplaySettings, main: Currency?, today: LocalDate,
    onOpen: (Long) -> Unit, overdue: Boolean = false,
) {
    TileRow {
        items.forEach { PaymentTile(it, dashboardPrice(it, display, main), today, overdue) { onOpen(it.subscription.id) } }
    }
}

/** Cost, budget, and how the one sits in the other, as the web app lists them. */
@Composable
fun BudgetTiles(costLabel: Int, cost: Double, budget: Double?, currency: Currency?) {
    FigureTile(costLabel, formatMoney(cost, currency))
    if (budget == null) return
    FigureTile(R.string.budget, formatMoney(budget, currency))
    // Never past 100, as on the web; what is beyond it has its own tile.
    FigureTile(R.string.budget_used, "${(cost / budget * 100).coerceIn(0.0, 100.0).toInt()}%")
    FigureTile(R.string.budget_remaining, formatMoney((budget - cost).coerceAtLeast(0.0), currency))
    if (cost > budget) FigureTile(R.string.over_budget, formatMoney(cost - budget, currency), error = true)
}
