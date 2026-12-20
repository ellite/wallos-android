package com.wallosapp.android.data

import androidx.room.withTransaction
import com.wallosapp.core.BACKUP_FORMAT
import com.wallosapp.core.BACKUP_VERSION
import com.wallosapp.core.BackupCost
import com.wallosapp.core.BackupCurrency
import com.wallosapp.core.BackupDocument
import com.wallosapp.core.BackupFolder
import com.wallosapp.core.BackupMember
import com.wallosapp.core.BackupNamed
import com.wallosapp.core.BackupPaymentMethod
import com.wallosapp.core.BackupSubscription
import com.wallosapp.core.Budget
import com.wallosapp.core.Cycle
import com.wallosapp.core.ImportResult
import com.wallosapp.core.ImportTarget
import com.wallosapp.core.decodeBackup
import com.wallosapp.core.encodeBackup
import com.wallosapp.core.importBackup
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Reads and writes the server's export format. */
class BackupService(
    private val database: WallosDatabase,
    private val logos: LogoStore,
    private val settings: SettingsStore,
) {
    private val dao = database.dao()

    suspend fun export(): String = withContext(Dispatchers.IO) {
        val current = settings.settings.first()
        val images = mutableMapOf<String, String>()
        // Returns the name under which a file was added to the document.
        fun image(name: String?): String? = name?.let { file ->
            if (file !in images) logos.base64(file)?.let { images[file] = it }
            file.takeIf { it in images }
        }

        val document = database.withTransaction {
            val currencies = dao.currencies().first()
            val subscriptions = dao.allDetails().map { item ->
                with(item.subscription) {
                    BackupSubscription(
                        id = id, name = name, price = price, currencyId = currencyId, cycle = cycle.id, frequency = frequency,
                        nextPayment = nextPayment.toString(), anchorDate = anchorDate?.toString(), startDate = startDate?.toString(),
                        cancellationDate = cancellationDate?.toString(), paidAt = paidAt?.toString(), autoRenew = autoRenew,
                        inactive = inactive, notify = notify, notifyDaysBefore = notifyDaysBefore, notes = notes, url = url,
                        paymentMethodId = paymentMethodId, folderId = folderId,
                        categoryIds = item.categories.map { it.id }, payerIds = item.payers.map { it.id },
                        replacementSubscriptionId = replacementSubscriptionId,
                        logo = image(logo), logoVariant = image(logoVariant), logoTextColor = logoTextColor,
                    )
                }
            }
            val paymentMethods = dao.paymentMethods().first().map {
                val bundled = it.icon?.takeIf { icon -> icon.startsWith(BUNDLED_ICONS) }
                BackupPaymentMethod(it.id, it.name, it.enabled, bundled, if (bundled == null) image(it.icon) else null)
            }
            // Without a start day the server would take the day of the import.
            val budget = current.localBudget.let { it.copy(anchor = it.anchor ?: LocalDate.now().withDayOfMonth(1)) }
            BackupDocument(
                format = BACKUP_FORMAT,
                version = BACKUP_VERSION,
                mainCurrency = currencies.first { it.code == current.localCurrencyCode }.id,
                budget = budget.toJson(),
                // 0 stands for "no rate".
                currencies = currencies.map { BackupCurrency(it.id, it.name, it.symbol, it.code, it.rate ?: 0.0) },
                categories = dao.categories().first().map { BackupNamed(it.id, it.name) },
                paymentMethods = paymentMethods,
                household = dao.members().first().map { BackupMember(it.id, it.name, it.email) },
                folders = dao.folders().first().map { BackupFolder(it.id, it.name, it.color) },
                subscriptions = subscriptions,
                costHistory = dao.costHistory().first().mapNotNull { record ->
                    val currency = currencies.firstOrNull { it.code == record.currencyCode } ?: return@mapNotNull null
                    BackupCost(record.date.toString(), record.cost, currency.id)
                },
                images = images,
            )
        }
        encodeBackup(document)
    }

    /** Replaces the device's data with the file's, all of it or nothing. */
    suspend fun import(text: String): ImportResult = withContext(Dispatchers.IO) {
        val document = decodeBackup(text)
        val target = Target()
        try {
            val result = database.withTransaction { importBackup(document, target) }
            // Settings live outside the database, so they follow a successful import.
            settings.setMainCurrency(target.currency!!)
            settings.setBudget(target.budget!!)
            result
        } finally {
            logos.prune(usedImages())
        }
    }

    suspend fun usedImages(): Set<String> = buildSet {
        dao.allSubscriptions().forEach { listOfNotNull(it.logo, it.logoVariant).forEach(::add) }
        dao.paymentMethods().first().forEach { it.icon?.let(::add) }
    }

    private inner class Target : ImportTarget {
        var currency: String? = null
        var budget: Budget? = null

        override suspend fun clear(keepCategories: Boolean) {
            dao.clearAllCategoryLinks()
            dao.clearAllPayerLinks()
            dao.clearCostHistory()
            dao.clearSubscriptions()
            dao.clearCurrencies()
            if (!keepCategories) dao.clearCategoryList()
            dao.clearPaymentMethods()
            dao.clearMembers()
            dao.clearFolders()
        }

        override suspend fun addCurrency(code: String, name: String, symbol: String, rate: Double?) =
            dao.insert(Currency(code = code, name = name, symbol = symbol, rate = rate))

        override suspend fun addCategory(name: String, position: Int) = dao.insert(Category(name = name, sortOrder = position))

        override suspend fun addPaymentMethod(name: String, enabled: Boolean, bundledIcon: String?, image: String?, position: Int) =
            dao.insert(PaymentMethod(name = name, enabled = enabled, icon = bundledIcon ?: image, sortOrder = position))

        override suspend fun addMember(name: String, email: String) = dao.insert(Member(name = name, email = email))

        override suspend fun addFolder(name: String, color: String, position: Int) =
            dao.insert(Folder(name = name, color = color, sortOrder = position))

        override suspend fun addSubscription(subscription: BackupSubscription): Long = with(subscription) {
            val id = dao.insert(
                Subscription(
                    name = name, price = price, currencyId = currencyId, cycle = Cycle.fromId(cycle)!!, frequency = frequency,
                    nextPayment = LocalDate.parse(nextPayment), anchorDate = anchorDate?.let(LocalDate::parse),
                    startDate = startDate?.let(LocalDate::parse), cancellationDate = cancellationDate?.let(LocalDate::parse),
                    paidAt = paidAt?.let(LocalDate::parse), autoRenew = autoRenew, inactive = inactive, notify = notify,
                    notifyDaysBefore = notifyDaysBefore, notes = notes, url = url, paymentMethodId = paymentMethodId,
                    logo = logo, logoVariant = logoVariant, logoTextColor = logoTextColor, folderId = folderId,
                ),
            )
            dao.link(categoryIds.map { SubscriptionCategory(id, it) })
            dao.linkPayers(payerIds.map { SubscriptionPayer(id, it) })
            id
        }

        override suspend fun setReplacement(id: Long, replacementId: Long) = dao.setReplacement(id, replacementId)

        override suspend fun addCost(date: String, cost: Double, currencyCode: String) =
            dao.offer(CostRecord(LocalDate.parse(date), cost, currencyCode))

        override suspend fun setMain(currencyCode: String, budget: Budget) {
            currency = currencyCode
            this.budget = budget
        }

        override suspend fun saveImage(base64: String) = logos.saveBase64(base64)
    }
}
