@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.compositionLocalOf
import com.wallosapp.android.R
import com.wallosapp.android.data.AppSettings
import com.wallosapp.core.account

enum class SettingsPage(val route: String, val title: Int, val icon: Int) {
    BUDGET("budget", R.string.budget, R.drawable.ic_budget),
    HOUSEHOLD("household", R.string.household, R.drawable.ic_household),
    CATEGORIES("categories", R.string.categories, R.drawable.ic_category),
    FOLDERS("folders", R.string.folders, R.drawable.ic_folder),
    CURRENCIES("currencies", R.string.currencies, R.drawable.ic_currency),
    SEARCH("logo_search", R.string.google_search, R.drawable.ic_search),
    AI("ai", R.string.ai_recommendations, R.drawable.ic_ai),
    NOTIFICATIONS("notifications", R.string.notifications, R.drawable.ic_notifications),
    PAYMENT_METHODS("payment_methods", R.string.payment_methods, R.drawable.ic_payments),
    THEME("theme", R.string.theme, R.drawable.ic_theme),
    DISPLAY("display", R.string.display, R.drawable.ic_display),
    DATA("data", R.string.your_data, R.drawable.ic_download),
    CONNECTION("connection", R.string.connection, R.drawable.ic_cloud),
    ABOUT("about", R.string.about, R.drawable.ic_info),
}

/** The web app keeps these in its user menu, apart from the settings. */
enum class AccountPage(val route: String, val title: Int, val icon: Int) {
    PROFILE("profile", R.string.profile, R.drawable.ic_household),
    ADMIN("admin", R.string.admin, R.drawable.ic_admin),
}

/** The settings page open beside the list on a wide screen, by route. */
val LocalCurrentSettingsPage = compositionLocalOf<String?> { null }

@Composable
fun SettingsScreen(
    viewModel: AppViewModel,
    settings: AppSettings,
    bottomBar: @Composable () -> Unit,
    onAccount: (AccountPage) -> Unit,
    onOpen: (SettingsPage) -> Unit,
) {
    // Only the server knows whether this account is the administrator's.
    var administrator by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(settings.serverUrl) {
        administrator = settings.isConnected && runCatching { viewModel.onServer { it.account().isAdministrator } }.getOrDefault(false)
    }

    TabPage(bottomBar) {
        val open = LocalCurrentSettingsPage.current
        val pages = AccountPage.entries.filter { it != AccountPage.ADMIN || administrator }
        var signingOut by rememberSaveable { mutableStateOf(false) }
        Panel {
            pages.forEach { page ->
                PanelRow(stringResource(page.title), page.icon, selected = open == page.route) { onAccount(page) }
            }
            if (settings.isConnected) PanelRow(stringResource(R.string.sign_out), R.drawable.ic_logout) { signingOut = true }
        }
        if (signingOut) SignOutDialog(viewModel) { signingOut = false }
        // Sections in the order of the web settings page.
        Panel {
            SettingsPage.entries.forEach { page ->
                PanelRow(stringResource(page.title), page.icon, selected = open == page.route) { onOpen(page) }
            }
        }
    }
}
