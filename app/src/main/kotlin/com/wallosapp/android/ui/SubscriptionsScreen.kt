@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.style.TextDecoration
import com.wallosapp.core.CategoryCost
import com.wallosapp.core.categoryTotals
import com.wallosapp.core.DisplaySettings
import com.wallosapp.core.Display
import com.wallosapp.android.data.Currency
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wallosapp.android.R
import com.wallosapp.android.data.AppSettings
import com.wallosapp.android.data.SubscriptionDetails
import com.wallosapp.core.Filters
import java.time.LocalDate

@Composable
fun SubscriptionsScreen(
    viewModel: AppViewModel,
    settings: AppSettings,
    bottomBar: @Composable () -> Unit,
    onOpen: (Long) -> Unit,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
) {
    val everything by viewModel.subscriptions.collectAsStateWithLifecycle()
    val hideDisabled = Display.HIDE_DISABLED in settings.display
    // What this page lists.
    val subscriptions = if (hideDisabled) everything?.filterNot { it.subscription.inactive } else everything
    val currencies by viewModel.currencies.collectAsStateWithLifecycle()
    val today by viewModel.today.collectAsStateWithLifecycle()
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    val total = subscriptions.orEmpty().filterNot { it.subscription.inactive }.sumOf { it.monthlyInMainCurrency ?: 0.0 }
    val main = currencies.firstOrNull { it.code == settings.mainCurrencyCode }
    val order = SortOrder.entries.firstOrNull { it.name == settings.sort } ?: SortOrder.NEXT_PAYMENT
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var sorting by rememberSaveable { mutableStateOf(false) }
    var filtering by rememberSaveable { mutableStateOf(false) }
    var filters by rememberSaveable(stateSaver = FiltersSaver) { mutableStateOf(Filters()) }
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    // The first category stands for "No category".
    val noCategory = categories.firstOrNull()?.id ?: 0
    if (sorting) {
        SortSheet(order, hideDisabled, onDismiss = { sorting = false }) {
            viewModel.setSort(it.name)
            sorting = false
        }
    }
    if (filtering) {
        FilterSheet(viewModel, subscriptions.orEmpty(), today, filters, { filters = it }, { filtering = false }, hideDisabled = hideDisabled)
    }
    // Held down, a row starts a selection; the top bar then works on all of it.
    var selected by rememberSaveable { mutableStateOf(longArrayOf()) }
    val picked = selected.toSet().intersect(subscriptions.orEmpty().map { it.subscription.id }.toSet())
    val toggle: (Long) -> Unit = { id -> selected = if (id in picked) (picked - id).toLongArray() else (picked + id).toLongArray() }
    BackHandler(enabled = searching) {
        searching = false
        query = ""
    }

    // Declared after the search one, so back ends the selection first.
    BackHandler(enabled = picked.isNotEmpty()) { selected = longArrayOf() }
    val matching = subscriptions?.filter {
        (query.isBlank() || it.subscription.name.contains(query.trim(), ignoreCase = true)) &&
            // A state filter set before they were hidden no longer counts.
            (if (hideDisabled) filters.copy(inactive = null) else filters).matches(it.filterItem(today, noCategory))
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            if (picked.isNotEmpty()) {
                SelectionBar(
                    viewModel, picked,
                    onSelectAll = { selected = matching.orEmpty().map { it.subscription.id }.toLongArray() },
                    onDone = { selected = longArrayOf() },
                )
            } else TabBar(
                scroll,
                actions = {
                    IconButton(onClick = { filtering = true }) {
                        BadgedBox(badge = { if (!filters.isEmpty) Badge() }) {
                            Icon(painterResource(R.drawable.ic_filter), contentDescription = stringResource(R.string.filter))
                        }
                    }
                    IconButton(onClick = {
                        searching = !searching
                        query = ""
                    }) {
                        Icon(
                            painterResource(if (searching) R.drawable.ic_close else R.drawable.ic_search),
                            contentDescription = stringResource(R.string.search),
                        )
                    }
                    IconButton(onClick = { sorting = true }) {
                        Icon(painterResource(R.drawable.ic_sort), contentDescription = stringResource(R.string.sort))
                    }
                    IconButton(onClick = { viewModel.setGridView(!settings.gridView) }) {
                        Icon(
                            painterResource(if (settings.gridView) R.drawable.ic_view_list else R.drawable.ic_grid),
                            contentDescription = stringResource(if (settings.gridView) R.string.list_view else R.string.grid_view),
                        )
                    }
                },
            )
        },
        bottomBar = bottomBar,
        floatingActionButton = {
            if (picked.isEmpty()) AddButton(onClick = onAdd) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.add_subscription))
            }
        },
    ) { padding ->
        val list = matching
        val sync = LocalSync.current
        Refreshable(Modifier.fillMaxSize().padding(padding)) {
        // Scrolls away with the list; the search field stays put above it.
        val monthly = stringResource(R.string.monthly_total, formatMoney(total, main))
        val header: @Composable () -> Unit = {
            Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(monthly, color = MaterialTheme.colorScheme.onSurfaceVariant)
                sync?.state?.problem?.let { SyncProblem(it, sync) }
                FolderCards(folders, subscriptions.orEmpty(), main, currencies, filters.folders) { id ->
                    filters = filters.copy(folders = if (id in filters.folders) filters.folders - id else filters.folders + id)
                }
            }
        }
        // The same, where there is no list for it to be part of.
        val aside = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        Column(Modifier.fillMaxSize()) {
        if (searching) {
            val focus = remember { FocusRequester() }
            Field(query, { query = it }, R.string.search, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).focusRequester(focus))
            LaunchedEffect(Unit) { focus.requestFocus() }
        }
        when {
            list == null -> {
                Box(aside) { header() }
                Box(Modifier.fillMaxSize(), Alignment.Center) { LoadingIndicator() }
            }
            list.isEmpty() && (query.isNotBlank() || !filters.isEmpty) -> Column(aside) {
                header()
                Text(stringResource(R.string.no_matches))
                if (!filters.isEmpty) TextButton(onClick = { filters = Filters() }) { Text(stringResource(R.string.clear_filters)) }
            }
            list.isEmpty() -> {
                Box(aside) { header() }
                Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(stringResource(R.string.no_subscriptions), style = MaterialTheme.typography.headlineSmallEmphasized)
                    Text(stringResource(R.string.no_subscriptions_body), textAlign = TextAlign.Center)
                }
            }
            else -> {
                val totals = if (main == null) emptyMap() else categoryTotals(
                    list.filterNot { it.subscription.inactive }.map { item ->
                        CategoryCost(
                            item.subscription.price, item.subscription.cycle, item.subscription.frequency,
                            item.currency.id, item.currency.rate,
                            item.categories.map { it.id }.ifEmpty { listOf(noCategory) },
                        )
                    },
                    main.id,
                )
                val perMonth = stringResource(R.string.per_month)
                val groups = sections(
                    list, order, noCategory,
                    stringResource(R.string.no_category), stringResource(R.string.nobody),
                    stringResource(R.string.no_payment_method), stringResource(R.string.lifetime_purchases),
                    Display.DISABLED_TO_BOTTOM in settings.display,
                    Display.MONTHLY_PRICE in settings.display,
                ) { id, name ->
                    val total = totals[id]
                    val currency = total?.let { t -> currencies.firstOrNull { it.id == t.currencyId } }
                    if (total == null || currency == null) name
                    else "$name · ${formatMoney(total.amount, currency)} / $perMonth"
                }
                val view = ListView(settings.display, main)
                if (settings.gridView) {
                    SubscriptionGrid(viewModel, view, groups, today, picked, toggle, onOpen, onEdit, header)
                } else {
                    SubscriptionList(viewModel, view, groups, today, picked, toggle, onOpen, onEdit, header)
                }
            }
        }
        }
        }
    }
}

/** How the list is set to show things. */
private class ListView(val display: DisplaySettings, val main: Currency?)

/** The colours of the web app's buttons. */
private object SwipeColors {
    val CLONE = Color(0xFF2DA7F3)
    val DELETE = Color(0xFFF45A40)
    val RENEW = Color(0xFF188823)
    val PAID = Color(0xFF8E56D6)
    val EDIT = Color(0xFFFFBF15)
}

/** Room for the button to scroll clear of the last row. */
private val LIST_PADDING = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 112.dp)

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleSmallEmphasized,
    )
}

@Composable
private fun SubscriptionList(
    viewModel: AppViewModel,
    view: ListView,
    groups: List<Section>,
    today: LocalDate,
    selected: Set<Long>,
    onToggle: (Long) -> Unit,
    onOpen: (Long) -> Unit,
    onEdit: (Long) -> Unit,
    header: @Composable () -> Unit,
) {
    // One row open at a time.
    var openRow by remember { mutableStateOf<Long?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    val state = rememberLazyListState()
    LaunchedEffect(state.isScrollInProgress) { if (state.isScrollInProgress) openRow = null }

    val clone = stringResource(R.string.clone)
    val delete = stringResource(R.string.delete)
    val renew = stringResource(R.string.renew)
    val paid = stringResource(R.string.paid)
    val edit = stringResource(R.string.edit)

    LazyColumn(
        Modifier.fillMaxSize(),
        state = state,
        contentPadding = LIST_PADDING,
        verticalArrangement = Arrangement.spacedBy(CARD_GAP),
    ) {
        item(key = "header") { header() }
        groups.forEach { section ->
            section.title?.let { title -> item(key = "title:$title:${section.items.first().subscription.id}") { SectionTitle(title) } }
            itemsIndexed(section.items, key = { _, it -> it.subscription.id }) { index, item ->
                val subscription = item.subscription
                val id = subscription.id
                // The web app's swipe buttons, in its order.
                val actions = buildList {
                    add(SwipeAction(clone, R.drawable.ic_copy, SwipeColors.CLONE, Color.White) { viewModel.clone(id) })
                    add(SwipeAction(delete, R.drawable.ic_delete, SwipeColors.DELETE, Color.White) { deleting = id })
                    if (!subscription.autoRenew && subscription.cycle.recurring) {
                        add(SwipeAction(renew, R.drawable.ic_renew, SwipeColors.RENEW, Color.White) { viewModel.renew(id) })
                    }
                    if (subscription.cycle.recurring && !subscription.inactive && !item.isPaid(today)) {
                        add(SwipeAction(paid, R.drawable.ic_check, SwipeColors.PAID, Color.White) { viewModel.setPaid(id, true) })
                    }
                    add(SwipeAction(edit, R.drawable.ic_edit, SwipeColors.EDIT, Color.White) { onEdit(id) })
                }
                val row: @Composable () -> Unit = {
                    SubscriptionRow(
                        item, today, index, section.items.size,
                        onClick = {
                            when {
                                selected.isNotEmpty() -> onToggle(id)
                                openRow == null -> onOpen(id)
                                else -> openRow = null
                            }
                        },
                        onLongClick = {
                            openRow = null
                            onToggle(id)
                        },
                        selected = id in selected,
                        price = shownPrice(item, view.display, view.main),
                        progress = shownProgress(item, view.display, today),
                    )
                }
                // No swiping while several are being picked.
                if (selected.isEmpty()) {
                    SwipeRow(
                        openRow == id, { openRow = if (it) id else openRow.takeIf { row -> row != id } }, actions,
                        shape = MaterialTheme.shapes.large, content = row,
                    )
                } else {
                    row()
                }
            }
        }
    }

    DeleteDialog(viewModel, groups, deleting) { deleting = null }
}

@Composable
private fun DeleteDialog(viewModel: AppViewModel, groups: List<Section>, id: Long?, onDismiss: () -> Unit) {
    val item = groups.flatMap { it.items }.firstOrNull { it.subscription.id == id } ?: return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.delete_confirm, item.subscription.name)) },
        text = { Text(stringResource(R.string.delete_confirm_body)) },
        confirmButton = {
            ConfirmButton(R.string.delete, destructive = true) {
                viewModel.delete(item.subscription.id)
                onDismiss()
            }
        },
        dismissButton = { CancelButton(onDismiss) },
    )
}

@Composable
private fun SubscriptionGrid(
    viewModel: AppViewModel,
    view: ListView,
    groups: List<Section>,
    today: LocalDate,
    selected: Set<Long>,
    onToggle: (Long) -> Unit,
    onOpen: (Long) -> Unit,
    onEdit: (Long) -> Unit,
    header: @Composable () -> Unit,
) {
    // One card turned at a time.
    var flipped by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleting by rememberSaveable { mutableStateOf<Long?>(null) }
    BackHandler(enabled = flipped != null) { flipped = null }
    val edit = stringResource(R.string.edit)
    val clone = stringResource(R.string.clone)
    val renew = stringResource(R.string.renew)
    val delete = stringResource(R.string.delete)

    LazyVerticalGrid(
        GridCells.Adaptive(150.dp),
        Modifier.fillMaxSize(),
        contentPadding = LIST_PADDING,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "header", span = { GridItemSpan(maxLineSpan) }) { header() }
        groups.forEach { section ->
            section.title?.let { title ->
                item(key = "title:$title:${section.items.first().subscription.id}", span = { GridItemSpan(maxLineSpan) }) {
                    SectionTitle(title)
                }
            }
            items(section.items, key = { it.subscription.id }) { item ->
                val id = item.subscription.id
                // The back of the web card, in its order.
                val actions = buildList {
                    add(CardAction(edit, R.drawable.ic_edit) { onEdit(id) })
                    add(CardAction(clone, R.drawable.ic_copy) { viewModel.clone(id) })
                    if (!item.subscription.autoRenew && item.subscription.cycle.recurring) {
                        add(CardAction(renew, R.drawable.ic_renew) { viewModel.renew(id) })
                    }
                    add(CardAction(delete, R.drawable.ic_delete, destructive = true) { deleting = id })
                }
                FlipCard(
                    flipped = flipped == id && selected.isEmpty(),
                    title = item.subscription.name,
                    actions = actions,
                    onClose = { flipped = null },
                ) {
                    SubscriptionCard(
                        item, today, id in selected,
                        price = shownPrice(item, view.display, view.main),
                        progress = shownProgress(item, view.display, today),
                        onClick = {
                            flipped = null
                            if (selected.isEmpty()) onOpen(id) else onToggle(id)
                        },
                        onLongClick = {
                            flipped = null
                            onToggle(id)
                        },
                        onActions = { flipped = id }.takeIf { selected.isEmpty() },
                    )
                }
            }
        }
    }

    DeleteDialog(viewModel, groups, deleting) { deleting = null }
}

@Composable
private fun SubscriptionCard(
    item: SubscriptionDetails,
    today: LocalDate,
    selected: Boolean,
    price: ShownPrice,
    progress: Float?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onActions: (() -> Unit)?,
) {
    val subscription = item.subscription
    val colors = MaterialTheme.colorScheme
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = if (selected) colors.secondaryContainer else colors.surfaceContainer),
        modifier = Modifier
            .alpha(if (subscription.inactive) 0.6f else 1f)
            .clip(MaterialTheme.shapes.large)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .progressBar(progress, colors.primary)
            .semantics { this.selected = selected },
    ) {
        Box {
            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                // Room on the right for the menu button.
                BoxWithConstraints(Modifier.fillMaxWidth().padding(end = 30.dp)) {
                    SubscriptionLogo(subscription, width = maxWidth, height = 60.dp)
                }
                Text(
                    subscription.name, Modifier.padding(top = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                )
                Text(
                    price.text, maxLines = 1, style = MaterialTheme.typography.headlineSmallEmphasized,
                    textDecoration = if (subscription.inactive) TextDecoration.LineThrough else null,
                )
                price.original?.let { Text("($it)", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant) }
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        CardLine(
                            if (subscription.autoRenew) R.drawable.ic_renew else R.drawable.ic_manual,
                            stringResource(if (subscription.autoRenew) R.string.auto_renew else R.string.manual_renewal),
                            scheduleName(subscription.cycle, subscription.frequency),
                        )
                        val late = !subscription.inactive && subscription.cycle.recurring && !item.isPaid(today) &&
                            subscription.nextPayment.isBefore(today)
                        CardLine(
                            R.drawable.ic_calendar, null,
                            if (item.isPaid(today)) stringResource(R.string.paid) else shortDate(subscription.nextPayment, today),
                            if (late) colors.error else colors.onSurfaceVariant,
                        )
                    }
                    item.paymentMethod?.icon?.let {
                        SubscriptionIcon(item.paymentMethod.name, it, Modifier.width(36.dp).height(26.dp), 36.dp)
                    }
                }
            }
            onActions?.let {
                IconButton(onClick = it, modifier = Modifier.align(Alignment.TopEnd)) {
                    Icon(painterResource(R.drawable.ic_more), contentDescription = stringResource(R.string.more_actions))
                }
            }
        }
    }
}

/** An icon and a short fact on a grid card. */
@Composable
private fun CardLine(icon: Int, description: String?, text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(painterResource(icon), contentDescription = description, Modifier.size(14.dp), tint = color)
        Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = color)
    }
}

@Composable
private fun subscriptionStatus(item: SubscriptionDetails, today: LocalDate): String = when {
    item.subscription.inactive -> stringResource(R.string.inactive)
    item.isPaid(today) -> stringResource(R.string.paid)
    !item.subscription.cycle.recurring -> formatDate(item.subscription.nextPayment)
    else -> dueText(item.subscription.nextPayment, today)
}

/** The subscription open beside the list on a wide screen, if any. */
val LocalCurrentSubscription = compositionLocalOf<Long?> { null }

@Composable
fun SubscriptionRow(
    item: SubscriptionDetails,
    today: LocalDate,
    index: Int,
    count: Int,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    selected: Boolean = false,
    price: ShownPrice = ShownPrice(formatMoney(item.subscription.price, item.currency)),
    progress: Float? = null,
) {
    val subscription = item.subscription
    val status = subscriptionStatus(item, today)
    val current = LocalCurrentSubscription.current == subscription.id
    SegmentedListItem(
        onClick = onClick,
        onLongClick = onLongClick,
        shapes = segment(index, count),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        colors = if (selected || current) {
            ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
        } else {
            segmentColors()
        },
        modifier = Modifier
            .alpha(if (subscription.inactive) 0.6f else 1f)
            .progressBar(progress, MaterialTheme.colorScheme.primary)
            .semantics { this.selected = selected },
        leadingContent = {
            if (selected) {
                Box(Modifier.size(44.dp), Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = null)
                }
            } else {
                SubscriptionIcon(subscription)
            }
        },
        supportingContent = { Text("$status · ${scheduleName(subscription.cycle, subscription.frequency)}") },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                Text(price.text, style = MaterialTheme.typography.titleMediumEmphasized)
                price.original?.let { Text("($it)", style = MaterialTheme.typography.bodySmall) }
                // How it is paid, under what it costs.
                item.paymentMethod?.let { method ->
                    method.icon?.let {
                        SubscriptionIcon(method.name, it, Modifier.padding(top = 4.dp).width(36.dp).height(26.dp), 36.dp, Alignment.CenterEnd)
                    }
                }
            }
        },
    ) {
        Text(subscription.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
