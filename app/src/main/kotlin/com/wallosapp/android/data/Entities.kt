package com.wallosapp.android.data

import com.wallosapp.core.ExportItem
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Relation
import androidx.room.TypeConverter
import com.wallosapp.core.BillingSchedule
import com.wallosapp.core.Cycle
import com.wallosapp.core.StatItem
import com.wallosapp.core.pricePerMonth
import com.wallosapp.core.toMainCurrency
import java.time.LocalDate

// Field names and meanings follow the server's export format.

@Entity(tableName = "currencies")
data class Currency(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val code: String,
    val name: String,
    val symbol: String,
    /** Units per one of the main currency; null until an exchange rate is known. */
    val rate: Double?,
)

@Entity(tableName = "categories")
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val sortOrder: Int,
)

@Entity(tableName = "payment_methods")
data class PaymentMethod(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val enabled: Boolean = true,
    val sortOrder: Int,
    /** An image file of the app's own, or the path of an icon the server ships. */
    val icon: String? = null,
)

@Entity(tableName = "household")
data class Member(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val email: String = "",
)

@Entity(tableName = "folders")
data class Folder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val color: String,
    val sortOrder: Int,
)

/** The yearly cost on one day, for the statistics trend. */
@Entity(tableName = "cost_history")
data class CostRecord(
    @PrimaryKey val date: LocalDate,
    val cost: Double,
    /** The main currency that day. */
    val currencyCode: String,
)

@Entity(
    tableName = "subscriptions",
    foreignKeys = [
        ForeignKey(entity = Currency::class, parentColumns = ["id"], childColumns = ["currencyId"]),
        ForeignKey(entity = PaymentMethod::class, parentColumns = ["id"], childColumns = ["paymentMethodId"], onDelete = ForeignKey.SET_NULL),
    ],
    indices = [Index("currencyId"), Index("paymentMethodId")],
)
data class Subscription(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val price: Double,
    val currencyId: Long,
    val cycle: Cycle,
    val frequency: Int,
    val nextPayment: LocalDate,
    val anchorDate: LocalDate? = null,
    val startDate: LocalDate? = null,
    val cancellationDate: LocalDate? = null,
    val paidAt: LocalDate? = null,
    val autoRenew: Boolean = true,
    val inactive: Boolean = false,
    val notify: Boolean = false,
    val notifyDaysBefore: Int? = null,
    val notes: String = "",
    val url: String = "",
    val paymentMethodId: Long? = null,
    /** Image file names in the app's logo folder. */
    val logo: String? = null,
    val logoVariant: String? = null,
    val logoTextColor: String? = null,
    val folderId: Long? = null,
    /** What took this one's place, once it is inactive. */
    val replacementSubscriptionId: Long? = null,
)

@Entity(
    tableName = "subscription_payers",
    primaryKeys = ["subscriptionId", "memberId"],
    foreignKeys = [
        ForeignKey(entity = Subscription::class, parentColumns = ["id"], childColumns = ["subscriptionId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Member::class, parentColumns = ["id"], childColumns = ["memberId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("memberId")],
)
data class SubscriptionPayer(val subscriptionId: Long, val memberId: Long)

@Entity(
    tableName = "subscription_categories",
    primaryKeys = ["subscriptionId", "categoryId"],
    foreignKeys = [
        ForeignKey(entity = Subscription::class, parentColumns = ["id"], childColumns = ["subscriptionId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Category::class, parentColumns = ["id"], childColumns = ["categoryId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("categoryId")],
)
data class SubscriptionCategory(val subscriptionId: Long, val categoryId: Long)

/** A subscription with everything needed to show it. */
data class SubscriptionDetails(
    @Embedded val subscription: Subscription,
    @Relation(parentColumn = "currencyId", entityColumn = "id") val currency: Currency,
    @Relation(parentColumn = "paymentMethodId", entityColumn = "id") val paymentMethod: PaymentMethod?,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(SubscriptionCategory::class, parentColumn = "subscriptionId", entityColumn = "categoryId"),
    )
    val categories: List<Category>,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(SubscriptionPayer::class, parentColumn = "subscriptionId", entityColumn = "memberId"),
    )
    val payers: List<Member>,
) {
    /** Null for a currency without an exchange rate. */
    val monthlyInMainCurrency: Double?
        get() = toMainCurrency(pricePerMonth(subscription.price, subscription.cycle, subscription.frequency), currency.rate)

    fun statItem() = StatItem(
        id = subscription.id,
        replacementId = subscription.replacementSubscriptionId,
        name = subscription.name,
        price = toMainCurrency(subscription.price, currency.rate),
        cycle = subscription.cycle,
        frequency = subscription.frequency,
        nextPayment = subscription.nextPayment,
        autoRenew = subscription.autoRenew,
        inactive = subscription.inactive,
        categories = categories.map { it.name },
        paymentMethod = paymentMethod?.name,
        currencyCode = currency.code,
        startDate = subscription.startDate,
        anchor = subscription.anchorDate,
        paidAt = subscription.paidAt,
        cancellationDate = subscription.cancellationDate,
        payers = payers.map { it.name },
    )

    fun exportItem() = ExportItem(
        id = subscription.id,
        name = subscription.name,
        price = subscription.price,
        symbol = currency.symbol,
        cycle = subscription.cycle,
        frequency = subscription.frequency,
        nextPayment = subscription.nextPayment,
        autoRenew = subscription.autoRenew,
        inactive = subscription.inactive,
        notify = subscription.notify,
        notifyDaysBefore = subscription.notifyDaysBefore,
        cancellationDate = subscription.cancellationDate,
        paymentMethod = paymentMethod?.name,
        categories = categories.map { it.name },
        payers = payers.map { it.name },
        notes = subscription.notes,
        url = subscription.url,
    )

    fun isPaid(today: LocalDate): Boolean = with(subscription) {
        BillingSchedule.isPaidThisCycle(paidAt, nextPayment, cycle, frequency, anchorDate, today)
    }

    fun progress(today: LocalDate): Int = with(subscription) {
        BillingSchedule.progressPercent(nextPayment, cycle, frequency, anchorDate, today)
    }
}

class Converters {
    @TypeConverter fun fromDate(date: LocalDate?): String? = date?.toString()
    @TypeConverter fun toDate(text: String?): LocalDate? = text?.let(LocalDate::parse)
    @TypeConverter fun fromCycle(cycle: Cycle): Int = cycle.id
    @TypeConverter fun toCycle(id: Int): Cycle = Cycle.fromId(id) ?: Cycle.MONTHS
}

/** A standalone app's AI provider. The key is encrypted with [Secrets]. */
@Entity(tableName = "ai_providers")
data class AiProviderRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** The server's name for the type, such as chatgpt. */
    val type: String,
    val model: String,
    val host: String = "",
    val encryptedKey: String = "",
    /** The one in use. */
    val selected: Boolean = false,
)

@Entity(tableName = "ai_recommendations")
data class AiRecommendationRow(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val description: String,
    val savings: String,
)
