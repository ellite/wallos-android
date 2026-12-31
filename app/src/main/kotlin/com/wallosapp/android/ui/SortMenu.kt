@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wallosapp.android.R
import com.wallosapp.android.data.SubscriptionDetails
import com.wallosapp.core.naturalOrder
import com.wallosapp.core.sortPrice

/** The web list's sort options, in its order. */
enum class SortOrder(val label: Int) {
    NAME(R.string.sort_name),
    NEWEST(R.string.sort_newest),
    PRICE(R.string.sort_price),
    NEXT_PAYMENT(R.string.sort_next_payment),
    MEMBER(R.string.sort_member),
    CATEGORY(R.string.sort_category),
    PAYMENT_METHOD(R.string.sort_payment_method),
    STATE(R.string.state),
    ALPHANUMERIC(R.string.sort_alphanumeric),
    RENEWAL_TYPE(R.string.sort_renewal_type),
}

/** A run of the sorted list under one title; the title is null where there is none. */
class Section(val title: String?, val items: List<SubscriptionDetails>)

/**
 * Sorts as the web list does. Sorting by member, category or payment method
 * groups the list under titles, and one-time purchases always come last under
 * their own.
 */
fun sections(
    items: List<SubscriptionDetails>,
    order: SortOrder,
    /** The first category stands for "No category". */
    noCategoryId: Long,
    noCategory: String,
    nobody: String,
    noPaymentMethod: String,
    oneTime: String,
    disabledToBottom: Boolean,
    /** Rank by the monthly price, as the list shows it. */
    monthlyPrice: Boolean,
    /** A category's title, with what it costs where that can be said. */
    categoryTitle: (Long, String) -> String,
): List<Section> {
    fun category(item: SubscriptionDetails) = item.categories.filter { it.id != noCategoryId }.minByOrNull { it.sortOrder }
    fun member(item: SubscriptionDetails) = item.payers.minByOrNull { it.id }

    val group: Comparator<SubscriptionDetails>? = when (order) {
        SortOrder.MEMBER -> compareBy { member(it)?.id ?: Long.MAX_VALUE }
        SortOrder.CATEGORY -> compareBy({ category(it)?.sortOrder ?: Int.MAX_VALUE }, { category(it)?.id })
        SortOrder.PAYMENT_METHOD -> compareBy({ it.paymentMethod?.sortOrder ?: Int.MAX_VALUE }, { it.paymentMethod?.id })
        else -> null
    }
    val key: Comparator<SubscriptionDetails>? = when (order) {
        SortOrder.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.subscription.name }
        SortOrder.ALPHANUMERIC -> compareBy(naturalOrder) { it.subscription.name }
        SortOrder.NEWEST -> compareByDescending { it.subscription.id }
        // Dearest first, compared in one currency and per month when the list shows monthly prices.
        SortOrder.PRICE -> compareByDescending {
            sortPrice(it.subscription.price, it.currency.rate, it.subscription.cycle, it.subscription.frequency, monthlyPrice)
        }
        SortOrder.RENEWAL_TYPE -> compareBy { it.subscription.autoRenew }
        else -> null
    }
    // Inactive ones go to the end of their group when asked to, and otherwise only break ties.
    val state = compareBy<SubscriptionDetails> { it.subscription.inactive }
    val first = disabledToBottom || order == SortOrder.STATE
    var comparator = group ?: Comparator { _, _ -> 0 }
    if (first) comparator = comparator.then(state)
    if (key != null) comparator = comparator.then(key)
    comparator = comparator.thenBy { it.subscription.nextPayment }
    if (!first) comparator = comparator.then(state)

    val (recurring, lifetime) = items.sortedWith(comparator).partition { it.subscription.cycle.recurring }
    fun title(item: SubscriptionDetails) = when (order) {
        SortOrder.MEMBER -> member(item)?.name ?: nobody
        SortOrder.CATEGORY -> category(item).let { categoryTitle(it?.id ?: noCategoryId, it?.name ?: noCategory) }
        SortOrder.PAYMENT_METHOD -> item.paymentMethod?.name ?: noPaymentMethod
        else -> null
    }

    val result = mutableListOf<Section>()
    var current = mutableListOf<SubscriptionDetails>()
    var currentTitle: String? = null
    for (item in recurring) {
        val next = title(item)
        if (current.isNotEmpty() && next != currentTitle) {
            result += Section(currentTitle, current)
            current = mutableListOf()
        }
        currentTitle = next
        current += item
    }
    if (current.isNotEmpty()) result += Section(currentTitle, current)
    if (lifetime.isNotEmpty()) result += Section(oneTime, lifetime)
    return result
}

@Composable
fun SortSheet(selected: SortOrder, hideDisabled: Boolean, onDismiss: () -> Unit, onSelect: (SortOrder) -> Unit) {
    // With the disabled ones hidden there is nothing to sort by state.
    val orders = SortOrder.entries.filterNot { hideDisabled && it == SortOrder.STATE }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        ) {
            Text(stringResource(R.string.sort), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.titleLargeEmphasized)
            orders.forEachIndexed { index, order ->
                SegmentedListItem(
                    onClick = { onSelect(order) },
                    shapes = segment(index, orders.size),
                    colors = ListItemDefaults.segmentedColors(containerColor = Color.Transparent),
                    leadingContent = { RadioButton(order == selected, onClick = null) },
                ) { Text(stringResource(order.label)) }
            }
        }
    }
}
