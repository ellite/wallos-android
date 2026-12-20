@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wallosapp.android.R
import com.wallosapp.core.BulkAction

private enum class Step { CLOSED, ACTIONS, TIMING, CATEGORY, METHOD, DELETE }

/** The top bar while subscriptions are selected, and the web app's bulk actions. */
@Composable
fun SelectionBar(viewModel: AppViewModel, selected: Set<Long>, onSelectAll: () -> Unit, onDone: () -> Unit) {
    var step by rememberSaveable { mutableStateOf(Step.CLOSED) }
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val methods by viewModel.paymentMethods.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val permission = rememberNotificationPermission()

    fun apply(action: BulkAction) {
        if (action == BulkAction.EnableNotifications || action is BulkAction.NotifyDays) permission.request()
        viewModel.bulk(selected, action)
        step = Step.CLOSED
        onDone()
    }

    TopAppBar(
        title = { Text(pluralStringResource(R.plurals.selected_count, selected.size, selected.size)) },
        navigationIcon = {
            IconButton(onClick = onDone) {
                Icon(painterResource(R.drawable.ic_close), contentDescription = stringResource(R.string.end_selection))
            }
        },
        actions = {
            TextButton(onClick = onSelectAll) { Text(stringResource(R.string.select_all)) }
            IconButton(onClick = { step = Step.ACTIONS }) {
                Icon(painterResource(R.drawable.ic_edit), contentDescription = stringResource(R.string.bulk_actions))
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    )

    val title = when (step) {
        Step.ACTIONS -> R.string.bulk_actions
        Step.TIMING -> R.string.bulk_timing
        Step.CATEGORY -> R.string.bulk_category
        Step.METHOD -> R.string.bulk_method
        Step.CLOSED, Step.DELETE -> null
    }
    if (title != null) {
        val notice = noticeChoices(settings?.notifyDays ?: 1)
        val choices: List<Pair<String, () -> Unit>> = when (step) {
            Step.ACTIONS -> listOf(
                stringResource(R.string.bulk_enable) to { apply(BulkAction.EnableNotifications) },
                stringResource(R.string.bulk_disable) to { apply(BulkAction.DisableNotifications) },
                stringResource(R.string.bulk_timing) to { step = Step.TIMING },
                stringResource(R.string.bulk_category) to { step = Step.CATEGORY },
                stringResource(R.string.bulk_method) to { step = Step.METHOD },
                stringResource(R.string.delete) to { step = Step.DELETE },
            )
            Step.TIMING -> notice.map { it.title to { apply(BulkAction.NotifyDays(it.key)) } }
            Step.CATEGORY -> categories.map { it.name to { apply(BulkAction.SetCategory(it.id)) } }
            else -> methods.filter { it.enabled }.map { it.name to { apply(BulkAction.SetPaymentMethod(it.id)) } }
        }
        ModalBottomSheet(
            onDismissRequest = { step = Step.CLOSED },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleLargeEmphasized)
                LazyColumn(
                    Modifier.weight(1f, fill = false).heightIn(max = 520.dp),
                    verticalArrangement = Arrangement.spacedBy(CARD_GAP),
                ) {
                    itemsIndexed(choices) { index, (text, act) ->
                        SegmentedListItem(onClick = act, shapes = segment(index, choices.size), colors = segmentColors()) { Text(text) }
                    }
                }
            }
        }
    }

    if (step == Step.DELETE) {
        AlertDialog(
            onDismissRequest = { step = Step.CLOSED },
            title = { Text(stringResource(R.string.bulk_delete_confirm)) },
            text = { Text(stringResource(R.string.delete_confirm_body)) },
            confirmButton = { ConfirmButton(R.string.delete, destructive = true) { apply(BulkAction.Delete) } },
            dismissButton = { CancelButton { step = Step.CLOSED } },
        )
    }
}
