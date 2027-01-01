package com.wallosapp.android.data

import com.wallosapp.core.Usage
import com.wallosapp.core.WidgetChoice
import com.wallosapp.core.toJson
import com.wallosapp.core.widgetLayout
import com.wallosapp.core.UPCOMING_LIMITS
import com.wallosapp.core.UPCOMING_KEY
import com.wallosapp.core.DisplaySettings
import com.wallosapp.core.Display
import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.wallosapp.core.Budget
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

private val Context.dataStore by preferencesDataStore("settings")

data class AppSettings(
    /** Set once, at first launch. */
    val mainCurrencyCode: String?,
    val budget: Budget = Budget(),
    val sort: String? = null,
    /** The subscriptions page as cards in a grid, not a list. */
    val gridView: Boolean = false,
    /** The web app's display settings; the server's while connected. */
    val display: DisplaySettings = DisplaySettings(),
    /** The device's own currency and budget, whichever mode is on. */
    val localCurrencyCode: String? = null,
    val localBudget: Budget = Budget(),
    /** Where standalone mode fetches exchange rates from, if anywhere. */
    val rateProvider: Int? = null,
    val encryptedRateKey: String? = null,
    /** Standalone mode's SerpAPI key; a server keeps its own. */
    val encryptedSearchKey: String? = null,
    /** The day rates were last fetched. */
    val ratesUpdated: String? = null,
    /** APILayer's allowance as its last answer gave it. */
    val rateUsage: Usage? = null,
    /** Names of the theme choices; null for the defaults. */
    val themeMode: String? = null,
    val accent: String? = null,
    /** The custom colours last saved, kept while another theme is on. */
    val customColors: String? = null,
    /** How long before a payment, unless a subscription says otherwise. */
    val notifyDays: Int = 1,
    /** When reminders arrive, in minutes after midnight. */
    val notifyMinute: Int = 9 * 60,
    /** The day reminders were last looked at, so each goes out once. */
    val lastReminded: String? = null,
    /** Set in connected mode; currency, budget and notice days are then the server's. */
    val serverUrl: String? = null,
    val encryptedKey: String? = null,
    /** Extra headers for the server, if it needs any. */
    val encryptedHeaders: String? = null,
    /** Of the server last disconnected from, to save typing it again. */
    val lastServerUrl: String? = null,
    /** Its extra headers, encrypted: kept with the address when signing out. */
    val lastServerHeaders: String? = null,
    /** When the copy of the server was last refreshed, in epoch milliseconds. */
    val lastSync: Long? = null,
) {
    val weekStartsSunday get() = Display.WEEK_STARTS_SUNDAY in display
    val removeBackground get() = Display.REMOVE_BACKGROUND in display
    val monthlyBudget get() = budget.monthly
    val isConnected get() = serverUrl != null
    val isSetUp get() = mainCurrencyCode != null
}

class SettingsStore(private val context: Context) {
    private val mainCurrency = stringPreferencesKey("main_currency")

    private val budget = doublePreferencesKey("monthly_budget")
    private val sort = stringPreferencesKey("sort")
    private val gridView = booleanPreferencesKey("grid_view")
    // One switch each for the device and, apart from it, for the server.
    private fun displayKey(setting: Display, server: Boolean) =
        booleanPreferencesKey(if (server) "server_${setting.key}" else setting.key)
    private val upcoming = intPreferencesKey(UPCOMING_KEY)
    private val serverUpcoming = intPreferencesKey("server_$UPCOMING_KEY")
    private val widgets = stringPreferencesKey("dashboard_widgets")
    private val serverWidgets = stringPreferencesKey("server_dashboard_widgets")
    // The rest of the device's budget; the name is from when only imports set it.
    private val budgetDetails = stringPreferencesKey("imported_budget")
    private val rateProvider = intPreferencesKey("rate_provider")
    private val rateKey = stringPreferencesKey("rate_key")
    private val searchKey = stringPreferencesKey("search_key")
    private val ratesUpdated = stringPreferencesKey("rates_updated")
    private val rateUsed = intPreferencesKey("rate_used")
    private val rateLimit = intPreferencesKey("rate_limit")
    private val themeMode = stringPreferencesKey("theme_mode")
    private val accent = stringPreferencesKey("accent")
    private val customColors = stringPreferencesKey("custom_colors")
    private val notifyDays = intPreferencesKey("notify_days")
    private val notifyMinute = intPreferencesKey("notify_minute")
    private val lastReminded = stringPreferencesKey("last_reminded")
    // The server's values are kept apart, so disconnecting finds the device's own again.
    private val serverUrl = stringPreferencesKey("server_url")
    private val serverKey = stringPreferencesKey("server_key")
    private val serverHeaders = stringPreferencesKey("server_headers")
    private val serverCurrency = stringPreferencesKey("server_currency")
    private val serverBudget = stringPreferencesKey("server_budget_json")
    private val serverNotifyDays = intPreferencesKey("server_notify_days")
    private val lastSync = longPreferencesKey("last_sync")
    private val lastServerUrl = stringPreferencesKey("last_server_url")
    private val lastServerHeaders = stringPreferencesKey("last_server_headers")
    private val pendingSignIn = stringPreferencesKey("pending_sign_in")

    val settings: Flow<AppSettings> = context.dataStore.data.map {
        val connected = it[serverUrl] != null
        val own = parse(it[budgetDetails]).copy(monthly = it[budget])
        AppSettings(
            mainCurrencyCode = if (connected) it[serverCurrency] else it[mainCurrency],
            budget = if (connected) parse(it[serverBudget]) else own,
            sort = it[sort],
            gridView = it[gridView] == true,
            display = DisplaySettings(
                // Until chosen, a standalone app has logo backgrounds removed and logos given a version for
                // each theme, which a server leaves off for a new account.
                on = Display.entries.filter { setting ->
                    it[displayKey(setting, connected)] ?: (!connected && setting == Display.REMOVE_BACKGROUND)
                }.toSet(),
                upcoming = (if (connected) it[serverUpcoming] else it[upcoming]) ?: UPCOMING_LIMITS.first(),
                widgets = layout(if (connected) it[serverWidgets] else it[widgets]),
            ),
            localCurrencyCode = it[mainCurrency],
            localBudget = own,
            rateProvider = it[rateProvider],
            encryptedRateKey = it[rateKey],
            encryptedSearchKey = it[searchKey],
            ratesUpdated = it[ratesUpdated],
            rateUsage = it[rateLimit]?.let { limit -> Usage(it[rateUsed] ?: 0, limit) },
            themeMode = it[themeMode],
            accent = it[accent],
            customColors = it[customColors],
            notifyDays = (if (connected) it[serverNotifyDays] else it[notifyDays]) ?: 1,
            notifyMinute = it[notifyMinute] ?: (9 * 60),
            lastReminded = it[lastReminded],
            serverUrl = it[serverUrl],
            encryptedKey = it[serverKey],
            encryptedHeaders = it[serverHeaders],
            lastServerUrl = it[lastServerUrl],
            lastServerHeaders = it[lastServerHeaders],
            lastSync = it[lastSync],
        )
    }

    private fun layout(json: String?) =
        widgetLayout(json?.let { runCatching { Json.parseToJsonElement(it) }.getOrNull() })

    private fun parse(json: String?) =
        Budget.fromJson(json?.let { runCatching { Json.parseToJsonElement(it) as? JsonObject }.getOrNull() })

    /** The device's own budget. */
    suspend fun setBudget(value: Budget) {
        context.dataStore.edit {
            val monthly = value.monthly
            if (monthly == null || monthly <= 0) it.remove(budget) else it[budget] = monthly
            it[budgetDetails] = value.toJson().toString()
        }
    }

    suspend fun setMainCurrency(code: String) {
        context.dataStore.edit {
            it[mainCurrency] = code
            it.remove(ratesUpdated)
        }
    }

    suspend fun setRateSource(provider: Int?, encryptedKey: String?) {
        context.dataStore.edit {
            if (provider == null) it.remove(rateProvider) else it[rateProvider] = provider
            if (encryptedKey == null) it.remove(rateKey) else it[rateKey] = encryptedKey
            it.remove(rateUsed)
            it.remove(rateLimit)
            it.remove(ratesUpdated)
        }
    }

    suspend fun setRateUsage(usage: Usage) {
        context.dataStore.edit {
            it[rateUsed] = usage.used
            it[rateLimit] = usage.total
        }
    }

    suspend fun setSearchKey(encrypted: String?) {
        context.dataStore.edit { if (encrypted == null) it.remove(searchKey) else it[searchKey] = encrypted }
    }

    suspend fun setRatesUpdated(day: String) {
        context.dataStore.edit { it[ratesUpdated] = day }
    }

    suspend fun connect(url: String, key: String, headers: String?) {
        context.dataStore.edit {
            it[serverUrl] = url
            it[serverKey] = key
            if (headers == null) it.remove(serverHeaders) else it[serverHeaders] = headers
        }
    }

    /** A server that answered: its address and headers outlast a sign-out, and an app restart. */
    suspend fun rememberServer(url: String, headers: String?) {
        context.dataStore.edit {
            it[lastServerUrl] = url
            if (headers == null) it.remove(lastServerHeaders) else it[lastServerHeaders] = headers
        }
    }

    suspend fun setServerState(currencyCode: String, budgetJson: String, days: Int, display: DisplaySettings, at: Long) {
        context.dataStore.edit {
            Display.entries.forEach { setting -> it[displayKey(setting, true)] = setting in display }
            it[serverUpcoming] = display.upcoming
            it[serverWidgets] = display.widgets.toJson().toString()
            it[serverCurrency] = currencyCode
            it[serverBudget] = budgetJson
            it[serverNotifyDays] = days
            it[lastSync] = at
        }
    }

    /** A sign-in left for the browser, encrypted; it must outlive the app's process. */
    suspend fun setPendingSignIn(encrypted: String) {
        context.dataStore.edit { it[pendingSignIn] = encrypted }
    }

    suspend fun pendingSignIn(): String? = context.dataStore.data.first()[pendingSignIn]

    suspend fun clearPendingSignIn() {
        context.dataStore.edit { it.remove(pendingSignIn) }
    }

    /** Back to the first launch. */
    suspend fun clear() {
        context.dataStore.edit { it.clear() }
    }

    suspend fun disconnect() {
        context.dataStore.edit {
            it[serverUrl]?.let { url ->
                it[lastServerUrl] = url
                it[serverHeaders]?.let { headers -> it[lastServerHeaders] = headers } ?: it.remove(lastServerHeaders)
            }
            listOf(serverUrl, serverKey, serverHeaders, serverCurrency, serverBudget, serverNotifyDays, serverUpcoming, serverWidgets, lastSync)
                .forEach { key -> it.remove(key) }
            Display.entries.forEach { setting -> it.remove(displayKey(setting, true)) }
        }
    }

    suspend fun setReminderTime(minute: Int) {
        context.dataStore.edit { it[notifyMinute] = minute }
    }

    suspend fun setTheme(mode: String, accentName: String) {
        context.dataStore.edit {
            it[themeMode] = mode
            it[accent] = accentName
            if (accentName.startsWith("CUSTOM ")) it[customColors] = accentName
        }
    }

    suspend fun setReminders(days: Int, minute: Int) {
        context.dataStore.edit {
            it[notifyDays] = days
            it[notifyMinute] = minute
        }
    }

    suspend fun setLastReminded(day: String) {
        context.dataStore.edit { it[lastReminded] = day }
    }

    /** Standalone mode; a connected server keeps its own. */
    suspend fun setDisplay(setting: Display, on: Boolean) {
        context.dataStore.edit { it[displayKey(setting, false)] = on }
    }

    /** Standalone mode, likewise. */
    suspend fun setUpcoming(limit: Int) {
        context.dataStore.edit { it[upcoming] = limit }
    }

    /** Standalone mode, likewise. */
    suspend fun setWidgets(choices: List<WidgetChoice>) {
        context.dataStore.edit { it[widgets] = choices.toJson().toString() }
    }

    suspend fun setSort(order: String) {
        context.dataStore.edit { it[sort] = order }
    }

    suspend fun setGridView(grid: Boolean) {
        context.dataStore.edit { it[gridView] = grid }
    }

    suspend fun completeStandaloneSetup(currencyCode: String) {
        context.dataStore.edit { it[mainCurrency] = currencyCode }
    }
}
