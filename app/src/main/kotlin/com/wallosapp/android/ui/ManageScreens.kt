@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import kotlinx.coroutines.launch
import com.wallosapp.core.Usage
import com.wallosapp.core.ServerException
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.produceState
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wallosapp.android.R
import java.time.LocalDate
import com.wallosapp.core.RateProvider
import com.wallosapp.android.data.AppSettings
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.Alignment
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import com.wallosapp.android.data.Category
import com.wallosapp.android.data.Currency
import com.wallosapp.android.data.Folder
import com.wallosapp.android.data.Member
import com.wallosapp.android.data.PaymentMethod

private const val CLOSED = -1L
private const val NEW = 0L

fun parseAmount(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }

fun plainNumber(value: Double): String = value.toBigDecimal().stripTrailingZeros().toPlainString()

/** One text value, with an optional delete. */
@Composable
fun InputDialog(
    title: String,
    label: Int,
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    help: Int? = null,
    number: Boolean = false,
    valid: (String) -> Boolean = { it.isNotBlank() },
    onDelete: (() -> Unit)? = null,
    /** More controls, given what is typed so far. */
    extra: @Composable (String) -> Unit = {},
) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(
                    text, { text = it }, label, Modifier.fillMaxWidth(),
                    container = MaterialTheme.colorScheme.surfaceContainerHighest,
                    keyboardOptions = if (number) {
                        KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    } else {
                        KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                    },
                )
                extra(text)
                help?.let { Text(stringResource(it)) }
            }
        },
        // One row, as on the web: delete at the start, away from cancel and save.
        confirmButton = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                onDelete?.let {
                    TextButton(onClick = it, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                        Text(stringResource(R.string.delete))
                    }
                }
                Spacer(Modifier.weight(1f))
                CancelButton(onDismiss)
                Spacer(Modifier.width(8.dp))
                ConfirmButton(R.string.save, enabled = valid(text)) { onSave(text.trim()) }
            }
        },
    )
}

/** A settings list with a title, a hint and an optional add button. */
@Composable
private fun <T> ManagePage(
    title: Int,
    hint: Int?,
    items: List<T>,
    key: (T) -> Long,
    onBack: () -> Unit,
    onAdd: (() -> Unit)?,
    header: (@Composable () -> Unit)? = null,
    /** Set where rows can be dragged into another order; each then gets its grip. */
    onReorder: (suspend (List<T>) -> Boolean)? = null,
    row: @Composable (T, Int, (@Composable () -> Unit)?) -> Unit,
) {
    val list = rememberLazyListState()
    val reorder = rememberReorder(items, key, list, listOfNotNull(hint, header).size) { onReorder?.invoke(it) ?: true }
    Scaffold(
        topBar = { TopAppBar(colors = barColors(), title = { Text(stringResource(title)) }, navigationIcon = { BackButton(onBack) }) },
        floatingActionButton = {
            onAdd?.let {
                AddButton(onClick = it) {
                    Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.add))
                }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(CARD_GAP),
        ) {
            hint?.let { item { Text(stringResource(it), Modifier.padding(bottom = 12.dp)) } }
            header?.let { item { it() } }
            itemsIndexed(reorder.items, key = { _, it -> key(it) }) { index, item ->
                val id = key(item)
                val lifted = reorder.dragged == id
                // The dragged row follows the finger; the others slide out of its way.
                Box(
                    if (lifted) Modifier.zIndex(1f).graphicsLayer { translationY = reorder.offset } else Modifier.animateItem(),
                ) {
                    row(item, index, onReorder?.let { { DragHandle(reorder, id) } })
                }
            }
        }
    }
}

@Composable
fun CategoriesScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val used by viewModel.usedCategoryIds.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableLongStateOf(CLOSED) }
    // The first one is "No category".
    val shown = categories.drop(1)

    ManagePage(
        R.string.categories, R.string.categories_hint, shown, { it.id }, onBack, { editing = NEW },
        onReorder = viewModel::orderCategories,
        header = { TranslateCategories(viewModel) },
    ) { category, index, handle ->
        SegmentedListItem(onClick = { editing = category.id }, shapes = segment(index, shown.size), colors = segmentColors(), leadingContent = handle) {
            Text(category.name)
        }
    }

    val category = shown.firstOrNull { it.id == editing }
    if (editing == NEW || category != null) {
        InputDialog(
            title = category?.name ?: stringResource(R.string.new_category),
            label = R.string.name,
            initial = category?.name.orEmpty(),
            onDismiss = { editing = CLOSED },
            onSave = {
                viewModel.saveCategory(category?.copy(name = it) ?: Category(name = it, sortOrder = 0))
                editing = CLOSED
            },
            onDelete = category?.takeIf { it.id !in used }?.let {
                {
                    viewModel.deleteCategory(it)
                    editing = CLOSED
                }
            },
        )
    }
}

/** As on the web: there once an AI provider is set up and the account is not in English. */
@Composable
private fun TranslateCategories(viewModel: AppViewModel) {
    if (LocalSync.current == null) return
    val offered by produceState(false) { value = viewModel.canTranslateCategories() }
    if (!offered) return
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<ServerException?>(null) }
    val scope = rememberCoroutineScope()
    if (busy) {
        LoadingIndicator()
    } else {
        FilledTonalButton(
            onClick = {
                busy = true
                scope.launch {
                    try {
                        viewModel.translateCategories()
                    } catch (error: ServerException) {
                        problem = error
                    }
                    busy = false
                }
            },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.padding(bottom = 12.dp),
        ) { Text(stringResource(R.string.translate_categories)) }
    }
    problem?.let { FailureDialog(it) { problem = null } }
}

@Composable
fun PaymentMethodsScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    val methods by viewModel.paymentMethods.collectAsStateWithLifecycle()
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val used = subscriptions.orEmpty().mapNotNull { it.subscription.paymentMethodId }.toSet()
    var editing by rememberSaveable { mutableLongStateOf(CLOSED) }

    ManagePage(
        R.string.payment_methods, R.string.payment_methods_hint, methods, { it.id }, onBack, { editing = NEW },
        onReorder = viewModel::orderPaymentMethods,
    ) { method, index, handle ->
        SegmentedListItem(
            onClick = { editing = method.id },
            shapes = segment(index, methods.size),
            colors = segmentColors(),
            leadingContent = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    handle?.invoke()
                    SubscriptionIcon(method.name, method.icon, size = 40.dp)
                }
            },
            trailingContent = {
                Switch(
                    checked = method.enabled,
                    onCheckedChange = { viewModel.savePaymentMethod(method.copy(enabled = it)) },
                    enabled = method.id !in used,
                )
            },
        ) { Text(method.name) }
    }

    val method = methods.firstOrNull { it.id == editing }
    if (editing == NEW || method != null) {
        var icon by rememberSaveable(editing) { mutableStateOf(method?.icon) }
        InputDialog(
            title = method?.name ?: stringResource(R.string.new_payment_method),
            label = R.string.name,
            initial = method?.name.orEmpty(),
            onDismiss = { editing = CLOSED },
            onSave = {
                viewModel.savePaymentMethod(
                    method?.copy(name = it, icon = icon) ?: PaymentMethod(name = it, sortOrder = 0, icon = icon),
                )
                editing = CLOSED
            },
            onDelete = method?.takeIf { it.id !in used }?.let {
                {
                    viewModel.deletePaymentMethod(it)
                    editing = CLOSED
                }
            },
            extra = { typed ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    // A server cannot take an icon away, only replace it.
                    LogoField(viewModel, typed.trim(), icon, removable = LocalSync.current == null) { icon = it }
                    Text(stringResource(R.string.icon))
                }
            },
        )
    }
}

@Composable
fun HouseholdScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    val members by viewModel.members.collectAsStateWithLifecycle()
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val used = subscriptions.orEmpty().flatMap { it.payers }.map { it.id }.toSet()
    var editing by rememberSaveable { mutableLongStateOf(CLOSED) }

    ManagePage(R.string.household, R.string.household_hint, members, { it.id }, onBack, { editing = NEW }) { member, index, _ ->
        SegmentedListItem(
            onClick = { editing = member.id },
            shapes = segment(index, members.size),
            colors = segmentColors(),
            supportingContent = member.email.takeIf { it.isNotBlank() }?.let { { Text(it) } },
        ) { Text(member.name) }
    }

    val member = members.firstOrNull { it.id == editing }
    if (editing == NEW || member != null) {
        InputDialog(
            title = member?.name ?: stringResource(R.string.new_member),
            label = R.string.name,
            initial = member?.name.orEmpty(),
            onDismiss = { editing = CLOSED },
            onSave = {
                viewModel.saveMember(member?.copy(name = it) ?: Member(name = it))
                editing = CLOSED
            },
            onDelete = member?.takeIf { it.id !in used }?.let {
                {
                    viewModel.deleteMember(it)
                    editing = CLOSED
                }
            },
        )
    }
}

/** The web app's default folder colour first. */
private val FOLDER_COLORS = listOf("#657ff1", "#e0574f", "#f29b38", "#f2c94c", "#4caf7d", "#3bb3c3", "#9b6dd6", "#8a8f98")

fun folderColor(hex: String): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color.Gray)

@Composable
fun FoldersScreen(viewModel: AppViewModel, onBack: () -> Unit) {
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableLongStateOf(CLOSED) }

    ManagePage(
        R.string.folders, R.string.folders_hint, folders, { it.id }, onBack, { editing = NEW },
        onReorder = viewModel::orderFolders,
    ) { folder, index, handle ->
        SegmentedListItem(
            onClick = { editing = folder.id },
            shapes = segment(index, folders.size),
            colors = segmentColors(),
            leadingContent = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    handle?.invoke()
                    Box(Modifier.size(20.dp).background(folderColor(folder.color), CircleShape))
                }
            },
        ) { Text(folder.name) }
    }

    val folder = folders.firstOrNull { it.id == editing }
    if (editing == NEW || folder != null) {
        var color by rememberSaveable(editing) { mutableStateOf(folder?.color ?: FOLDER_COLORS.first()) }
        InputDialog(
            title = folder?.name ?: stringResource(R.string.new_folder),
            label = R.string.name,
            initial = folder?.name.orEmpty(),
            onDismiss = { editing = CLOSED },
            onSave = {
                viewModel.saveFolder(folder?.copy(name = it, color = color) ?: Folder(name = it, color = color, sortOrder = 0))
                editing = CLOSED
            },
            onDelete = folder?.let {
                {
                    viewModel.deleteFolder(it)
                    editing = CLOSED
                }
            },
            extra = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FOLDER_COLORS.forEach { option ->
                        RadioButton(
                            selected = option.equals(color, ignoreCase = true),
                            onClick = { color = option },
                            colors = RadioButtonDefaults.colors(selectedColor = folderColor(option), unselectedColor = folderColor(option)),
                        )
                    }
                }
            },
        )
    }
}

@Composable
fun CurrenciesScreen(viewModel: AppViewModel, settings: AppSettings, onBack: () -> Unit) {
    val mainCurrencyCode = settings.mainCurrencyCode!!
    val currencies by viewModel.currencies.collectAsStateWithLifecycle()
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val used = subscriptions.orEmpty().map { it.currency.id }.toSet()
    var editing by rememberSaveable { mutableLongStateOf(CLOSED) }
    // The main one, then those in use.
    val shown: List<Currency> = currencies.sortedWith(compareBy({ it.code != mainCurrencyCode }, { it.id !in used }, { it.name }))
    LaunchedEffect(settings.serverUrl) { viewModel.loadRateProvider() }

    ManagePage(
        R.string.currencies, null, shown, { it.id }, onBack, { editing = NEW },
        header = { RateSource(viewModel, settings) },
    ) { currency, index, _ ->
        val main = currency.code == mainCurrencyCode
        SegmentedListItem(
            onClick = { editing = currency.id },
            shapes = segment(index, shown.size),
            colors = segmentColors(),
            supportingContent = {
                Text(
                    when {
                        main -> stringResource(R.string.main_currency_row)
                        currency.rate == null -> stringResource(R.string.no_rate)
                        else -> stringResource(R.string.rate_value, mainCurrencyCode, plainNumber(currency.rate), currency.code)
                    },
                )
            },
            trailingContent = { Text(currency.code) },
        ) { Text(currency.name) }
    }

    val currency = shown.firstOrNull { it.id == editing }
    if (editing == NEW || currency != null) {
        CurrencyDialog(
            currency = currency,
            mainCurrencyCode = mainCurrencyCode,
            inUse = currency != null && currency.id in used,
            onDismiss = { editing = CLOSED },
            onSave = {
                viewModel.saveCurrency(it)
                editing = CLOSED
            },
            onMakeMain = {
                viewModel.makeMain(it)
                editing = CLOSED
            },
            onDelete = {
                viewModel.deleteCurrency(it)
                editing = CLOSED
            },
        )
    }
}

/**
 * A currency's symbol, name, code and rate, as on the web, which also adds and deletes them.
 * The code stays as it is for the main currency and one in use.
 */
@Composable
private fun CurrencyDialog(
    currency: Currency?,
    mainCurrencyCode: String,
    inUse: Boolean,
    onDismiss: () -> Unit,
    onSave: (Currency) -> Unit,
    onMakeMain: (Currency) -> Unit,
    onDelete: (Currency) -> Unit,
) {
    val main = currency?.code == mainCurrencyCode
    val locked = main || inUse
    var symbol by rememberSaveable { mutableStateOf(currency?.symbol.orEmpty()) }
    var name by rememberSaveable { mutableStateOf(currency?.name.orEmpty()) }
    var code by rememberSaveable { mutableStateOf(currency?.code.orEmpty()) }
    var rate by rememberSaveable { mutableStateOf(currency?.rate?.let(::plainNumber).orEmpty()) }
    val container = MaterialTheme.colorScheme.surfaceContainerHighest
    val valid = symbol.isNotBlank() && name.isNotBlank() && code.isNotBlank() && (rate.isBlank() || parseAmount(rate) != null)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(currency?.name ?: stringResource(R.string.new_currency)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(
                    name, { name = it }, R.string.name, Modifier.fillMaxWidth(), container = container,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field(
                        symbol, { symbol = it }, R.string.currency_symbol, Modifier.weight(1f), container = container,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                    )
                    Field(
                        code, { code = it }, R.string.currency_code, Modifier.weight(1f), container = container, readOnly = locked,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                    )
                }
                if (locked) Text(stringResource(R.string.currency_code_locked), style = MaterialTheme.typography.bodySmall)
                if (!main) {
                    Field(
                        rate, { rate = it }, R.string.exchange_rate, Modifier.fillMaxWidth(), container = container,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    Text(stringResource(R.string.rate_help))
                }
                if (currency != null && !main) {
                    FilledTonalButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = { onMakeMain(currency) },
                        // Without a rate the other prices could not be restated.
                        enabled = currency.rate != null,
                    ) { Text(stringResource(R.string.make_main, currency.code)) }
                    if (currency.rate == null) Text(stringResource(R.string.make_main_needs_rate), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (currency != null && !locked) {
                    TextButton(
                        onClick = { onDelete(currency) },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) { Text(stringResource(R.string.delete)) }
                }
                Spacer(Modifier.weight(1f))
                CancelButton(onDismiss)
                Spacer(Modifier.width(8.dp))
                ConfirmButton(R.string.save, enabled = valid) {
                    val entered = Currency(
                        id = currency?.id ?: 0, code = code.trim().uppercase(), name = name.trim(), symbol = symbol.trim(),
                        // The main currency is its own unit.
                        rate = if (main) currency?.rate else parseAmount(rate)?.takeIf { it > 0 },
                    )
                    onSave(entered)
                }
            }
        },
    )
}

/** Where exchange rates are fetched from, and fetching them now. */
@Composable
private fun RateSource(viewModel: AppViewModel, settings: AppSettings) {
    val state by viewModel.rateState.collectAsStateWithLifecycle()
    var choice by rememberSaveable(state.provider) { mutableStateOf(state.provider) }
    // Not saved with the screen's state, which can reach disk.
    var key by remember(state.provider) { mutableStateOf("") }
    val changed = choice != state.provider || (choice?.needsKey == true && key.isNotBlank())
    val focus = LocalFocusManager.current

    Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MenuField(
            R.string.rate_provider,
            choice,
            listOf<Pair<RateProvider?, String>>(null to stringResource(R.string.none)) + RateProvider.entries.map { it to it.label },
            { choice = it },
            Modifier.fillMaxWidth(),
        )
        if (choice?.needsKey == true) {
            Field(
                key, { key = it }, R.string.api_key, Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                visualTransformation = PasswordVisualTransformation(),
            )
        }
        if (choice != null && !settings.isConnected) {
            Text(stringResource(R.string.rate_privacy), style = MaterialTheme.typography.bodySmall)
        }
        state.problem?.let {
            Text(it.message ?: stringResource(R.string.rates_failed), color = MaterialTheme.colorScheme.error)
        }
        state.serverProblem?.let { Text(serverProblem(it), color = MaterialTheme.colorScheme.error) }
        if (state.provider == RateProvider.APILAYER) {
            // Asked again once an update has used some of it.
            val usage by produceState<Usage?>(null, state.busy, settings.rateUsage) { value = viewModel.rateUsage() }
            usage?.let { UsageBar(it) }
        }
        if (!settings.isConnected && state.provider != null) {
            settings.ratesUpdated?.let { Text(stringResource(R.string.rates_updated, formatDate(LocalDate.parse(it)))) }
        }
        when {
            state.busy -> LoadingIndicator()
            changed -> FilledTonalButton(
                onClick = {
                    focus.clearFocus()
                    viewModel.setRateSource(choice, key.trim())
                },
                enabled = choice?.needsKey != true || key.isNotBlank(),
                shapes = ButtonDefaults.shapes(),
            ) { Text(stringResource(R.string.save)) }
            state.provider != null -> FilledTonalButton(onClick = { viewModel.updateRates() }, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(R.string.update_rates))
            }
        }
    }
}
