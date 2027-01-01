package com.wallosapp.android.ui

import com.wallosapp.core.restoreDatabase
import com.wallosapp.core.backUpDatabase
import android.provider.DocumentsContract
import com.wallosapp.core.account
import com.wallosapp.core.ai
import com.wallosapp.core.translateCategories
import com.wallosapp.core.rateUsage
import com.wallosapp.core.googleSearchUsage
import com.wallosapp.core.Usage
import kotlinx.coroutines.NonCancellable
import com.wallosapp.core.deleteAccount
import java.time.Instant
import com.wallosapp.core.subscriptionsJson
import com.wallosapp.core.subscriptionsCsv
import com.wallosapp.core.calendarFile
import com.wallosapp.core.LogoHit
import com.wallosapp.core.LogoSource
import com.wallosapp.core.searchLogos
import com.wallosapp.core.googleSearchConfigured
import com.wallosapp.core.setGoogleSearchKey
import kotlinx.coroutines.CancellationException
import com.wallosapp.core.Display
import com.wallosapp.core.WidgetChoice
import android.app.Application
import android.net.Uri
import androidx.work.ExistingWorkPolicy
import com.wallosapp.android.scheduleReminders
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.wallosapp.android.WallosApplication
import com.wallosapp.android.data.AppSettings
import com.wallosapp.android.data.Category
import com.wallosapp.android.data.Currency
import com.wallosapp.android.data.Folder
import com.wallosapp.android.data.Member
import com.wallosapp.android.data.PaymentMethod
import com.wallosapp.android.data.RemoteStore
import com.wallosapp.android.data.Secrets
import com.wallosapp.android.data.SubscriptionStore
import com.wallosapp.android.data.SyncState
import com.wallosapp.android.data.Subscription
import com.wallosapp.android.data.SubscriptionDetails
import com.wallosapp.core.BACKUP_MAX_BYTES
import com.wallosapp.core.BackupException
import com.wallosapp.core.Budget
import com.wallosapp.core.BulkAction
import com.wallosapp.core.RateException
import com.wallosapp.core.RateProvider
import com.wallosapp.core.Header
import com.wallosapp.core.ImportResult
import com.wallosapp.core.ServerException
import com.wallosapp.core.WallosServer
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The files the subscription list can be written to. */
enum class ListFormat(val mime: String, val fileName: String) {
    JSON("application/json", "subscriptions.json"),
    CSV("text/csv", "subscriptions.csv"),
    CALENDAR("text/calendar", "subscriptions.ics"),
}

sealed interface DataNotice {
    data object Exported : DataNotice
    data class Imported(val result: ImportResult) : DataNotice
    data class Failed(val reason: String?) : DataNotice
    data class Server(val error: ServerException) : DataNotice
}

class RateState(
    val provider: RateProvider? = null,
    val busy: Boolean = false,
    val problem: RateException? = null,
    val serverProblem: ServerException? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
sealed interface BrowserReturn {
    data object Working : BrowserReturn
    class Failed(val error: ServerException) : BrowserReturn
}

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as WallosApplication
    private val stores = app.stores.shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)
    private suspend fun store() = stores.first()
    private suspend fun remote() = store() as? RemoteStore

    private fun <T> fromStore(initial: T, read: (SubscriptionStore) -> Flow<T>): StateFlow<T> =
        stores.flatMapLatest(read).state(initial)

    val sync: StateFlow<SyncState> =
        stores.flatMapLatest { (it as? RemoteStore)?.state ?: flowOf(SyncState()) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, SyncState())

    /** For what only a server has, which is read when shown and not kept on the phone. */
    suspend fun <T> onServer(call: (WallosServer) -> T): T {
        val remote = remote() ?: throw ServerException(ServerException.Problem.UNREACHABLE)
        return withContext(Dispatchers.IO) { call(remote.server) }
    }

    private val writeFailure = MutableStateFlow<ServerException?>(null)
    /** A change the server did not take, until dismissed. */
    val failure = writeFailure.asStateFlow()

    fun dismissFailure() {
        writeFailure.value = null
    }

    /** Null while loading. */
    val settings: StateFlow<AppSettings?> = app.settings.settings.state(null)
    val subscriptions: StateFlow<List<SubscriptionDetails>?> by lazy { fromStore<List<SubscriptionDetails>?>(null) { it.subscriptions } }
    val currencies by lazy { fromStore(emptyList()) { it.currencies } }
    val categories by lazy { fromStore(emptyList()) { it.categories } }
    val paymentMethods by lazy { fromStore(emptyList()) { it.paymentMethods } }
    val usedCategoryIds by lazy { fromStore(emptyList()) { it.usedCategoryIds } }
    val members by lazy { fromStore(emptyList()) { it.members } }
    val folders by lazy { fromStore(emptyList()) { it.folders } }
    val costHistory by lazy { fromStore(emptyList()) { it.costHistory } }

    private val notice = MutableStateFlow<DataNotice?>(null)
    /** The outcome of the last export or import, until dismissed. */
    val dataNotice = notice.asStateFlow()

    private val currentDay = MutableStateFlow(LocalDate.now())
    val today = currentDay.asStateFlow()

    private fun <T> Flow<T>.state(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    /** The day may have changed while the app was in the background. */
    fun refresh() = launch {
        currentDay.value = LocalDate.now()
        store().rollForward()
        syncNow()
        if (remote() == null) app.recordCost()
        // A failure here is not worth interrupting for; the currencies page says when rates are from.
        if (remote() == null) runCatching { app.updateLocalRates(force = false) }
    }

    private val rates = MutableStateFlow(RateState())
    /** The exchange rate provider of the current mode. */
    val rateState = rates.asStateFlow()

    fun loadRateProvider() = launch {
        val remote = remote()
        rates.value = if (remote == null) {
            RateState(RateProvider.fromId(app.settings.settings.first().rateProvider))
        } else {
            try {
                RateState(withContext(Dispatchers.IO) { remote.server.rateProvider() })
            } catch (error: ServerException) {
                RateState(serverProblem = error)
            }
        }
    }

    /** Chooses where rates come from, then fetches them. */
    fun setRateSource(provider: RateProvider?, key: String) = launch {
        val remote = remote()
        rates.value = RateState(provider, busy = true)
        try {
            if (remote == null) {
                app.settings.setRateSource(provider?.id, key.takeIf { provider?.needsKey == true }?.let(Secrets::encrypt))
            } else {
                withContext(Dispatchers.IO) { remote.server.setRateProvider(provider, key) }
            }
        } catch (error: ServerException) {
            rates.value = RateState(serverProblem = error)
            return@launch
        }
        if (provider == null) rates.value = RateState() else fetch(provider)
    }

    fun updateRates() = launch { rates.value.provider?.let { fetch(it) } }

    private suspend fun fetch(provider: RateProvider) {
        rates.value = RateState(provider, busy = true)
        rates.value = try {
            remote()?.updateRates() ?: app.updateLocalRates(force = true)
            RateState(provider)
        } catch (error: ServerException) {
            RateState(provider, serverProblem = error)
        } catch (error: RateException) {
            RateState(provider, problem = error)
        }
    }

    /** Totals, rates and reminders are in this currency from now on. */
    fun makeMain(currency: Currency) = change {
        if (it is RemoteStore) {
            it.makeMain(currency)
        } else {
            app.localStore.makeMain(currency)
            app.settings.setMainCurrency(currency.code)
            runCatching { app.updateLocalRates(force = true) }
        }
    }

    private val copyOffer = MutableStateFlow(false)
    /** Set after connecting when the device has data the server could be given. */
    val offerCopy = copyOffer.asStateFlow()

    fun dismissCopyOffer() {
        copyOffer.value = false
    }

    suspend fun hasLocalData() = app.hasLocalData()

    /** Replaces the connected account's data with the device's own. */
    fun copyToServer() = launch {
        copyOffer.value = false
        val remote = remote() ?: return@launch
        notice.value = try {
            val text = app.backup.export()
            val added = withContext(Dispatchers.IO) { remote.server.import(text) }
            remote.sync()
            DataNotice.Imported(ImportResult(added))
        } catch (error: ServerException) {
            DataNotice.Server(error)
        }
    }

    /** Does nothing in standalone mode. */
    fun syncNow() = launch { remote()?.sync() }

    /** Returns when the server has answered; throws what went wrong. */
    suspend fun connect(address: String, key: String, headers: List<Header>) = connecting {
        app.connect(address, key, headers)
        true
    }

    /** The same with a password. */
    suspend fun signIn(address: String, username: String, password: String, totpCode: String, headers: List<Header>) =
        connecting {
            app.signIn(address, username, password, totpCode, headers)
            true
        }

    fun headersOf(current: AppSettings) = app.headersOf(current)

    fun savedHeadersOf(current: AppSettings) = app.savedHeadersOf(current)

    suspend fun register(address: String, headers: List<Header>, registration: com.wallosapp.core.Registration) =
        app.register(address, headers, registration)

    suspend fun changeConnection(address: String, headers: List<Header>) = app.changeConnection(address, headers)

    suspend fun loginOptions(address: String, headers: List<Header>) = app.loginOptions(address, headers)

    /** The page to open in the browser. */
    suspend fun startBrowserSignIn(address: String, headers: List<Header>) = app.startBrowserSignIn(address, headers)

    private val browserSignIn = MutableStateFlow<BrowserReturn?>(null)

    /** What is happening since the browser came back, if anything. */
    val returning = browserSignIn.asStateFlow()

    fun finishBrowserSignIn(link: Uri) = launch {
        browserSignIn.value = BrowserReturn.Working
        browserSignIn.value = try {
            connecting { app.finishBrowserSignIn(link.getQueryParameter("code"), link.getQueryParameter("state")) }
            null
        } catch (error: ServerException) {
            BrowserReturn.Failed(error)
        }
    }

    fun dismissBrowserSignIn() {
        browserSignIn.value = null
    }

    /** A standalone app's AI settings and recommendations; null while loading. */
    val localAi: StateFlow<com.wallosapp.core.Ai?> by lazy { app.localAi.ai.state(null) }

    fun saveLocalAi(providers: List<com.wallosapp.core.AiProvider>, active: Int) = launch { app.localAi.save(providers, active) }

    fun deleteLocalRecommendation(id: Int) = launch { app.localAi.deleteRecommendation(id) }

    suspend fun localAiModels(type: com.wallosapp.core.AiType, key: String, host: String, id: Int): List<String> =
        withContext(Dispatchers.IO) {
            val usable = key.ifEmpty { app.localAi.keyFor(id, type, host.trim()) }
            com.wallosapp.core.aiListModels(type, host.trim(), usable)
        }

    /**
     * Asks the provider in use about the active subscriptions and keeps what it
     * answers. Throws [com.wallosapp.core.AiException]. In the view model's
     * scope, so leaving the page does not cut it off.
     */
    suspend fun generateLocalRecommendations(languageName: String) {
        val found = viewModelScope.async {
            val (provider, key) = app.localAi.active()
                ?: throw com.wallosapp.core.AiException(com.wallosapp.core.AiException.Reason.SETTINGS)
            val items = subscriptions.value.orEmpty().filter { !it.subscription.inactive }.map {
                com.wallosapp.core.AiSubscription(
                    name = it.subscription.name, price = it.subscription.price, currencyCode = it.currency.code,
                    cycle = it.subscription.cycle, frequency = it.subscription.frequency,
                    category = it.categories.joinToString(", ") { category -> category.name }.ifEmpty { "Uncategorized" },
                    payer = it.payers.firstOrNull()?.name ?: "Unknown",
                )
            }
            val prompt = com.wallosapp.core.aiPrompt(items, languageName)
            val answer = withContext(Dispatchers.IO) {
                com.wallosapp.core.aiRecommend(provider.type, provider.model, provider.host, key, prompt)
            }
            app.localAi.replaceRecommendations(answer)
        }
        found.await()
    }

    fun reset() = launch {
        copyOffer.value = false
        app.reset()
    }

    /**
     * Runs [connect], which says whether it connected. The offer to put this
     * device's data on the server is for a new connection only: after signing in
     * again, accepting it would undo whatever changed on the server since.
     */
    private suspend fun connecting(connect: suspend () -> Boolean) {
        val already = app.settings.settings.first().isConnected
        if (connect() && !already && app.hasLocalData()) copyOffer.value = true
    }

    fun disconnect() = launch { app.disconnect() }

    suspend fun replaceApiKey(password: String) = app.replaceApiKey(password)

    /** Deletes the account on the server, then leaves it. Throws what the server refused with. */
    suspend fun deleteAccount(id: Int, password: String) {
        onServer { it.deleteAccount(id, password) }
        withContext(NonCancellable) { app.disconnect() }
    }

    fun setUp(currencyCode: String, ownerName: String) = launch {
        app.localStore.seed(currencyCode, ownerName)
        app.settings.completeStandaloneSetup(currencyCode)
    }

    /** False when a server did not take it, so the form can keep what was typed. */
    suspend fun save(subscription: Subscription, categoryIds: Set<Long>, payerIds: Set<Long>): Boolean =
        // In the view model's scope, so leaving the screen does not cut it off.
        viewModelScope.async {
            attempt(shown = false) {
                val store = store()
                store.save(if (store is RemoteStore) subscription else themed(subscription), categoryIds, payerIds)
                store.rollForward()
                pruneImages()
            }
        }.await()

    fun bulk(ids: Set<Long>, action: BulkAction) = change {
        it.bulk(ids, action)
        if (action == BulkAction.Delete) pruneImages()
    }

    fun delete(id: Long) = change {
        it.delete(id)
        pruneImages()
    }

    fun saveMember(member: Member) = change { it.saveMember(member) }
    fun deleteMember(member: Member) = change { it.deleteMember(member) }
    fun saveFolder(folder: Folder) = change { it.saveFolder(folder) }

    /** Each answers whether it took, so the list can go back if not. */
    suspend fun orderCategories(categories: List<Category>) = kept { it.orderCategories(categories) }
    suspend fun orderPaymentMethods(methods: List<PaymentMethod>) = kept { it.orderPaymentMethods(methods) }
    suspend fun orderFolders(folders: List<Folder>) = kept { it.orderFolders(folders) }

    // In the view model's scope, so leaving the screen does not cut it off.
    private suspend fun kept(block: suspend (SubscriptionStore) -> Unit): Boolean =
        viewModelScope.async { attempt { block(store()) } }.await()
    fun deleteFolder(folder: Folder) = change { it.deleteFolder(folder) }

    private suspend fun pruneImages() = withContext(Dispatchers.IO) { app.pruneImages() }

    private val working = MutableStateFlow(0)

    /** Whether a change is on its way to wherever it is kept, for the app to say so while it takes a while. */
    val busy: StateFlow<Boolean> by lazy { working.map { it > 0 }.stateIn(viewModelScope, SharingStarted.Eagerly, false) }

    /** [shown] is false where the screen has its own sign of progress, such as the save button. */
    private suspend fun attempt(shown: Boolean = true, block: suspend () -> Unit): Boolean {
        if (shown) working.update { it + 1 }
        return try {
            block()
            true
        } catch (error: ServerException) {
            writeFailure.value = error
            false
        } finally {
            if (shown) working.update { it - 1 }
        }
    }

    private fun change(block: suspend (SubscriptionStore) -> Unit) = launch { attempt { block(store()) } }

    fun logoFile(name: String) = app.logos.file(name)

    /** Stores a picture from the device; null when it cannot be used. */
    suspend fun importLogo(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching { app.contentResolver.openInputStream(uri)?.use { app.logos.save(it.readBytes(), trim = true) } }.getOrNull()
    }

    /** The sources to search: Google only where there is a key for it. */
    suspend fun logoSources(): List<LogoSource> {
        val google = runCatching { googleSearchConfigured() }.getOrDefault(false)
        return LogoSource.entries.filter { it != LogoSource.GOOGLE || google }
    }

    /** One source's results. A server does the web searches for the app. */
    suspend fun searchLogos(source: LogoSource, term: String): Result<List<LogoHit>> = resultOf {
        val remote = remote()
        if (remote != null && !source.isCollection) {
            withContext(Dispatchers.IO) { remote.server.searchLogos(source, term) }
        } else {
            val key = app.settings.settings.first().encryptedSearchKey?.let(Secrets::decrypt).orEmpty()
            app.icons.search(source, term, key)
        }
    }

    suspend fun googleSearchConfigured(): Boolean {
        val remote = remote() ?: return app.settings.settings.first().encryptedSearchKey != null
        return withContext(Dispatchers.IO) { remote.server.googleSearchConfigured() }
    }

    /** Stores a SerpAPI key that SerpAPI accepts; an empty one removes it. */
    suspend fun setGoogleSearchKey(key: String): Result<Unit> = resultOf {
        val remote = remote()
        if (remote != null) {
            withContext(Dispatchers.IO) { remote.server.setGoogleSearchKey(key) }
        } else {
            if (key.isNotEmpty()) app.icons.checkKey(key)
            app.settings.setSearchKey(key.takeIf { it.isNotEmpty() }?.let(Secrets::encrypt))
        }
    }

    /** This month's SerpAPI searches; null without a key or when it cannot be asked. */
    suspend fun googleSearchUsage(): Usage? = resultOf {
        val remote = remote()
        if (remote != null) {
            withContext(Dispatchers.IO) { remote.server.googleSearchUsage() }
        } else {
            app.settings.settings.first().encryptedSearchKey?.let(Secrets::decrypt)?.let { app.icons.usage(it) }
        }
    }.getOrNull()

    /** APILayer's allowance; a server notes its own at each rate update. */
    suspend fun rateUsage(): Usage? = resultOf {
        val remote = remote()
        if (remote != null) withContext(Dispatchers.IO) { remote.server.rateUsage() } else app.settings.settings.first().rateUsage
    }.getOrNull()

    /** Whether the server can put the category names in the account's language. */
    suspend fun canTranslateCategories(): Boolean = resultOf {
        onServer { server ->
            val ai = server.ai()
            ai.enabled && !ai.providers.getOrNull(ai.active)?.model.isNullOrEmpty() && server.account().language != "en"
        }
    }.getOrDefault(false)

    /** Throws what the server refused with. */
    suspend fun translateCategories() {
        val remote = remote() ?: return
        withContext(Dispatchers.IO) { remote.server.translateCategories() }
        remote.sync()
    }

    /** Writes the server's backup where the file picker said; nothing is left there on failure. */
    suspend fun backUpDatabase(password: String, uri: Uri): Result<Unit> = resultOf {
        val remote = remote() ?: return@resultOf
        withContext(Dispatchers.IO) {
            try {
                app.contentResolver.openOutputStream(uri, "wt")!!.use { remote.server.backUpDatabase(password, it) }
            } catch (error: Exception) {
                runCatching { DocumentsContract.deleteDocument(app.contentResolver, uri) }
                throw error
            }
        }
    }

    suspend fun restoreDatabase(password: String, uri: Uri): Result<Unit> = resultOf {
        val remote = remote() ?: return@resultOf
        withContext(Dispatchers.IO) {
            app.contentResolver.openInputStream(uri)!!.use { remote.server.restoreDatabase(password, it) }
        }
        // The backup may not know the key in use; syncing says so.
        remote.sync()
    }

    /** [runCatching] that lets a cancelled search stay cancelled. */
    private suspend fun <T> resultOf(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        Result.failure(error)
    }

    /** A picture from the search, which is where the web app removes backgrounds. */
    suspend fun downloadLogo(hit: LogoHit): String? {
        val remove = app.settings.settings.first().removeBackground
        return app.icons.download(hit.downloads) { app.logos.save(it, trim = true, removeBackground = remove) }
    }

    /**
     * Standalone mode's themed version of a newly chosen logo, made under the same
     * setting as on a server, which makes its own.
     */
    private suspend fun themed(subscription: Subscription): Subscription {
        val logo = subscription.logo ?: return subscription
        val previous = subscriptions.value?.firstOrNull { it.subscription.id == subscription.id }?.subscription
        if (previous?.logo == logo || !app.settings.settings.first().removeBackground) return subscription
        val (color, variant) = withContext(Dispatchers.IO) { app.logos.themedVariant(logo) } ?: return subscription
        return subscription.copy(logoTextColor = color, logoVariant = variant)
    }

    fun export(uri: Uri) = launch {
        notice.value = try {
            val server = remote()?.server
            val text = if (server == null) app.backup.export() else withContext(Dispatchers.IO) { server.export() }
            withContext(Dispatchers.IO) {
                // "wt" truncates a file that is being replaced.
                app.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
            }
            DataNotice.Exported
        } catch (error: ServerException) {
            DataNotice.Server(error)
        } catch (error: IOException) {
            DataNotice.Failed(null)
        }
    }

    /** The list alone, for a spreadsheet or a calendar; not something to import. */
    fun exportList(uri: Uri, format: ListFormat) = launch {
        val items = store().subscriptions.first().map { it.exportItem() }
        val text = when (format) {
            ListFormat.JSON -> subscriptionsJson(items)
            ListFormat.CSV -> subscriptionsCsv(items)
            ListFormat.CALENDAR -> calendarFile(items, app.settings.settings.first().notifyDays, Instant.now(), remote()?.server?.baseUrl)
        }
        notice.value = try {
            withContext(Dispatchers.IO) { app.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } }
            DataNotice.Exported
        } catch (error: IOException) {
            DataNotice.Failed(null)
        }
    }

    fun import(uri: Uri) = launch {
        notice.value = try {
            val text = withContext(Dispatchers.IO) {
                app.contentResolver.openInputStream(uri)!!.use { input ->
                    // One byte over the limit is enough to know it is too large.
                    val bytes = ByteArrayOutputStream()
                    val buffer = ByteArray(64 * 1024)
                    while (bytes.size() <= BACKUP_MAX_BYTES) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        bytes.write(buffer, 0, read)
                    }
                    bytes.toString(Charsets.UTF_8.name())
                }
            }
            val remote = remote()
            val result = if (remote == null) {
                app.backup.import(text).also { app.localStore.rollForward() }
            } else {
                val added = withContext(Dispatchers.IO) { remote.server.import(text) }
                remote.sync()
                ImportResult(added)
            }
            DataNotice.Imported(result)
        } catch (error: ServerException) {
            DataNotice.Server(error)
        } catch (error: BackupException) {
            DataNotice.Failed(error.message)
        } catch (error: IOException) {
            DataNotice.Failed(null)
        }
    }

    private val openRequest = MutableStateFlow<Long?>(null)
    /** A subscription a tapped reminder asks to show. */
    val subscriptionToOpen = openRequest.asStateFlow()

    /** Sends today's reminders if they are still outstanding, for instance once allowed. */
    fun checkReminders() = launch {
        val current = app.settings.settings.first()
        if (current.isSetUp) scheduleReminders(app, current, ExistingWorkPolicy.REPLACE)
    }

    fun requestOpen(id: Long) {
        openRequest.value = id
    }

    fun openHandled() {
        openRequest.value = null
    }

    fun setTheme(mode: String, accent: String) = launch { app.settings.setTheme(mode, accent) }

    fun setReminders(days: Int, minute: Int) = launch {
        val remote = remote()
        if (remote == null) {
            app.settings.setReminders(days, minute)
        } else {
            app.settings.setReminderTime(minute)
            if (days != app.settings.settings.first().notifyDays) attempt { remote.setNotifyDays(days) }
        }
        scheduleReminders(app, app.settings.settings.first(), ExistingWorkPolicy.REPLACE)
    }

    fun dismissNotice() {
        notice.value = null
    }
    fun clone(id: Long) = change { it.clone(id) }
    fun saveCategory(category: Category) = change { it.saveCategory(category) }
    fun deleteCategory(category: Category) = change { it.deleteCategory(category) }
    fun savePaymentMethod(method: PaymentMethod) = change { it.savePaymentMethod(method) }
    fun deletePaymentMethod(method: PaymentMethod) = change { it.deletePaymentMethod(method) }
    fun setRate(currency: Currency, rate: Double?) = change { it.setRate(currency, rate) }
    fun saveCurrency(currency: Currency) = change { it.saveCurrency(currency) }
    fun deleteCurrency(currency: Currency) = change { it.deleteCurrency(currency) }
    fun setBudget(budget: Budget) = change {
        if (it is RemoteStore) it.setBudget(budget) else app.settings.setBudget(budget)
    }
    fun setSort(order: String) = launch { app.settings.setSort(order) }
    fun setGridView(grid: Boolean) = launch { app.settings.setGridView(grid) }

    fun setDisplay(setting: Display, on: Boolean) = launch {
        val remote = remote()
        if (remote == null) app.settings.setDisplay(setting, on) else attempt { remote.setDisplay(setting, on) }
        if (setting == Display.REMOVE_BACKGROUND && on) app.themeStoredLogos()
    }

    init {
        launch { app.themeStoredLogos() }
    }

    fun setUpcoming(limit: Int) = launch {
        val remote = remote()
        if (remote == null) app.settings.setUpcoming(limit) else attempt { remote.setUpcoming(limit) }
    }

    fun setWidgets(widgets: List<WidgetChoice>) = launch {
        val remote = remote()
        if (remote == null) app.settings.setWidgets(widgets) else attempt { remote.setWidgets(widgets) }
    }

    fun setPaid(id: Long, paid: Boolean) = change { it.setPaid(id, paid) }
    fun renew(id: Long) = change { it.renew(id) }

    private fun launch(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
