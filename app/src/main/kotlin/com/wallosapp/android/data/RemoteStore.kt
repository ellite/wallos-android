package com.wallosapp.android.data

import com.wallosapp.core.WidgetChoice
import com.wallosapp.core.Display
import androidx.room.withTransaction
import com.wallosapp.core.BackupDocument
import com.wallosapp.core.Budget
import com.wallosapp.core.BulkAction
import com.wallosapp.core.Cycle
import com.wallosapp.core.LogoChange
import com.wallosapp.core.ServerException
import com.wallosapp.core.Snapshot
import com.wallosapp.core.SubscriptionChange
import com.wallosapp.core.WallosServer
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class SyncState(val running: Boolean = false, val problem: ServerException? = null)

/**
 * A Wallos server behind the same interface as the device's own data. Reading is
 * from a local copy, so it works offline. Writing goes to the server first and
 * the copy is then replaced with what the server says.
 */
class RemoteStore(
    private val database: WallosDatabase,
    private val logos: LogoStore,
    private val settings: SettingsStore,
    val server: WallosServer,
    private val usedImages: suspend () -> Set<String>,
    private val local: LocalSubscriptionStore = LocalSubscriptionStore(database),
) : SubscriptionStore by local {

    private val dao = database.dao()
    private val lock = Mutex()
    private val status = MutableStateFlow(SyncState())
    val state = status.asStateFlow()

    /** Refreshes the copy; a failure is recorded in [state] and the old copy stays. */
    suspend fun sync(): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            status.value = status.value.copy(running = true)
            try {
                mirror(server.snapshot())
                status.value = SyncState()
                true
            } catch (error: ServerException) {
                status.value = SyncState(problem = error)
                false
            } catch (error: Exception) {
                // Something in the data the app cannot take.
                status.value = SyncState(problem = ServerException(ServerException.Problem.NOT_WALLOS, error.message))
                false
            }
        }
    }

    /** Replaces the whole copy, keeping the server's ids. */
    suspend fun mirror(snapshot: Snapshot) {
        val data = snapshot.data
        // The oldest category is the server's "No category"; the app expects it first.
        val noCategory = data.categories.minOfOrNull { it.id }
        database.withTransaction {
            dao.clearAllCategoryLinks()
            dao.clearAllPayerLinks()
            dao.clearCostHistory()
            dao.clearSubscriptions()
            dao.clearCurrencies()
            dao.clearCategoryList()
            dao.clearPaymentMethods()
            dao.clearMembers()
            dao.clearFolders()

            dao.insertCurrencies(data.currencies.map { Currency(it.id, it.code, it.name, it.symbol, it.rate.takeIf { r -> r > 0 }) })
            dao.insertCategories(
                data.categories.mapIndexed { index, it -> Category(it.id, it.name, if (it.id == noCategory) 0 else index + 1) },
            )
            dao.insertPaymentMethods(
                data.paymentMethods.mapIndexed { index, it ->
                    PaymentMethod(it.id, it.name, it.enabled, index + 1, it.icon ?: it.image)
                },
            )
            data.household.forEach { dao.insert(Member(it.id, it.name, it.email)) }
            data.folders.forEachIndexed { index, it -> dao.insert(Folder(it.id, it.name, it.color, index + 1)) }
            insertSubscriptions(data)
            insertCostHistory(data)
        }
        val code = data.currencies.firstOrNull { it.id == data.mainCurrency }?.code
            ?: throw ServerException(ServerException.Problem.NOT_WALLOS, "No main currency")
        settings.setServerState(
            code, data.budget?.toString() ?: "{}", snapshot.notifyDays, snapshot.display, System.currentTimeMillis(),
        )
        fetchLogos(data)
    }

    private suspend fun insertSubscriptions(data: BackupDocument) {
        val currencies = data.currencies.map { it.id }.toSet()
        val methods = data.paymentMethods.map { it.id }.toSet()
        val categories = data.categories.map { it.id }.toSet()
        val members = data.household.map { it.id }.toSet()
        fun date(text: String?) = text?.takeIf { it.isNotEmpty() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        for (it in data.subscriptions) {
            // One broken record on the server must not hide all the others.
            val cycle = Cycle.fromId(it.cycle) ?: continue
            val next = date(it.nextPayment) ?: continue
            if (it.currencyId !in currencies) continue
            dao.insert(
                Subscription(
                    id = it.id, name = it.name, price = it.price, currencyId = it.currencyId, cycle = cycle,
                    frequency = it.frequency, nextPayment = next, anchorDate = date(it.anchorDate),
                    startDate = date(it.startDate), cancellationDate = date(it.cancellationDate), paidAt = date(it.paidAt),
                    autoRenew = it.autoRenew, inactive = it.inactive, notify = it.notify,
                    notifyDaysBefore = it.notifyDaysBefore, notes = it.notes, url = it.url,
                    paymentMethodId = it.paymentMethodId?.takeIf(methods::contains), logo = it.logo,
                    logoVariant = it.logoVariant, logoTextColor = it.logoTextColor, folderId = it.folderId,
                    replacementSubscriptionId = it.replacementSubscriptionId,
                ),
            )
            dao.link(it.categoryIds.filter(categories::contains).distinct().map { id -> SubscriptionCategory(it.id, id) })
            dao.linkPayers(it.payerIds.filter(members::contains).distinct().map { id -> SubscriptionPayer(it.id, id) })
        }
    }

    private suspend fun insertCostHistory(data: BackupDocument) {
        val codes = data.currencies.associate { it.id to it.code }
        data.costHistory.forEach {
            val date = runCatching { LocalDate.parse(it.date) }.getOrNull() ?: return@forEach
            dao.offer(CostRecord(date, it.cost, codes[it.currencyId] ?: return@forEach))
        }
    }

    private suspend fun fetchLogos(data: BackupDocument) {
        val names = (
            data.subscriptions.flatMap { listOfNotNull(it.logo, it.logoVariant) } + data.paymentMethods.mapNotNull { it.image }
            ).toSet()
        val missing = names.filterNot { logos.file(it).isFile }
        missing.forEach { name -> server.logo(name)?.let { logos.save(it, keepAs = name) } }
        // The list redraws once the files are there.
        if (missing.isNotEmpty()) {
            dao.allSubscriptions().firstOrNull { it.logo in missing || it.logoVariant in missing }?.let { dao.update(it) }
            dao.paymentMethods().first().filter { it.icon in missing }.forEach { dao.update(it) }
        }
        logos.prune(usedImages())
    }

    /** Runs a change on the server, then refreshes. Throws only if the change itself failed. */
    private suspend fun write(change: () -> Unit) {
        withContext(Dispatchers.IO) { change() }
        sync()
    }

    override suspend fun save(subscription: Subscription, categoryIds: Set<Long>, payerIds: Set<Long>): Long {
        val previous = dao.subscription(subscription.id)
        val logo = subscription.logo
        val logoChange = when {
            logo == previous?.logo -> LogoChange.Keep
            logo == null -> LogoChange.Remove
            else -> LogoChange.Replace(logos.file(logo).readBytes())
        }
        // The server gives every subscription a category and a payer.
        val noCategory = dao.categories().first().firstOrNull()?.id
        val firstMember = dao.members().first().firstOrNull()?.id
        write {
            with(subscription) {
                server.save(
                    SubscriptionChange(
                        id = id, name = name, price = price, currencyId = currencyId, cycle = cycle, frequency = frequency,
                        nextPayment = nextPayment, startDate = startDate, cancellationDate = cancellationDate,
                        autoRenew = autoRenew, inactive = inactive, notify = notify, notifyDaysBefore = notifyDaysBefore,
                        notes = notes, url = url, paymentMethodId = paymentMethodId, folderId = folderId,
                        categoryIds = categoryIds.toList().ifEmpty { listOfNotNull(noCategory) },
                        payerIds = payerIds.toList().ifEmpty { listOfNotNull(firstMember) },
                        replacementId = replacementSubscriptionId, logo = logoChange,
                    ),
                )
            }
        }
        return subscription.id
    }

    override suspend fun delete(id: Long) = write { server.delete(id) }
    override suspend fun clone(id: Long) = write { server.clone(id) }
    override suspend fun renew(id: Long) = write { server.renew(id) }
    override suspend fun bulk(ids: Set<Long>, action: BulkAction) = write { server.bulk(ids, action) }
    override suspend fun setPaid(id: Long, paid: Boolean) = write { server.setPaid(id, paid) }

    override suspend fun saveCategory(category: Category) = write { server.saveCategory(category.id, category.name) }
    override suspend fun deleteCategory(category: Category) = write { server.deleteCategory(category.id) }
    override suspend fun saveMember(member: Member) = write { server.saveMember(member.id, member.name, member.email) }
    override suspend fun deleteMember(member: Member) = write { server.deleteMember(member.id) }
    override suspend fun orderCategories(categories: List<Category>) = write { server.sortCategories(categories.map { it.id }) }

    override suspend fun orderPaymentMethods(methods: List<PaymentMethod>) =
        write { server.sortPaymentMethods(methods.map { it.id }) }

    override suspend fun orderFolders(folders: List<Folder>) = write { server.sortFolders(folders.map { it.id }) }

    override suspend fun saveFolder(folder: Folder) = write { server.saveFolder(folder.id, folder.name, folder.color) }
    override suspend fun deleteFolder(folder: Folder) = write { server.deleteFolder(folder.id) }
    override suspend fun savePaymentMethod(method: PaymentMethod) {
        val previous = dao.paymentMethods().first().firstOrNull { it.id == method.id }?.icon
        // Only a newly picked picture is sent; the server keeps its own otherwise.
        val picked = method.icon?.takeIf { it != previous && !it.startsWith(BUNDLED_ICONS) }
        write { server.savePaymentMethod(method.id, method.name, method.enabled, picked?.let { logos.file(it).readBytes() }) }
    }
    override suspend fun deletePaymentMethod(method: PaymentMethod) = write { server.deletePaymentMethod(method.id) }

    override suspend fun setRate(currency: Currency, rate: Double?) {
        // The server always has a rate, so there is nothing to clear.
        if (rate == null || rate <= 0) return
        write { server.saveCurrency(currency.id, currency.code, currency.name, currency.symbol, rate) }
    }

    override suspend fun saveCurrency(currency: Currency) =
        write { server.saveCurrency(currency.id, currency.code, currency.name, currency.symbol, currency.rate?.takeIf { it > 0 }) }

    override suspend fun deleteCurrency(currency: Currency) = write { server.deleteCurrency(currency.id) }

    suspend fun setBudget(budget: Budget) = write { server.setBudget(budget) }
    suspend fun makeMain(currency: Currency) = write { server.setMainCurrency(currency.id) }
    suspend fun updateRates() = write { server.updateRates() }
    suspend fun setNotifyDays(days: Int) = write { server.setNotifyDays(days) }
    suspend fun setDisplay(setting: Display, on: Boolean) = write { server.setDisplay(setting, on) }

    suspend fun setUpcoming(limit: Int) = write { server.setUpcoming(limit) }

    suspend fun setWidgets(widgets: List<WidgetChoice>) = write { server.setWidgets(widgets) }

    /** The server renews on its own schedule. */
    override suspend fun rollForward() = Unit
}
