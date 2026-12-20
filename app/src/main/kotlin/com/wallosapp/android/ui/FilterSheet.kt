@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wallosapp.android.R
import com.wallosapp.android.data.SubscriptionDetails
import com.wallosapp.core.FilterItem
import com.wallosapp.core.Filters
import com.wallosapp.core.Notice
import com.wallosapp.core.Renewal
import java.time.LocalDate

fun SubscriptionDetails.filterItem(today: LocalDate, noCategory: Long) = with(subscription) {
    FilterItem(
        payerIds = payers.map { it.id }.toSet(),
        categoryIds = categories.map { it.id }.toSet().ifEmpty { setOf(noCategory) },
        folderId = folderId,
        paymentMethodId = paymentMethodId,
        inactive = inactive,
        cycle = cycle,
        autoRenew = autoRenew,
        notify = notify,
        hasCancellationDate = cancellationDate != null,
        paid = isPaid(today),
    )
}

/** Keeps the choices through rotation and a visit to another screen. */
val FiltersSaver = listSaver<Filters, String>(
    save = { filters ->
        with(filters) {
            listOf(
                members.joinToString(","), categories.joinToString(","), folders.joinToString(","),
                paymentMethods.joinToString(","), inactive?.toString().orEmpty(), renewal?.name.orEmpty(),
                notices.joinToString(",") { it.name }, paid?.toString().orEmpty(),
            )
        }
    },
    restore = { saved ->
        fun ids(text: String) = text.split(",").mapNotNull { it.toLongOrNull() }.toSet()
        Filters(
            ids(saved[0]), ids(saved[1]), ids(saved[2]), ids(saved[3]), saved[4].toBooleanStrictOrNull(),
            Renewal.entries.firstOrNull { it.name == saved[5] },
            Notice.entries.filter { it.name in saved[6].split(",") }.toSet(),
            saved[7].toBooleanStrictOrNull(),
        )
    },
)

private fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value

private class Option(val title: String, val selected: Boolean, val toggled: Filters)

/** The web list's filter menu. Only choices that some subscription uses are offered. */
@Composable
fun FilterSheet(
    viewModel: AppViewModel,
    subscriptions: List<SubscriptionDetails>,
    today: LocalDate,
    filters: Filters,
    onChange: (Filters) -> Unit,
    onClose: () -> Unit,
    /** The statistics page filters by who pays, category and payment method only. */
    forStatistics: Boolean = false,
    hideDisabled: Boolean = false,
) {
    val members by viewModel.members.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    val methods by viewModel.paymentMethods.collectAsStateWithLifecycle()
    val items = subscriptions.map { it.filterItem(today, categories.firstOrNull()?.id ?: 0) }
    val usedMembers = items.flatMap { it.payerIds }.toSet()
    val usedCategories = items.flatMap { it.categoryIds }.toSet()
    val usedMethods = items.mapNotNull { it.paymentMethodId }.toSet()

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.filter), Modifier.weight(1f), style = MaterialTheme.typography.titleLargeEmphasized)
                TextButton(onClick = { onChange(Filters()) }, enabled = !filters.isEmpty) {
                    Text(stringResource(R.string.clear_filters))
                }
            }
            Section(R.string.household, members.filter { it.id in usedMembers }.map {
                Option(it.name, it.id in filters.members, filters.copy(members = filters.members.toggle(it.id)))
            }, onChange)
            Section(R.string.category, categories.filter { it.id in usedCategories }.map {
                Option(it.name, it.id in filters.categories, filters.copy(categories = filters.categories.toggle(it.id)))
            }, onChange)
            Section(R.string.folder, folders.takeUnless { forStatistics }.orEmpty().map {
                Option(it.name, it.id in filters.folders, filters.copy(folders = filters.folders.toggle(it.id)))
            }, onChange)
            Section(R.string.payment_method, methods.filter { it.id in usedMethods }.map {
                Option(it.name, it.id in filters.paymentMethods, filters.copy(paymentMethods = filters.paymentMethods.toggle(it.id)))
            }, onChange)
            if (forStatistics) return@Column
            if (!hideDisabled) {
                Section(R.string.state, listOf(false to R.string.enabled, true to R.string.disabled).map { (value, label) ->
                    Option(stringResource(label), filters.inactive == value, filters.copy(inactive = value.takeIf { filters.inactive != it }))
                }, onChange)
            }
            Section(R.string.sort_renewal_type, listOf(
                Renewal.AUTOMATIC to R.string.renewal_automatic,
                Renewal.MANUAL to R.string.renewal_manual,
                Renewal.ONE_TIME to R.string.renewal_one_time,
            ).map { (value, label) ->
                Option(stringResource(label), filters.renewal == value, filters.copy(renewal = value.takeIf { filters.renewal != it }))
            }, onChange)
            Section(R.string.notifications, listOf(
                Notice.REMINDER to R.string.notice_reminder,
                Notice.CANCELLATION to R.string.notice_cancellation,
                Notice.NONE to R.string.none,
            ).map { (value, label) ->
                Option(stringResource(label), value in filters.notices, filters.copy(notices = filters.notices.toggle(value)))
            }, onChange)
            Section(R.string.payment_status, listOf(true to R.string.paid, false to R.string.unpaid).map { (value, label) ->
                Option(stringResource(label), filters.paid == value, filters.copy(paid = value.takeIf { filters.paid != it }))
            }, onChange)
        }
    }
}

@Composable
private fun Section(title: Int, options: List<Option>, onChange: (Filters) -> Unit) {
    if (options.isEmpty()) return
    SectionTitle(title)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach {
            FilterChip(selected = it.selected, onClick = { onChange(it.toggled) }, label = { Text(it.title) })
        }
    }
}
