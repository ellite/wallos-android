package com.wallosapp.android.data

import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters
import androidx.room.withTransaction
import com.wallosapp.core.BillingSchedule
import com.wallosapp.core.BulkAction
import com.wallosapp.core.Cycle
import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/** What the screens need; one implementation per mode. */
interface SubscriptionStore {
    val subscriptions: Flow<List<SubscriptionDetails>>
    val costHistory: Flow<List<CostRecord>>
    val currencies: Flow<List<Currency>>
    val categories: Flow<List<Category>>
    val paymentMethods: Flow<List<PaymentMethod>>
    val usedCategoryIds: Flow<List<Long>>
    val members: Flow<List<Member>>
    val folders: Flow<List<Folder>>

    suspend fun save(subscription: Subscription, categoryIds: Set<Long>, payerIds: Set<Long>): Long
    suspend fun saveMember(member: Member)
    suspend fun deleteMember(member: Member)
    suspend fun saveFolder(folder: Folder)
    suspend fun deleteFolder(folder: Folder)
    suspend fun delete(id: Long)
    suspend fun clone(id: Long)
    suspend fun setPaid(id: Long, paid: Boolean)
    suspend fun renew(id: Long)
    suspend fun bulk(ids: Set<Long>, action: BulkAction)

    /** A new one when its id is 0. Order is kept for existing ones. */
    suspend fun saveCategory(category: Category)
    suspend fun deleteCategory(category: Category)
    suspend fun savePaymentMethod(method: PaymentMethod)
    suspend fun deletePaymentMethod(method: PaymentMethod)
    /** Each takes the whole list in its new order; categories without "No category". */
    suspend fun orderCategories(categories: List<Category>)
    suspend fun orderPaymentMethods(methods: List<PaymentMethod>)
    suspend fun orderFolders(folders: List<Folder>)

    /** Units per one of the main currency, null to forget it. */
    suspend fun setRate(currency: Currency, rate: Double?)

    /** Adds the currency when its id is 0, otherwise changes it, keeping its rate when [rate] is not given. */
    suspend fun saveCurrency(currency: Currency)

    /** Whatever is in use stays; the main currency is the caller's to keep. */
    suspend fun deleteCurrency(currency: Currency)

    /** Moves overdue automatic renewals to their next date. */
    suspend fun rollForward()
}

class LocalSubscriptionStore(
    private val database: WallosDatabase,
    private val today: () -> LocalDate = LocalDate::now,
) : SubscriptionStore {
    private val dao = database.dao()

    override val subscriptions = dao.subscriptions()
    override val costHistory = dao.costHistory()
    override val currencies = dao.currencies()
    override val categories = dao.categories()
    override val paymentMethods = dao.paymentMethods()
    override val usedCategoryIds = dao.usedCategoryIds()
    override val members = dao.members()
    override val folders = dao.folders()

    override suspend fun saveMember(member: Member) {
        if (member.id == 0L) dao.insert(member) else dao.update(member)
    }

    // As on the server, someone who pays for something stays.
    override suspend fun deleteMember(member: Member) = database.withTransaction {
        if (dao.memberUses(member.id) == 0) dao.delete(member)
    }

    override suspend fun saveFolder(folder: Folder) = database.withTransaction {
        if (folder.id == 0L) {
            val last = dao.folders().first().maxOfOrNull { it.sortOrder } ?: 0
            dao.insert(folder.copy(sortOrder = last + 1))
            Unit
        } else {
            dao.update(folder)
        }
    }

    // Its subscriptions stay, outside any folder.
    override suspend fun deleteFolder(folder: Folder) = database.withTransaction {
        dao.emptyFolder(folder.id)
        dao.delete(folder)
    }

    /** Fills an empty database. Only the main currency has a rate until rates are fetched. */
    suspend fun seed(mainCurrencyCode: String, ownerName: String) = database.withTransaction {
        if (dao.currencyCount() > 0) return@withTransaction
        // Like the server, whose first household member is the account holder.
        dao.insert(Member(name = ownerName))
        dao.insertCurrencies(Defaults.currencies.map { (code, name, symbol) ->
            Currency(code = code, name = name, symbol = symbol, rate = if (code == mainCurrencyCode) 1.0 else null)
        })
        dao.insertCategories(Defaults.categories.mapIndexed { index, name -> Category(name = name, sortOrder = index + 1) })
        dao.insertPaymentMethods(
            Defaults.paymentMethods.mapIndexed { index, name ->
                PaymentMethod(name = name, sortOrder = index + 1, icon = Defaults.paymentIcon(name))
            },
        )
    }

    /** For databases seeded before the icons came with the app. */
    suspend fun fillDefaultIcons() = database.withTransaction {
        Defaults.paymentMethods.forEach { dao.giveIcon(it, Defaults.paymentIcon(it)) }
    }

    /** Restates every rate against [currency]; without a rate of its own the others no longer mean anything. */
    suspend fun makeMain(currency: Currency) = database.withTransaction {
        val all = dao.currencies().first()
        val base = all.firstOrNull { it.id == currency.id }?.rate?.takeIf { it > 0 }
        all.forEach { dao.update(it.copy(rate = if (it.id == currency.id) 1.0 else base?.let { own -> it.rate?.div(own) })) }
    }

    /** Fetched rates by currency code; the others keep what they had. */
    /** Notes what everything costs a year, once a week as the server does. */
    suspend fun recordCost(mainCurrencyCode: String, today: LocalDate) = database.withTransaction {
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        if (dao.costHistory().first().any { !it.date.isBefore(monday) }) return@withTransaction
        val subscriptions = dao.allDetails()
        if (subscriptions.isEmpty()) return@withTransaction
        val yearly = subscriptions.filterNot { it.subscription.inactive }.sumOf { (it.monthlyInMainCurrency ?: 0.0) * 12 }
        dao.offer(CostRecord(today, yearly, mainCurrencyCode))
    }

    suspend fun setRates(rates: Map<String, Double>) = database.withTransaction {
        dao.currencies().first().forEach { currency ->
            rates[currency.code.uppercase()]?.let { dao.update(currency.copy(rate = it)) }
        }
    }

    override suspend fun save(subscription: Subscription, categoryIds: Set<Long>, payerIds: Set<Long>): Long = database.withTransaction {
        val previous = if (subscription.id == 0L) null else dao.subscription(subscription.id)
        // The anchor is only recalculated when the next payment date was changed.
        val anchor = if (previous?.nextPayment == subscription.nextPayment) {
            previous.anchorDate
        } else {
            BillingSchedule.anchorDate(subscription.startDate, subscription.nextPayment, subscription.cycle, subscription.frequency)
        }
        val row = subscription.copy(
            anchorDate = anchor,
            frequency = if (subscription.cycle == Cycle.ONE_TIME) 1 else subscription.frequency,
            autoRenew = subscription.autoRenew && subscription.cycle.recurring,
        )
        val id = if (previous == null) dao.insert(row.copy(id = 0)) else row.id.also { dao.update(row) }
        dao.clearCategories(id)
        dao.link(categoryIds.map { SubscriptionCategory(id, it) })
        dao.clearPayers(id)
        dao.linkPayers(payerIds.map { SubscriptionPayer(id, it) })
        id
    }

    override suspend fun delete(id: Long) = database.withTransaction {
        val subscription = dao.subscription(id) ?: return@withTransaction
        dao.forgetReplacement(id)
        dao.delete(subscription)
    }

    override suspend fun bulk(ids: Set<Long>, action: BulkAction) = database.withTransaction {
        // "No category" is having none.
        val noCategory = dao.categories().first().firstOrNull()?.id
        for (id in ids) {
            if (action == BulkAction.Delete) {
                delete(id)
                continue
            }
            val subscription = dao.subscription(id) ?: continue
            when (action) {
                BulkAction.EnableNotifications -> dao.update(subscription.copy(notify = true))
                BulkAction.DisableNotifications -> dao.update(subscription.copy(notify = false))
                is BulkAction.NotifyDays -> dao.update(subscription.copy(notify = true, notifyDaysBefore = action.days))
                is BulkAction.SetPaymentMethod -> dao.update(subscription.copy(paymentMethodId = action.paymentMethodId))
                is BulkAction.SetCategory -> {
                    dao.clearCategories(id)
                    if (action.categoryId != noCategory) dao.link(listOf(SubscriptionCategory(id, action.categoryId)))
                }
                BulkAction.Delete -> Unit
            }
        }
    }

    override suspend fun clone(id: Long) = database.withTransaction {
        val original = dao.subscription(id) ?: return@withTransaction
        val copy = dao.insert(original.copy(id = 0, paidAt = null))
        dao.link(dao.categoryIds(id).map { SubscriptionCategory(copy, it) })
        dao.linkPayers(dao.payerIds(id).map { SubscriptionPayer(copy, it) })
    }

    override suspend fun saveCategory(category: Category) = database.withTransaction {
        if (category.id == 0L) {
            val last = dao.categories().first().maxOfOrNull { it.sortOrder } ?: 0
            dao.insert(category.copy(sortOrder = last + 1))
            Unit
        } else {
            dao.update(category)
        }
    }

    // As on the server, whatever is in use stays.
    override suspend fun deleteCategory(category: Category) = database.withTransaction {
        if (dao.categoryUses(category.id) == 0) dao.delete(category)
    }

    override suspend fun savePaymentMethod(method: PaymentMethod) = database.withTransaction {
        if (method.id == 0L) {
            val last = dao.paymentMethods().first().maxOfOrNull { it.sortOrder } ?: 0
            dao.insert(method.copy(sortOrder = last + 1))
            Unit
        } else {
            dao.update(method.copy(enabled = method.enabled || dao.paymentMethodUses(method.id) > 0))
        }
    }

    // "No category" keeps the first place, so the others count from the second.
    override suspend fun orderCategories(categories: List<Category>) = database.withTransaction {
        categories.forEachIndexed { index, category -> dao.update(category.copy(sortOrder = index + 2)) }
    }

    override suspend fun orderPaymentMethods(methods: List<PaymentMethod>) = database.withTransaction {
        methods.forEachIndexed { index, method -> dao.update(method.copy(sortOrder = index + 1)) }
    }

    override suspend fun orderFolders(folders: List<Folder>) = database.withTransaction {
        folders.forEachIndexed { index, folder -> dao.update(folder.copy(sortOrder = index + 1)) }
    }

    override suspend fun deletePaymentMethod(method: PaymentMethod) = database.withTransaction {
        if (dao.paymentMethodUses(method.id) == 0) dao.delete(method)
    }

    override suspend fun setRate(currency: Currency, rate: Double?) {
        dao.update(currency.copy(rate = rate?.takeIf { it > 0 }))
    }

    override suspend fun saveCurrency(currency: Currency) {
        if (currency.id == 0L) {
            dao.insert(currency)
            Unit
        } else {
            dao.update(currency)
        }
    }

    override suspend fun deleteCurrency(currency: Currency) = database.withTransaction {
        if (dao.currencyUses(currency.id) == 0) dao.delete(currency)
    }

    override suspend fun setPaid(id: Long, paid: Boolean) {
        val subscription = dao.subscription(id)?.takeIf { it.cycle.recurring } ?: return
        dao.update(subscription.copy(paidAt = if (paid) today() else null))
    }

    override suspend fun renew(id: Long) {
        val subscription = dao.subscription(id)?.takeIf { !it.autoRenew } ?: return
        advance(subscription, renew = true)
    }

    override suspend fun rollForward() = database.withTransaction {
        val now = today()
        dao.allSubscriptions()
            .filter { it.autoRenew && !it.inactive && it.nextPayment.isBefore(now) }
            .forEach { advance(it, renew = false) }
    }

    private suspend fun advance(subscription: Subscription, renew: Boolean) = with(subscription) {
        val next = BillingSchedule.advance(nextPayment, frequency, cycle, today(), renew, anchorDate) ?: return@with
        dao.update(copy(nextPayment = next, anchorDate = BillingSchedule.currentAnchor(anchorDate, nextPayment)))
    }
}
