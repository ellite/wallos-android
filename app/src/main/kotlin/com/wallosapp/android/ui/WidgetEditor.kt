package com.wallosapp.android.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.wallosapp.android.R
import com.wallosapp.core.Widget
import com.wallosapp.core.WidgetChoice

private val Widget.title
    get() = when (this) {
        Widget.OVERDUE -> R.string.overdue_renewals
        Widget.UPCOMING -> R.string.upcoming_payments
        Widget.MONTHLY_BUDGET -> R.string.monthly_budget
        Widget.PERIOD_BUDGET -> R.string.payment_period
        Widget.SUBSCRIPTIONS -> R.string.your_subscriptions
        Widget.SAVINGS -> R.string.your_savings
        Widget.AI -> R.string.ai_recommendations
    }

/** Which sections the dashboard shows, and in what order. */
@Composable
fun WidgetEditor(saved: List<WidgetChoice>, onDismiss: () -> Unit, onSave: (List<WidgetChoice>) -> Unit) {
    var choices by remember { mutableStateOf(saved) }
    fun move(from: Int, by: Int) {
        choices = choices.toMutableList().apply { add(from + by, removeAt(from)) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_widgets)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                choices.forEachIndexed { index, choice ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        val title = stringResource(choice.widget.title)
                        Text(title, Modifier.weight(1f))
                        Switch(
                            choice.shown,
                            { on -> choices = choices.map { if (it.widget == choice.widget) it.copy(shown = on) else it } },
                            Modifier.semantics { contentDescription = title },
                        )
                        IconButton(onClick = { move(index, -1) }, enabled = index > 0) {
                            Icon(painterResource(R.drawable.ic_arrow_up), stringResource(R.string.move_up))
                        }
                        IconButton(onClick = { move(index, 1) }, enabled = index < choices.lastIndex) {
                            Icon(painterResource(R.drawable.ic_arrow_down), stringResource(R.string.move_down))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(choices) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
