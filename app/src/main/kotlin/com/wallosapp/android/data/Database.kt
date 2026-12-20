package com.wallosapp.android.data

import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverters
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface WallosDao {
    @Transaction
    @Query("SELECT * FROM subscriptions ORDER BY inactive, nextPayment, name COLLATE NOCASE")
    fun subscriptions(): Flow<List<SubscriptionDetails>>

    @Query("SELECT * FROM subscriptions")
    suspend fun allSubscriptions(): List<Subscription>

    @Query("SELECT * FROM subscriptions WHERE id = :id")
    suspend fun subscription(id: Long): Subscription?

    @Insert suspend fun insert(subscription: Subscription): Long
    @Update suspend fun update(subscription: Subscription)
    @Delete suspend fun delete(subscription: Subscription)

    @Query("DELETE FROM subscription_categories WHERE subscriptionId = :subscriptionId")
    suspend fun clearCategories(subscriptionId: Long)

    @Insert suspend fun link(links: List<SubscriptionCategory>)

    @Query("SELECT * FROM currencies ORDER BY name")
    fun currencies(): Flow<List<Currency>>

    @Query("SELECT COUNT(*) FROM currencies")
    suspend fun currencyCount(): Int

    @Query("SELECT * FROM categories ORDER BY sortOrder, id")
    fun categories(): Flow<List<Category>>

    @Query("SELECT * FROM payment_methods ORDER BY sortOrder, id")
    fun paymentMethods(): Flow<List<PaymentMethod>>

    @Insert suspend fun insert(category: Category): Long
    @Update suspend fun update(category: Category)
    @Delete suspend fun delete(category: Category)
    @Insert suspend fun insert(method: PaymentMethod): Long
    @Update suspend fun update(method: PaymentMethod)
    @Delete suspend fun delete(method: PaymentMethod)
    @Update suspend fun update(currency: Currency)
    @Delete suspend fun delete(currency: Currency)

    @Query("SELECT COUNT(*) FROM subscriptions WHERE currencyId = :id")
    suspend fun currencyUses(id: Long): Int

    @Query("SELECT categoryId FROM subscription_categories")
    fun usedCategoryIds(): Flow<List<Long>>

    @Query("SELECT categoryId FROM subscription_categories WHERE subscriptionId = :subscriptionId")
    suspend fun categoryIds(subscriptionId: Long): List<Long>

    @Query("SELECT COUNT(*) FROM subscription_categories WHERE categoryId = :id")
    suspend fun categoryUses(id: Long): Int

    @Query("SELECT COUNT(*) FROM subscriptions WHERE paymentMethodId = :id")
    suspend fun paymentMethodUses(id: Long): Int

    @Query("SELECT * FROM household ORDER BY id")
    fun members(): Flow<List<Member>>

    @Query("SELECT * FROM folders ORDER BY sortOrder, id")
    fun folders(): Flow<List<Folder>>

    @Transaction
    @Query("SELECT * FROM subscriptions ORDER BY id")
    suspend fun allDetails(): List<SubscriptionDetails>

    @Query("SELECT memberId FROM subscription_payers WHERE subscriptionId = :subscriptionId")
    suspend fun payerIds(subscriptionId: Long): List<Long>

    @Query("DELETE FROM subscription_payers WHERE subscriptionId = :subscriptionId")
    suspend fun clearPayers(subscriptionId: Long)

    @Insert suspend fun linkPayers(links: List<SubscriptionPayer>)

    @Query("UPDATE subscriptions SET replacementSubscriptionId = NULL WHERE replacementSubscriptionId = :id")
    suspend fun forgetReplacement(id: Long)

    @Query("UPDATE subscriptions SET replacementSubscriptionId = :replacementId WHERE id = :id")
    suspend fun setReplacement(id: Long, replacementId: Long)

    @Query("UPDATE subscriptions SET folderId = NULL WHERE folderId = :id")
    suspend fun emptyFolder(id: Long)

    @Insert suspend fun insert(member: Member): Long
    @Update suspend fun update(member: Member)
    @Delete suspend fun delete(member: Member)
    @Insert suspend fun insert(folder: Folder): Long
    @Update suspend fun update(folder: Folder)
    @Delete suspend fun delete(folder: Folder)
    @Insert suspend fun insert(currency: Currency): Long

    @Query("SELECT COUNT(*) FROM subscription_payers WHERE memberId = :id")
    suspend fun memberUses(id: Long): Int

    /* Emptying, children first, when the copy of a server is replaced. */
    @Query("DELETE FROM subscription_categories") suspend fun clearAllCategoryLinks()
    @Query("DELETE FROM subscription_payers") suspend fun clearAllPayerLinks()
    @Query("DELETE FROM subscriptions") suspend fun clearSubscriptions()
    @Query("DELETE FROM currencies") suspend fun clearCurrencies()
    @Query("DELETE FROM categories") suspend fun clearCategoryList()
    @Query("DELETE FROM payment_methods") suspend fun clearPaymentMethods()
    @Query("DELETE FROM household") suspend fun clearMembers()
    @Query("DELETE FROM folders") suspend fun clearFolders()

    @Query("SELECT * FROM cost_history ORDER BY date")
    fun costHistory(): Flow<List<CostRecord>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun offer(record: CostRecord)

    @Query("DELETE FROM cost_history") suspend fun clearCostHistory()

    @Query("UPDATE payment_methods SET icon = :icon WHERE icon IS NULL AND name = :name")
    suspend fun giveIcon(name: String, icon: String)

    @Query("SELECT * FROM ai_providers ORDER BY id")
    fun aiProviders(): Flow<List<AiProviderRow>>

    @Query("SELECT * FROM ai_providers ORDER BY id")
    suspend fun aiProviderList(): List<AiProviderRow>

    @Query("DELETE FROM ai_providers")
    suspend fun clearAiProviders()

    @Insert suspend fun insertAiProviders(providers: List<AiProviderRow>)

    @Query("SELECT * FROM ai_recommendations ORDER BY id")
    fun aiRecommendations(): Flow<List<AiRecommendationRow>>

    @Query("DELETE FROM ai_recommendations")
    suspend fun clearAiRecommendations()

    @Query("DELETE FROM ai_recommendations WHERE id = :id")
    suspend fun deleteAiRecommendation(id: Long)

    @Insert suspend fun insertAiRecommendations(rows: List<AiRecommendationRow>)

    @Insert suspend fun insertCurrencies(currencies: List<Currency>)
    @Insert suspend fun insertCategories(categories: List<Category>)
    @Insert suspend fun insertPaymentMethods(methods: List<PaymentMethod>)
}

@Database(
    entities = [
        Currency::class, Category::class, PaymentMethod::class, Subscription::class, SubscriptionCategory::class,
        Member::class, Folder::class, SubscriptionPayer::class, CostRecord::class,
        AiProviderRow::class, AiRecommendationRow::class,
    ],
    version = 4,
    // 2 added logos, household, folders and replacements.
    // 3 added the cost history.
    // 4 added the AI providers and recommendations of a standalone app.
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)],
)
@TypeConverters(Converters::class)
abstract class WallosDatabase : RoomDatabase() {
    abstract fun dao(): WallosDao
}
