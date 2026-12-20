@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import androidx.compose.foundation.layout.height
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wallosapp.android.R
import com.wallosapp.android.data.Currency
import com.wallosapp.android.data.SyncState

@Composable
fun HeaderLogo() = WallosLogo(30.dp, Modifier.padding(start = 4.dp, end = 8.dp))

/**
 * The top of every tab: the logo and the page's buttons. Tabs have no title; the
 * bottom bar shows which one is open.
 */
@Composable
fun TabBar(scroll: TopAppBarScrollBehavior, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(colors = barColors(), title = { HeaderLogo() }, actions = actions, scrollBehavior = scroll)
}

/** A tab: one scrolling column. */
@Composable
fun TabPage(
    bottomBar: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    centered: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = { TabBar(scroll, actions) },
        bottomBar = bottomBar,
    ) { padding ->
        Refreshable(Modifier.fillMaxSize().padding(padding)) {
            val sync = LocalSync.current
            BoxWithConstraints {
                // Scrolling gives the column unlimited height, so the page's own height is the floor for centring.
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = maxHeight).padding(16.dp),
                    verticalArrangement = if (centered) Arrangement.spacedBy(12.dp, Alignment.CenterVertically) else Arrangement.spacedBy(12.dp),
                ) {
                    sync?.state?.problem?.let { SyncProblem(it, sync) }
                    content()
                }
            }
        }
    }
}

/** [signIn] opens the connection again, for when the server turns the app away. */
class Sync(val state: SyncState, val refresh: () -> Unit, val signIn: () -> Unit)

/** Null in standalone mode. */
val LocalSync = compositionLocalOf<Sync?> { null }

/** Pull down to fetch from the server; plain content in standalone mode. */
@Composable
fun Refreshable(modifier: Modifier, content: @Composable () -> Unit) {
    val sync = LocalSync.current
    if (sync == null) {
        Box(modifier) { content() }
    } else {
        PullToRefreshBox(isRefreshing = sync.state.running, onRefresh = sync.refresh, modifier = modifier) { content() }
    }
}

@Composable
fun SectionTitle(title: Int) {
    Text(stringResource(title), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.headlineSmallEmphasized)
}

/** One surface for things that belong together. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(content = content)
    }
}

/** A number and what it is, to go in [Figures]. */
@Composable
fun Figure(label: Int, value: String, modifier: Modifier = Modifier, detail: String? = null) {
    Column(modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(
            stringResource(label), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = MaterialTheme.typography.headlineSmallEmphasized, maxLines = 1)
        detail?.let {
            Text(
                it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Figures on one panel, two to a row. With an odd number the first has a row to itself, so none is left half empty. */
@Composable
fun Figures(vararg figures: @Composable (Modifier) -> Unit) {
    val all = figures.toList()
    val lead = all.size % 2
    val rows = all.take(lead).map { listOf(it) } + all.drop(lead).chunked(2)
    Panel {
        rows.forEachIndexed { index, row ->
            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Row { row.forEach { it(Modifier.weight(1f)) } }
        }
    }
}

/** How much of the monthly budget the monthly cost uses. */
@Composable
fun BudgetCard(budget: Double, monthly: Double, currency: Currency?) {
    val used = (monthly / budget * 100).toInt()
    val over = monthly - budget
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.budget_of, formatMoney(monthly, currency), formatMoney(budget, currency)),
                style = MaterialTheme.typography.titleMedium,
            )
            LinearProgressIndicator(
                progress = { (monthly / budget).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(8.dp),
                drawStopIndicator = {},
                color = if (over > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            )
            Text(
                if (over > 0) {
                    stringResource(R.string.budget_over, used, formatMoney(over, currency))
                } else {
                    stringResource(R.string.budget_left, used, formatMoney(-over, currency))
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (over > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A group of segmented rows. */
@Composable
fun Group(content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(CARD_GAP), content = content)
}
