package com.wallosapp.android.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wallosapp.android.R
import com.wallosapp.android.data.AppSettings
import com.wallosapp.android.data.SubscriptionDetails
import com.wallosapp.core.Recommendation
import com.wallosapp.core.ai
import com.wallosapp.core.deleteRecommendation
import com.wallosapp.core.statistics
import kotlinx.coroutines.launch

@Composable
fun DashboardScreen(viewModel: AppViewModel, settings: AppSettings, bottomBar: @Composable () -> Unit, onOpen: (Long) -> Unit, onAdd: () -> Unit) {
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val currencies by viewModel.currencies.collectAsStateWithLifecycle()
    val today by viewModel.today.collectAsStateWithLifecycle()
    val main = currencies.firstOrNull { it.code == settings.mainCurrencyCode }

    val all = subscriptions.orEmpty()
    val stats = statistics(all.map { it.statItem() }, today)
    val due = all.filter { !it.subscription.inactive && it.subscription.cycle.recurring && !it.isPaid(today) }
        .sortedBy { it.subscription.nextPayment }
    val overdue = due.filter { !it.subscription.autoRenew && it.subscription.nextPayment.isBefore(today) }
    val upcoming = due.filter { !it.subscription.nextPayment.isBefore(today) }.take(settings.display.upcoming)

    // Only the server has these, and they are not worth a message when it cannot be reached.
    var recommendations by remember { mutableStateOf<List<Recommendation>>(emptyList()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(settings.serverUrl, settings.lastSync) {
        recommendations = if (!settings.isConnected) {
            emptyList()
        } else {
            runCatching { viewModel.onServer { it.ai().recommendations } }.getOrDefault(recommendations)
        }
    }

    // On the device when standalone, on the server otherwise.
    val local by viewModel.localAi.collectAsStateWithLifecycle()
    val shownRecommendations = if (settings.isConnected) recommendations else local?.recommendations.orEmpty()

    TabPage(bottomBar, centered = subscriptions?.isEmpty() == true) {
        // Nothing to show yet but the way to start; null means still loading.
        if (subscriptions?.isEmpty() == true) {
            FirstSubscription(onAdd)
            return@TabPage
        }
        if (overdue.isNotEmpty()) {
            SectionTitle(R.string.overdue_renewals)
            Payments(overdue, settings.display, main, today, onOpen, overdue = true)
        }

        SectionTitle(R.string.upcoming_payments)
        if (upcoming.isEmpty()) Text(stringResource(R.string.no_upcoming_payments)) else Payments(upcoming, settings.display, main, today, onOpen)

        settings.monthlyBudget?.let { budget ->
            SectionTitle(R.string.monthly_budget)
            TileRow { BudgetTiles(R.string.monthly_cost, stats.monthly, budget, main) }
        }
        PeriodTiles(settings.budget, all, today, main)

        // Lists from here, to break up the rows of tiles.
        SectionTitle(R.string.your_subscriptions)
        Panel {
            FigureLine(R.string.active_subscriptions, stats.activeCount.toString())
            FigureLine(R.string.monthly_cost, formatMoney(stats.monthly, main))
            FigureLine(R.string.yearly_cost, formatMoney(stats.yearly, main))
            FigureLine(R.string.due_this_month, formatMoney(stats.dueThisMonth, main))
        }
        if (stats.notConverted > 0) {
            Text(
                pluralStringResource(R.plurals.not_converted, stats.notConverted, stats.notConverted),
                color = MaterialTheme.colorScheme.error,
            )
        }

        if (stats.inactiveCount > 0) {
            SectionTitle(R.string.your_savings)
            Panel {
                FigureLine(R.string.inactive_subscriptions, stats.inactiveCount.toString())
                // Replacements can cost more than what they replaced; that is no saving.
                if (stats.monthlySavings > 0) {
                    FigureLine(R.string.monthly_savings, formatMoney(stats.monthlySavings, main))
                    FigureLine(R.string.yearly_savings, formatMoney(stats.monthlySavings * 12, main))
                }
            }
        }

        if (shownRecommendations.isNotEmpty()) {
            SectionTitle(R.string.ai_recommendations)
            shownRecommendations.forEach { recommendation ->
                RecommendationCard(recommendation) {
                    if (!settings.isConnected) {
                        viewModel.deleteLocalRecommendation(recommendation.id)
                        return@RecommendationCard
                    }
                    scope.launch {
                        runCatching { viewModel.onServer { it.deleteRecommendation(recommendation.id) } }
                            .onSuccess { recommendations = recommendations - recommendation }
                    }
                }
            }
        }
    }
}
