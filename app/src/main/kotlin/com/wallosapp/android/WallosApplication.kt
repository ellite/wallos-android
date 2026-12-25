package com.wallosapp.android

import com.wallosapp.core.Usage
import kotlinx.coroutines.NonCancellable
import com.wallosapp.core.newApiKey
import android.app.Application
import androidx.core.app.NotificationManagerCompat
import androidx.room.Room
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager
import com.wallosapp.android.data.AppSettings
import com.wallosapp.android.data.BackupService
import com.wallosapp.android.data.IconSearch
import com.wallosapp.android.data.LocalAi
import com.wallosapp.android.data.LocalSubscriptionStore
import com.wallosapp.android.data.LogoStore
import com.wallosapp.android.data.RemoteStore
import com.wallosapp.android.data.Secrets
import com.wallosapp.android.data.SettingsStore
import com.wallosapp.android.data.SubscriptionStore
import com.wallosapp.android.data.WallosDatabase
import com.wallosapp.core.BrowserSignIn
import com.wallosapp.core.Header
import com.wallosapp.core.LoginOptions
import com.wallosapp.core.RateProvider
import com.wallosapp.core.ServerClient
import com.wallosapp.core.ServerException
import com.wallosapp.core.WallosServer
import com.wallosapp.core.checkHeaders
import com.wallosapp.core.decodeHeaders
import com.wallosapp.core.encodeHeaders
import com.wallosapp.core.exchangeSignInCode
import com.wallosapp.core.fetchRates
import com.wallosapp.core.normalizeServerUrl
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class WallosApplication : Application() {
    val settings by lazy { SettingsStore(this) }
    private val database by lazy { Room.databaseBuilder(this, WallosDatabase::class.java, "wallos.db").build() }
    /** The copy of a server, apart from the device's own data. */
    private val serverDatabase by lazy { Room.databaseBuilder(this, WallosDatabase::class.java, "server.db").build() }
    val localStore by lazy { LocalSubscriptionStore(database) }
    val localAi by lazy { LocalAi(database) }
    val logos by lazy { LogoStore(this) }
    val icons by lazy { IconSearch(this) }
    val backup by lazy { BackupService(database, logos, settings) }

    private var remote: Pair<String, RemoteStore>? = null

    private suspend fun usedImages(): Set<String> =
        backup.usedImages() + serverDatabase.dao().allSubscriptions().flatMap { listOfNotNull(it.logo, it.logoVariant) } +
            serverDatabase.dao().paymentMethods().first().mapNotNull { it.icon }

    suspend fun pruneImages() = logos.prune(usedImages())

    private fun remoteStore(url: String, key: String, headers: List<Header>) =
        RemoteStore(serverDatabase, logos, settings, WallosServer(ServerClient(url, key, headers)), ::usedImages)

    @Synchronized
    private fun storeFor(current: AppSettings): SubscriptionStore {
        val url = current.serverUrl ?: return localStore
        val cacheKey = "$url ${current.encryptedKey} ${current.encryptedHeaders}"
        remote?.takeIf { it.first == cacheKey }?.let { return it.second }
        // An unreadable key leaves the copy readable; syncing then says the server refused.
        val key = current.encryptedKey?.let(Secrets::decrypt).orEmpty()
        return remoteStore(url, key, headersOf(current)).also { remote = cacheKey to it }
    }

    /** Whichever mode is on. */
    val stores: Flow<SubscriptionStore> by lazy {
        settings.settings
            .distinctUntilChanged { old, new ->
                old.serverUrl == new.serverUrl && old.encryptedKey == new.encryptedKey && old.encryptedHeaders == new.encryptedHeaders
            }
            .map(::storeFor)
    }

    suspend fun store(): SubscriptionStore = stores.first()

    /** Checks the address and key by fetching everything, and only then switches over. */
    suspend fun connect(address: String, apiKey: String, headers: List<Header>) = withContext(Dispatchers.IO) {
        val url = normalizeServerUrl(address)
        val extra = checkHeaders(headers)
        val candidate = remoteStore(url, apiKey.trim(), extra)
        val snapshot = candidate.server.snapshot()
        candidate.mirror(snapshot)
        settings.connect(
            url,
            Secrets.encrypt(apiKey.trim()),
            extra.takeIf { it.isNotEmpty() }?.let { Secrets.encrypt(encodeHeaders(it)) },
        )
    }

    /** Asks the server how one signs in; an answer means the address and headers work, and they are kept. */
    suspend fun loginOptions(address: String, headers: List<Header>): LoginOptions {
        val url = normalizeServerUrl(address)
        val extra = checkHeaders(headers)
        val options = withContext(Dispatchers.IO) { com.wallosapp.core.loginOptions(url, extra) }
        settings.rememberServer(url, extra.takeIf { it.isNotEmpty() }?.let { Secrets.encrypt(encodeHeaders(it)) })
        return options
    }

    /** Registers on the server; true when its email address has to be confirmed before signing in. */
    suspend fun register(address: String, headers: List<Header>, registration: com.wallosapp.core.Registration): Boolean =
        withContext(Dispatchers.IO) {
            com.wallosapp.core.register(normalizeServerUrl(address), checkHeaders(headers), registration)
        }

    /** The headers kept with the server last signed out of. */
    fun savedHeadersOf(current: AppSettings): List<Header> =
        decodeHeaders(current.lastServerHeaders?.let(Secrets::decrypt).orEmpty())

    /** The headers of the current connection, for editing it. */
    fun headersOf(current: AppSettings): List<Header> =
        decodeHeaders(current.encryptedHeaders?.let(Secrets::decrypt).orEmpty())

    /** A new address or new headers for the same account, with the key already held. */
    suspend fun changeConnection(address: String, headers: List<Header>) {
        val key = settings.settings.first().encryptedKey?.let(Secrets::decrypt).orEmpty()
        connect(address, key, headers)
    }

    /** [connect] with the account's own password; only the API key it yields is kept. */
    suspend fun signIn(address: String, username: String, password: String, totpCode: String, headers: List<Header>) {
        val key = withContext(Dispatchers.IO) {
            com.wallosapp.core.signIn(normalizeServerUrl(address), checkHeaders(headers), username.trim(), password, totpCode)
        }
        connect(address, key, headers)
    }

    /** Notes what the way back from the browser will need, and returns the page to open there. */
    suspend fun startBrowserSignIn(address: String, headers: List<Header>): String {
        val url = normalizeServerUrl(address)
        val extra = checkHeaders(headers)
        val signIn = BrowserSignIn.create()
        settings.setPendingSignIn(Secrets.encrypt(listOf(url, signIn.verifier, signIn.state, encodeHeaders(extra)).joinToString("\n")))
        return signIn.url(url)
    }

    /**
     * The browser is back. False when there is nothing to do: not an answer to a
     * sign-in of ours, or one that was cancelled there.
     */
    suspend fun finishBrowserSignIn(code: String?, state: String?): Boolean {
        val pending = settings.pendingSignIn()?.let(Secrets::decrypt)?.split("\n", limit = 4) ?: return false
        val (url, verifier, expected) = pending
        // Anything can send the app a link; only the one we asked for counts.
        if (state != expected) return false
        settings.clearPendingSignIn()
        if (code == null) return false
        val headers = decodeHeaders(pending.getOrElse(3) { "" })
        val key = withContext(Dispatchers.IO) { exchangeSignInCode(url, headers, code, verifier) }
        connect(url, key, headers)
        return true
    }

    /** Erases everything on this device, for a fresh start. A server keeps its data. */
    suspend fun reset() = withContext(Dispatchers.IO) {
        WorkManager.getInstance(this@WallosApplication).cancelAllWork()
        NotificationManagerCompat.from(this@WallosApplication).cancelAll()
        // Settings first: without them no screen is looking at the data.
        settings.clear()
        synchronized(this@WallosApplication) { remote = null }
        serverDatabase.clearAllTables()
        database.clearAllTables()
        logos.clear()
    }

    /**
     * Standalone mode's themed versions: made for logos added while the setting
     * was off, and dropped where the rules no longer give a logo one. The logo
     * itself stays as it is.
     */
    suspend fun themeStoredLogos() = withContext(Dispatchers.IO) {
        val current = settings.settings.first()
        if (current.isConnected) return@withContext
        val dao = database.dao()
        dao.allSubscriptions().forEach { subscription ->
            val logo = subscription.logo ?: return@forEach
            if (subscription.logoVariant != null) {
                if (logos.file(logo).isFile && !logos.hasInk(logo)) {
                    dao.update(subscription.copy(logoTextColor = null, logoVariant = null))
                }
            } else if (current.removeBackground) {
                val (color, variant) = logos.themedVariant(logo, cutOutOnly = true) ?: return@forEach
                dao.update(subscription.copy(logoTextColor = color, logoVariant = variant))
            }
        }
    }

    /** Asks the server for a new key and keeps it in place of the one in use. */
    suspend fun replaceApiKey(password: String) = withContext(Dispatchers.IO + NonCancellable) {
        val current = settings.settings.first()
        val url = current.serverUrl ?: return@withContext
        // Once the server has answered, only the new key works: it has to be stored.
        val key = (store() as RemoteStore).server.newApiKey(password)
        settings.connect(url, Secrets.encrypt(key), current.encryptedHeaders)
    }

    suspend fun disconnect() = withContext(Dispatchers.IO) {
        settings.disconnect()
        synchronized(this@WallosApplication) { remote = null }
        serverDatabase.clearAllTables()
    }

    /** Whether the device holds subscriptions of its own, which a server could be given. */
    suspend fun hasLocalData(): Boolean = database.dao().allSubscriptions().isNotEmpty()

    /**
     * Fetches standalone mode's exchange rates; once a day unless forced. Does
     * nothing without a provider. Throws [RateException].
     */
    suspend fun updateLocalRates(force: Boolean) = withContext(Dispatchers.IO) {
        val current = settings.settings.first()
        val provider = RateProvider.fromId(current.rateProvider) ?: return@withContext
        val main = current.localCurrencyCode ?: return@withContext
        val today = LocalDate.now().toString()
        if (!force && current.ratesUpdated == today) return@withContext
        val key = current.encryptedRateKey?.let(Secrets::decrypt).orEmpty()
        val codes = localStore.currencies.first().map { it.code }
        var usage: Usage? = null
        localStore.setRates(fetchRates(provider, main, codes, key, onUsage = { usage = it }))
        usage?.let { settings.setRateUsage(it) }
        settings.setRatesUpdated(today)
    }

    /** Standalone mode's weekly note of the cost; a server records its own. */
    suspend fun recordCost() = withContext(Dispatchers.IO) {
        val main = settings.settings.first().localCurrencyCode ?: return@withContext
        localStore.recordCost(main, LocalDate.now())
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        // KEEP: this process may have been started to run the planned check.
        scope.launch {
            val current = settings.settings.first()
            if (current.localCurrencyCode != null) {
                localStore.fillDefaultIcons()
                recordCost()
            }
            scheduleReminders(this@WallosApplication, current, ExistingWorkPolicy.KEEP)
        }
    }
}
