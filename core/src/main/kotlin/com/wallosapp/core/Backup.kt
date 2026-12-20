package com.wallosapp.core

import java.time.LocalDate
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNamingStrategy
import kotlinx.serialization.json.JsonObject

/*
 * The server's data export, includes/user_data_transfer.php, also used as the
 * app's backup file. Importing follows the server: it replaces everything the
 * file describes.
 */

const val BACKUP_FORMAT = "wallos-user-data"
const val BACKUP_VERSION = 1
const val BACKUP_MAX_BYTES = 20 * 1024 * 1024
const val BACKUP_MAX_IMAGE_BYTES = 2 * 1024 * 1024
private const val MAX_RECORDS = 5000

@Serializable
data class BackupCurrency(val id: Long, val name: String, val symbol: String, val code: String, val rate: Double = 0.0)

@Serializable
data class BackupNamed(val id: Long, val name: String)

@Serializable
data class BackupPaymentMethod(
    val id: Long,
    val name: String,
    val enabled: Boolean = true,
    /** Path of an icon the server ships, otherwise [image] names one in the file. */
    val icon: String? = null,
    val image: String? = null,
)

@Serializable
data class BackupMember(val id: Long, val name: String, val email: String = "")

/** The yearly cost recorded on one day, in whatever was the main currency. */
@Serializable
data class BackupCost(val date: String, val cost: Double, val currencyId: Long)

@Serializable
data class BackupFolder(val id: Long, val name: String, val color: String = "#657ff1")

@Serializable
data class BackupSubscription(
    val id: Long,
    val name: String,
    val price: Double,
    val currencyId: Long,
    val cycle: Int,
    val frequency: Int = 1,
    val nextPayment: String,
    val anchorDate: String? = null,
    val startDate: String? = null,
    val cancellationDate: String? = null,
    val paidAt: String? = null,
    val autoRenew: Boolean = true,
    val inactive: Boolean = false,
    val notify: Boolean = false,
    val notifyDaysBefore: Int? = null,
    val notes: String = "",
    val url: String = "",
    val paymentMethodId: Long? = null,
    val folderId: Long? = null,
    val categoryIds: List<Long> = emptyList(),
    val payerIds: List<Long> = emptyList(),
    val replacementSubscriptionId: Long? = null,
    val logo: String? = null,
    val logoVariant: String? = null,
    val logoTextColor: String? = null,
)

@Serializable
data class BackupDocument(
    val format: String,
    val version: Int,
    val mainCurrency: Long = 0,
    /** Kept whole: the app only uses "monthly", the rest goes back out as it came. */
    val budget: JsonObject? = null,
    val currencies: List<BackupCurrency> = emptyList(),
    val categories: List<BackupNamed> = emptyList(),
    val paymentMethods: List<BackupPaymentMethod> = emptyList(),
    val household: List<BackupMember> = emptyList(),
    val folders: List<BackupFolder> = emptyList(),
    val subscriptions: List<BackupSubscription> = emptyList(),
    val costHistory: List<BackupCost> = emptyList(),
    /** Base64, by the names used in logo and image. */
    val images: Map<String, String> = emptyMap(),
)

class BackupException(message: String) : Exception(message)

@OptIn(ExperimentalSerializationApi::class)
private val json = Json {
    namingStrategy = JsonNamingStrategy.SnakeCase
    ignoreUnknownKeys = true
    encodeDefaults = true
}

fun encodeBackup(document: BackupDocument): String = json.encodeToString(BackupDocument.serializer(), document)

/** Parses without judging the records, for mirroring a server's own data. */
fun parseBackup(text: String): BackupDocument {
    if (text.length > BACKUP_MAX_BYTES) throw BackupException("The file is larger than 20 MB.")
    // PHP writes an empty map as a list.
    val document = try {
        json.decodeFromString(BackupDocument.serializer(), text.replace("\"images\":[]", "\"images\":{}"))
    } catch (error: IllegalArgumentException) {
        throw BackupException("This is not a Wallos data export.")
    }
    if (document.format != BACKUP_FORMAT) throw BackupException("This is not a Wallos data export.")
    if (document.version != BACKUP_VERSION) throw BackupException("This export version is not supported.")
    return document
}

/** Parses and checks a whole file, so nothing is written for a bad one. */
fun decodeBackup(text: String): BackupDocument = parseBackup(text).also(::validate)

private fun isDate(value: String): Boolean =
    value.length == 10 && runCatching { LocalDate.parse(value) }.isSuccess

private fun validate(document: BackupDocument) {
    fun require(condition: Boolean, message: () -> String) {
        if (!condition) throw BackupException(message())
    }
    fun ids(name: String, list: List<Long>): Set<Long> {
        require(list.size <= MAX_RECORDS) { "\"$name\" has too many records." }
        require(list.all { it > 0 } && list.toSet().size == list.size) { "\"$name\" needs unique positive ids." }
        return list.toSet()
    }
    fun text(value: String, where: String) = require(value.isNotBlank() && value.length <= 1000) { "$where is missing or too long." }

    val currencies = ids("currencies", document.currencies.map { it.id })
    val categories = ids("categories", document.categories.map { it.id })
    val methods = ids("payment_methods", document.paymentMethods.map { it.id })
    val members = ids("household", document.household.map { it.id })
    val folders = ids("folders", document.folders.map { it.id })
    ids("subscriptions", document.subscriptions.map { it.id })
    require(document.mainCurrency in currencies) { "\"main_currency\" must be one of the currencies in the file." }

    document.currencies.forEach { text(it.code, "A currency code"); text(it.name, "A currency name") }
    document.categories.forEach { text(it.name, "A category name") }
    document.paymentMethods.forEach { text(it.name, "A payment method name") }
    document.household.forEach { text(it.name, "A household name") }
    document.folders.forEach { text(it.name, "A folder name") }
    require(document.costHistory.size <= MAX_RECORDS) { "\"cost_history\" has too many records." }
    require(document.costHistory.all { isDate(it.date) && it.cost.isFinite() && it.currencyId in currencies }) {
        "\"cost_history\" needs a date, a cost and a known currency."
    }

    for (subscription in document.subscriptions) {
        with(subscription) {
            val where = "Subscription $id"
            text(name, "$where: the name")
            require(price.isFinite()) { "$where: the price is not a number." }
            val billing = Cycle.fromId(cycle)
            require(billing != null) { "$where: unknown billing cycle." }
            require(billing == Cycle.ONE_TIME || frequency in 1..MAX_FREQUENCY) { "$where: frequency must be 1 to 366." }
            require(isDate(nextPayment)) { "$where: the next payment is not a date." }
            listOfNotNull(anchorDate, startDate, cancellationDate, paidAt).filter { it.isNotEmpty() }
                .forEach { require(isDate(it)) { "$where: \"$it\" is not a date." } }
            require(notes.length <= 20_000 && url.length <= 2000) { "$where: the notes or website are too long." }
            require(currencyId in currencies) { "$where: unknown currency." }
            require(paymentMethodId == null || paymentMethodId in methods) { "$where: unknown payment method." }
            require(folderId == null || folderId in folders) { "$where: unknown folder." }
            require(categories.containsAll(categoryIds) && members.containsAll(payerIds)) { "$where: unknown category or payer." }
        }
    }
}

/** Where an import writes to. Run [importBackup] inside one transaction. */
interface ImportTarget {
    /**
     * Removes the data an import replaces. [keepCategories] leaves the categories
     * alone, for a file with none: there is always one to fall back on.
     */
    suspend fun clear(keepCategories: Boolean)
    suspend fun addCurrency(code: String, name: String, symbol: String, rate: Double?): Long

    /** In the order to show them; the first is "No category". */
    suspend fun addCategory(name: String, position: Int): Long
    suspend fun addPaymentMethod(name: String, enabled: Boolean, bundledIcon: String?, image: String?, position: Int): Long
    suspend fun addMember(name: String, email: String): Long
    suspend fun addFolder(name: String, color: String, position: Int): Long

    /** [subscription] with its references already translated to this database's ids. */
    suspend fun addSubscription(subscription: BackupSubscription): Long
    suspend fun setReplacement(id: Long, replacementId: Long)

    /** One per day. */
    suspend fun addCost(date: String, cost: Double, currencyCode: String)
    suspend fun setMain(currencyCode: String, budget: Budget)

    /** Stores a base64 image and returns its file name, or throws [BackupException]. */
    suspend fun saveImage(base64: String): String
}

data class ImportResult(val added: Int)

private val BUNDLED_ICON = Regex("^images/uploads/icons/[A-Za-z0-9_-]+\\.png$")
private val UNSAFE_URL = Regex("^\\s*(javascript|data|vbscript|file):", RegexOption.IGNORE_CASE)

/** Replaces the target's data with the file's. [document] has passed [decodeBackup]. */
suspend fun importBackup(document: BackupDocument, target: ImportTarget): ImportResult {
    val saved = mutableMapOf<String, String>()
    suspend fun image(key: String?): String? {
        val data = key?.let { document.images[it] } ?: return null
        return saved[key] ?: target.saveImage(data).also { saved[key] = it }
    }

    target.clear(keepCategories = document.categories.isEmpty())

    // Rates are relative to the main currency, which the file brings along.
    val main = document.currencies.first { it.id == document.mainCurrency }
    val currencyIds = document.currencies.associate { currency ->
        val rate = if (currency.id == main.id) 1.0 else currency.rate.takeIf { it > 0 }
        currency.id to target.addCurrency(currency.code.trim(), currency.name.trim(), currency.symbol.trim(), rate)
    }

    // The oldest category is "No category", wherever the file lists it.
    val oldest = document.categories.minByOrNull { it.id }
    val ordered = listOfNotNull(oldest) + document.categories.filter { it.id != oldest?.id }
    val categoryIds = ordered.mapIndexed { position, it -> it.id to target.addCategory(it.name.trim(), position) }.toMap()
    val methodIds = document.paymentMethods.mapIndexed { position, it ->
        val bundled = it.icon?.takeIf(BUNDLED_ICON::matches)
        val picture = if (bundled == null) image(it.image) else null
        it.id to target.addPaymentMethod(it.name.trim(), it.enabled, bundled, picture, position + 1)
    }.toMap()
    val memberIds = document.household.associate { it.id to target.addMember(it.name.trim(), it.email.trim()) }
    val folderIds = document.folders.mapIndexed { position, it ->
        val color = it.color.takeIf { color -> Regex("^#[0-9a-fA-F]{6}$").matches(color) } ?: "#657ff1"
        it.id to target.addFolder(it.name.trim(), color, position + 1)
    }.toMap()

    val subscriptionIds = mutableMapOf<Long, Long>()
    val replacements = mutableMapOf<Long, Long>()
    for (record in document.subscriptions) {
        val cycle = Cycle.fromId(record.cycle)!!
        val currencyId = currencyIds.getValue(record.currencyId)
        val frequency = if (cycle == Cycle.ONE_TIME) 1 else record.frequency
        fun date(value: String?) = value?.takeIf { it.isNotEmpty() }
        val start = date(record.startDate)
        val id = target.addSubscription(
            record.copy(
                name = record.name.trim(),
                currencyId = currencyId,
                frequency = frequency,
                anchorDate = date(record.anchorDate) ?: BillingSchedule.anchorDate(
                    start?.let(LocalDate::parse), LocalDate.parse(record.nextPayment), cycle, frequency,
                ).toString(),
                startDate = start,
                cancellationDate = date(record.cancellationDate),
                paidAt = date(record.paidAt),
                autoRenew = record.autoRenew && cycle.recurring,
                notifyDaysBefore = record.notifyDaysBefore?.coerceIn(-1, 365),
                notes = record.notes.trim(),
                url = if (UNSAFE_URL.containsMatchIn(record.url)) "" else record.url.trim(),
                paymentMethodId = record.paymentMethodId?.let(methodIds::getValue),
                folderId = record.folderId?.let(folderIds::getValue),
                categoryIds = record.categoryIds.map(categoryIds::getValue).distinct(),
                payerIds = record.payerIds.map(memberIds::getValue).distinct(),
                replacementSubscriptionId = null,
                logo = image(record.logo),
                logoVariant = image(record.logoVariant),
                logoTextColor = record.logoTextColor?.takeIf { it == "dark" || it == "light" },
            ),
        )
        subscriptionIds[record.id] = id
        record.replacementSubscriptionId?.let { replacements[id] = it }
    }
    // Linked last, once every subscription in the file has its id here.
    for ((id, old) in replacements) {
        val replacement = subscriptionIds[old]
        if (replacement != null && replacement != id) target.setReplacement(id, replacement)
    }

    val codes = document.currencies.associate { it.id to it.code.trim() }
    document.costHistory.distinctBy { it.date }.forEach { target.addCost(it.date, it.cost, codes.getValue(it.currencyId)) }
    target.setMain(main.code.trim(), Budget.fromJson(document.budget))

    return ImportResult(subscriptionIds.size)
}
