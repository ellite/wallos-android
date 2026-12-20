@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.wallosapp.android.ui

import androidx.compose.material3.MaterialTheme
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.key
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import com.wallosapp.android.data.AppSettings
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.wallosapp.android.R
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.remember
import androidx.compose.material3.LoadingIndicator
import kotlinx.coroutines.delay
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background

enum class Tab(val label: Int, val icon: Int) {
    // The order of the web app's navigation.
    DASHBOARD(R.string.tab_dashboard, R.drawable.ic_dashboard),
    SUBSCRIPTIONS(R.string.tab_subscriptions, R.drawable.ic_list),
    CALENDAR(R.string.tab_calendar, R.drawable.ic_calendar_month),
    STATISTICS(R.string.tab_statistics, R.drawable.ic_stats),
    SETTINGS(R.string.tab_settings, R.drawable.ic_settings),
}

private fun <T> motion() = tween<T>(durationMillis = 150)

@Composable
fun WallosApp(viewModel: AppViewModel) {
    Box {
        AppContent(viewModel)
        BusyOverlay(viewModel)
    }
}

/**
 * Over everything while a change is being made and takes a moment: it shows that something is
 * happening, and keeps taps from piling up on what is still there. Quick changes never show it.
 */
@Composable
private fun BusyOverlay(viewModel: AppViewModel) {
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(busy) {
        if (busy) {
            delay(300)
            shown = true
        } else {
            shown = false
        }
    }
    if (!shown) return
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f))
            // Takes every touch, so nothing underneath is pressed meanwhile.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            LoadingIndicator(Modifier.padding(12.dp))
        }
    }
}

@Composable
private fun AppContent(viewModel: AppViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    Surface {
        val current = settings ?: return@Surface
        val returning by viewModel.returning.collectAsStateWithLifecycle()
        returning?.let { BrowserReturnDialog(it, viewModel::dismissBrowserSignIn) }
        if (!current.isSetUp) {
            // A server already chosen, and signed out of: its login, with no choice to make again.
            // The choice is for an app with no configuration at all.
            var choosing by rememberSaveable { mutableStateOf(false) }
            var connecting by rememberSaveable { mutableStateOf(false) }
            val known = current.lastServerUrl != null && !choosing
            ReadableWidth {
                if (connecting || known) {
                    BackHandler(enabled = connecting && !known) { connecting = false }
                    // Connecting completes the setup, which moves on by itself.
                    ConnectScreen(viewModel, current, onBack = {
                        connecting = false
                        choosing = true
                    })
                } else {
                    SetupScreen(onConnect = { connecting = true }, onDone = { code, name -> viewModel.setUp(code, name) })
                }
            }
            return@Surface
        }
        val failure by viewModel.failure.collectAsStateWithLifecycle()
        failure?.let { FailureDialog(it, viewModel::dismissFailure) }
        DataNoticeDialog(viewModel)
        val offerCopy by viewModel.offerCopy.collectAsStateWithLifecycle()
        if (offerCopy && current.isConnected) CopyOffer(viewModel::copyToServer, viewModel::dismissCopyOffer)
        val syncState by viewModel.sync.collectAsStateWithLifecycle()

        val navigation = rememberNavController()
        val sync = if (current.isConnected) {
            Sync(syncState, { viewModel.syncNow() }, { navigation.navigate("sign-in") { launchSingleTop = true } })
        } else {
            null
        }
        var tab by rememberSaveable { mutableStateOf(Tab.DASHBOARD) }
        // From a tablet's width (or a phone held sideways) the tabs move to a rail.
        val wide = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } >= 600.dp
        val bottomBar: @Composable () -> Unit = if (wide) {
            {}
        } else {
            {
            ShortNavigationBar(containerColor = MaterialTheme.colorScheme.background) {
                Tab.entries.forEach {
                    ShortNavigationBarItem(
                        selected = tab == it,
                        onClick = { tab = it },
                        icon = { Icon(painterResource(it.icon), contentDescription = null) },
                        label = { Text(stringResource(it.label), maxLines = 1, softWrap = false) },
                    )
                }
            }
            }
        }
        // A tapped reminder.
        val toOpen by viewModel.subscriptionToOpen.collectAsStateWithLifecycle()
        LaunchedEffect(toOpen) {
            toOpen?.let {
                navigation.navigate("details?id=$it") { launchSingleTop = true }
                viewModel.openHandled()
            }
        }
        // Imported or restored data can carry reminders that were never asked for.
        val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
        val wantsReminders = subscriptions.orEmpty().any {
            !it.subscription.inactive && (it.subscription.notify || it.subscription.cancellationDate != null)
        }
        val permission = rememberNotificationPermission()
        var asked by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(wantsReminders) {
            if (wantsReminders && !permission.granted && !asked) {
                asked = true
                permission.request()
            }
        }
        val idArgument = listOf(navArgument("id") { type = NavType.LongType; defaultValue = 0L })

        val onHome = navigation.currentBackStackEntryAsState().value?.destination?.route == "home"
        // On the widest screens the subscriptions and the open one share the page.
        val twoPane = onHome && (tab == Tab.SUBSCRIPTIONS || tab == Tab.SETTINGS) &&
            with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } >= 840.dp
        var paneId by rememberSaveable { mutableStateOf<Long?>(null) }
        // The page open beside the settings list.
        val settingsPane = rememberNavController()
        val settingsRoute = settingsPane.currentBackStackEntryAsState().value?.destination?.route
        CompositionLocalProvider(LocalLogoFile provides viewModel::logoFile, LocalSync provides sync) {
        Row(Modifier.fillMaxSize()) {
        if (wide && onHome) {
            NavigationRail(Modifier.width(96.dp), containerColor = MaterialTheme.colorScheme.background) {
                Tab.entries.forEach {
                    NavigationRailItem(
                        selected = tab == it,
                        onClick = { tab = it },
                        icon = { Icon(painterResource(it.icon), contentDescription = null) },
                        label = { Text(stringResource(it.label), maxLines = 1, softWrap = false) },
                    )
                }
            }
        }
        ReadableWidth(Modifier.weight(1f), max = if (twoPane) Dp.Infinity else 840.dp) {
        NavHost(
            navigation, startDestination = "home",
            // A short slide. The library's default for the back gesture shrinks the
            // screen away, which looks like the app closing.
            enterTransition = { slideInHorizontally(motion()) { it / 8 } + fadeIn(motion()) },
            exitTransition = { fadeOut(motion()) },
            popEnterTransition = { fadeIn(motion()) },
            popExitTransition = { slideOutHorizontally(motion()) { it / 8 } + fadeOut(motion()) },
            predictivePopEnterTransition = { fadeIn(motion()) },
            predictivePopExitTransition = { slideOutHorizontally(motion()) { it / 8 } + fadeOut(motion()) },
        ) {
            composable("home") {
                val open: (Long) -> Unit = { navigation.navigate("details?id=$it") { launchSingleTop = true } }
                // Back leaves the app from the first tab only.
                BackHandler(enabled = tab != Tab.DASHBOARD) { tab = Tab.DASHBOARD }
                when (tab) {
                    Tab.DASHBOARD -> DashboardScreen(
                        viewModel, current, bottomBar,
                        onOpen = open,
                        onAdd = { navigation.navigate("edit") { launchSingleTop = true } },
                    )
                    Tab.CALENDAR -> CalendarScreen(viewModel, current, bottomBar, onOpen = open)
                    Tab.STATISTICS -> StatisticsScreen(viewModel, current, bottomBar)
                    Tab.SUBSCRIPTIONS -> if (twoPane) {
                        Row(Modifier.fillMaxSize()) {
                            CompositionLocalProvider(LocalCurrentSubscription provides paneId) {
                                Box(Modifier.weight(0.42f).fillMaxHeight()) {
                                    SubscriptionsScreen(
                                        viewModel, current, bottomBar,
                                        onOpen = { paneId = it },
                                        onAdd = { navigation.navigate("edit") { launchSingleTop = true } },
                                        onEdit = { navigation.navigate("edit?id=$it") { launchSingleTop = true } },
                                    )
                                }
                            }
                            Box(Modifier.weight(0.58f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                                val shown = paneId?.takeIf { id -> subscriptions.orEmpty().any { it.subscription.id == id } }
                                if (shown != null) {
                                    key(shown) {
                                        DetailsScreen(
                                            viewModel, shown,
                                            onBack = { paneId = null },
                                            onEdit = { navigation.navigate("edit?id=$shown") { launchSingleTop = true } },
                                            showBack = false,
                                        )
                                    }
                                } else {
                                    Icon(
                                        painterResource(R.drawable.ic_list), contentDescription = null,
                                        modifier = Modifier.size(72.dp).alpha(0.2f),
                                    )
                                }
                            }
                        }
                    } else {
                        SubscriptionsScreen(
                            viewModel, current, bottomBar,
                            onOpen = open,
                            onAdd = { navigation.navigate("edit") { launchSingleTop = true } },
                            onEdit = { navigation.navigate("edit?id=$it") { launchSingleTop = true } },
                        )
                    }
                    Tab.SETTINGS -> if (twoPane) {
                        val show: (String) -> Unit = { route ->
                            settingsPane.navigate(route) {
                                popUpTo("pane-empty")
                                launchSingleTop = true
                            }
                        }
                        Row(Modifier.fillMaxSize()) {
                            CompositionLocalProvider(LocalCurrentSettingsPage provides settingsRoute?.let(::listedRoute)) {
                                Box(Modifier.weight(0.36f).fillMaxHeight()) {
                                    SettingsScreen(viewModel, current, bottomBar, onAccount = { show(it.route) }) { show(it.route) }
                                }
                            }
                            Box(Modifier.weight(0.64f).fillMaxHeight()) {
                                NavHost(
                                    settingsPane, startDestination = "pane-empty",
                                    enterTransition = { fadeIn(motion()) },
                                    exitTransition = { fadeOut(motion()) },
                                    popEnterTransition = { fadeIn(motion()) },
                                    popExitTransition = { fadeOut(motion()) },
                                ) {
                                    composable("pane-empty") {
                                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            Icon(
                                                painterResource(R.drawable.ic_settings), contentDescription = null,
                                                modifier = Modifier.size(72.dp).alpha(0.2f),
                                            )
                                        }
                                    }
                                    settingsPages(viewModel, current, settingsPane)
                                }
                            }
                        }
                    } else {
                        SettingsScreen(
                            viewModel, current, bottomBar,
                            onAccount = { navigation.navigate(it.route) { launchSingleTop = true } },
                        ) { page -> navigation.navigate(page.route) { launchSingleTop = true } }
                    }
                }
            }
            settingsPages(viewModel, current, navigation)
            composable("details?id={id}", idArgument) { entry ->
                val id = entry.arguments!!.getLong("id")
                DetailsScreen(
                    viewModel, id,
                    onBack = dropUnlessResumed { navigation.popBackStack() },
                    onEdit = { navigation.navigate("edit?id=$id") { launchSingleTop = true } },
                )
            }
            composable("edit?id={id}", idArgument) { entry ->
                EditScreen(
                    viewModel, entry.arguments!!.getLong("id"), current.mainCurrencyCode!!,
                    onDone = dropUnlessResumed { navigation.popBackStack() },
                )
            }
        }
        }
        }
        }
    }
}

/** The settings pages and what they open: in the full-screen graph, and in the pane beside the list on a wide screen. */
private fun NavGraphBuilder.settingsPages(viewModel: AppViewModel, current: AppSettings, navigation: NavHostController) {
    val back: () -> Unit = { navigation.popBackStack() }
    listOf("connect" to false, "sign-in" to true).forEach { (route, again) ->
        composable(route) {
            // However the sign-in went, in the app or by way of the browser, it
            // stores the key anew. Leave when that has happened.
            val before = rememberSaveable { current.encryptedKey.orEmpty() }
            LaunchedEffect(current.encryptedKey) {
                if (current.isConnected && current.encryptedKey != before) navigation.popBackStack(route, inclusive = true)
            }
            ConnectScreen(viewModel, current, dropUnlessResumed { back() }, signInAgain = again)
        }
    }
    composable(SettingsPage.HOUSEHOLD.route) { HouseholdScreen(viewModel, dropUnlessResumed { back() }) }
    composable(SettingsPage.FOLDERS.route) { FoldersScreen(viewModel, dropUnlessResumed { back() }) }
    composable(SettingsPage.CATEGORIES.route) { CategoriesScreen(viewModel, dropUnlessResumed { back() }) }
    composable(SettingsPage.NOTIFICATIONS.route) {
        NotificationsScreen(
            viewModel, current, dropUnlessResumed { back() },
            onChannels = { navigation.navigate("channels") { launchSingleTop = true } },
        )
    }
    composable("channels") { ChannelsScreen(viewModel, dropUnlessResumed { back() }) }
    composable(SettingsPage.AI.route) { AiScreen(viewModel, current.isConnected, dropUnlessResumed { back() }) }
    composable(AccountPage.PROFILE.route) { ProfileScreen(viewModel, current, dropUnlessResumed { back() }) }
    composable(AccountPage.ADMIN.route) {
        AdminScreen(dropUnlessResumed { back() }) { navigation.navigate(it.route) { launchSingleTop = true } }
    }
    composable(AdminPage.REGISTRATIONS.route) { AdminRegistrationsScreen(viewModel, dropUnlessResumed { back() }) }
    composable(AdminPage.USERS.route) { UsersScreen(viewModel, dropUnlessResumed { back() }) }
    composable(AdminPage.OIDC.route) { AdminOidcScreen(viewModel, dropUnlessResumed { back() }) }
    composable(AdminPage.SMTP.route) { AdminSmtpScreen(viewModel, dropUnlessResumed { back() }) }
    composable(AdminPage.NOTIFICATIONS.route) { AdminNotificationsScreen(viewModel, dropUnlessResumed { back() }) }
    composable(AdminPage.SECURITY.route) { AdminSecurityScreen(viewModel, dropUnlessResumed { back() }) }
    composable(AdminPage.MAINTENANCE.route) { AdminMaintenanceScreen(viewModel, dropUnlessResumed { back() }) }
    composable(AdminPage.BACKUP.route) { AdminBackupScreen(viewModel, dropUnlessResumed { back() }) }
    composable(SettingsPage.CURRENCIES.route) { CurrenciesScreen(viewModel, current, dropUnlessResumed { back() }) }
    composable(SettingsPage.SEARCH.route) { SearchKeyScreen(viewModel, dropUnlessResumed { back() }) }
    composable(SettingsPage.THEME.route) { ThemeScreen(viewModel, current, dropUnlessResumed { back() }) }
    composable(SettingsPage.DISPLAY.route) { DisplayScreen(viewModel, current.display, dropUnlessResumed { back() }) }
    composable(SettingsPage.DATA.route) { DataScreen(viewModel, current.isConnected, dropUnlessResumed { back() }) }
    composable("brick_breaker") { BrickBreakerScreen(dropUnlessResumed { back() }) }
    composable(SettingsPage.CONNECTION.route) {
        ConnectionScreen(
            viewModel, current, dropUnlessResumed { back() },
            onConnect = { navigation.navigate("connect") { launchSingleTop = true } },
        )
    }
    composable(SettingsPage.ABOUT.route) {
        AboutScreen(
            dropUnlessResumed { back() },
            onGame = { navigation.navigate("brick_breaker") { launchSingleTop = true } },
        )
    }
    composable(SettingsPage.BUDGET.route) { BudgetScreen(viewModel, current, dropUnlessResumed { back() }) }
    composable(SettingsPage.PAYMENT_METHODS.route) { PaymentMethodsScreen(viewModel, dropUnlessResumed { back() }) }
}

/** The row in the settings list that a page opened from, for the one highlighted. */
private fun listedRoute(route: String): String? = when {
    route == "channels" -> SettingsPage.NOTIFICATIONS.route
    route == "connect" || route == "sign-in" -> SettingsPage.CONNECTION.route
    route == "brick_breaker" -> SettingsPage.ABOUT.route
    AdminPage.entries.any { it.route == route } -> AccountPage.ADMIN.route
    route == "pane-empty" -> null
    else -> route
}

/** Keeps lines of text and rows a readable length on a tablet, centred on the page. */
@Composable
private fun ReadableWidth(modifier: Modifier = Modifier, max: Dp = 840.dp, content: @Composable () -> Unit) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = max).fillMaxSize()) { content() }
    }
}
