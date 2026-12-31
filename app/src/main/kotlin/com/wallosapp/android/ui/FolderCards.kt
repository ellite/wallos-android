package com.wallosapp.android.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wallosapp.android.R
import com.wallosapp.android.data.Currency
import com.wallosapp.android.data.Folder
import com.wallosapp.android.data.SubscriptionDetails
import com.wallosapp.core.CategoryCost
import com.wallosapp.core.categoryTotals

/** The web app's narrowest folder card on a phone. */
private val CARD_WIDTH = 140.dp

/**
 * The folders above the list, as in the web app. A tap filters the list by that
 * folder; the figures are of everything in it, whatever else is filtered.
 */
@Composable
fun FolderCards(
    folders: List<Folder>,
    subscriptions: List<SubscriptionDetails>,
    currency: Currency?,
    /** To name a total that stays in another currency. */
    currencies: List<Currency>,
    selected: Set<Long>,
    onToggle: (Long) -> Unit,
) {
    if (folders.isEmpty()) return
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = (maxWidth / CARD_WIDTH).toInt().coerceAtLeast(2)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            folders.chunked(columns).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { folder ->
                        val inside = subscriptions.filter { it.subscription.folderId == folder.id }
                        // A folder is totalled by the same rules as a category.
                        val running = inside.filterNot { it.subscription.inactive }.map { item ->
                            CategoryCost(
                                item.subscription.price, item.subscription.cycle, item.subscription.frequency,
                                item.currency.id, item.currency.rate, listOf(folder.id),
                            )
                        }
                        val total = if (currency == null) null else categoryTotals(running, currency.id)[folder.id]
                        // Nothing recurring in it costs nothing; mixed currencies without a rate say nothing.
                        val monthly = when {
                            running.none { it.cycle.recurring } -> formatMoney(0.0, currency)
                            total == null -> null
                            else -> formatMoney(total.amount, currencies.firstOrNull { it.id == total.currencyId })
                        }
                        FolderCard(
                            folder, inside.size, monthly, folder.id in selected,
                            { onToggle(folder.id) }, Modifier.weight(1f),
                        )
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun FolderCard(
    folder: Folder,
    count: Int,
    monthly: String?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val color = folderColor(folder.color)
    val surface = MaterialTheme.colorScheme.surfaceContainer
    Column(modifier) {
        // The tab that makes it look like a folder.
        Box(
            Modifier
                .fillMaxWidth(0.45f)
                .height(10.dp)
                .background(lerp(surface, color, 0.45f), RoundedCornerShape(topStart = 8.dp, topEnd = 12.dp)),
        )
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(topStart = 0.dp, topEnd = 14.dp, bottomEnd = 14.dp, bottomStart = 14.dp),
            color = lerp(surface, color, if (selected) 0.32f else 0.14f),
            border = if (selected) BorderStroke(1.5.dp, color) else null,
            modifier = Modifier.fillMaxWidth().semantics { this.selected = selected },
        ) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        folder.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmallEmphasized,
                    )
                    if (selected) {
                        Icon(painterResource(R.drawable.ic_check), contentDescription = null, Modifier.size(18.dp), tint = color)
                    }
                }
                Text(
                    pluralStringResource(R.plurals.folder_count, count, count), maxLines = 1,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    // Left blank rather than dropped, so the cards in a row stay level.
                    monthly?.let { stringResource(R.string.folder_monthly, it) }.orEmpty(), Modifier.padding(top = 4.dp), maxLines = 1,
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}
