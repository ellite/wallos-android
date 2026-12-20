package com.wallosapp.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** A device in memory that already holds something. */
private class MemoryTarget : ImportTarget {
    private var nextId = 100L
    val currencyRows = mutableListOf("OLD" to 1.0 as Double?)
    val categoryRows = mutableListOf("Old category")
    val methodRows = mutableListOf("Old method")
    val subscriptionRows = mutableMapOf<Long, BackupSubscription>(1L to BackupSubscription(1, "Mine", 1.0, 1, 3, 1, "2027-01-01"))
    val replacementLinks = mutableMapOf<Long, Long>()
    val costs = mutableMapOf<String, Pair<Double, String>>()
    var main: String? = null
    var budget: Budget? = null
    var images = 0

    override suspend fun clear(keepCategories: Boolean) {
        currencyRows.clear()
        if (!keepCategories) categoryRows.clear()
        methodRows.clear()
        subscriptionRows.clear()
        replacementLinks.clear()
        costs.clear()
    }
    override suspend fun addCurrency(code: String, name: String, symbol: String, rate: Double?) =
        nextId++.also { currencyRows += code to rate }
    override suspend fun addCategory(name: String, position: Int) = nextId++.also { categoryRows += name }
    override suspend fun addPaymentMethod(name: String, enabled: Boolean, bundledIcon: String?, image: String?, position: Int) =
        nextId++.also { methodRows += name }
    override suspend fun addMember(name: String, email: String) = nextId++
    override suspend fun addFolder(name: String, color: String, position: Int) = nextId++
    override suspend fun addSubscription(subscription: BackupSubscription) = nextId++.also { subscriptionRows[it] = subscription }
    override suspend fun setReplacement(id: Long, replacementId: Long) { replacementLinks[id] = replacementId }
    override suspend fun addCost(date: String, cost: Double, currencyCode: String) { costs[date] = cost to currencyCode }
    override suspend fun setMain(currencyCode: String, budget: Budget) {
        main = currencyCode
        this.budget = budget
    }
    override suspend fun saveImage(base64: String) = "image${++images}.png"
}

class BackupTest {

    private val serverExport = javaClass.getResource("/server_export.json")!!.readText()

    @Test
    fun aServerExportReplacesWhatWasThere() = runBlocking {
        val document = decodeBackup(serverExport)
        val target = MemoryTarget()
        assertEquals(ImportResult(added = 2), importBackup(document, target))

        assertEquals(document.currencies.size, target.currencyRows.size)
        assertEquals(document.categories.size, target.categoryRows.size)
        assertEquals(2, target.subscriptionRows.size)
        assertEquals(document.currencies.first { it.id == document.mainCurrency }.code, target.main)
        assertEquals(1.25, target.currencyRows.first { it.first == "USD" }.second!!, 0.0001)
        assertEquals(80.0, target.budget!!.monthly!!, 0.001)
        val netflix = target.subscriptionRows.entries.first { it.value.name.startsWith("Netflix") }
        with(netflix.value) {
            assertEquals("Netflix \"HD\"", name)
            assertEquals("**bold** <x>", notes)
            assertEquals("https://example.com/?a=1&b=2", url)
            assertEquals("2027-01-31", anchorDate)
            assertEquals(3, notifyDaysBefore)
            assertNotNull(logo)
            assertEquals(1, categoryIds.size)
            assertEquals(1, payerIds.size)
            assertNotNull(folderId)
            assertNotNull(paymentMethodId)
        }
        val old = target.subscriptionRows.entries.first { it.value.name == "Old" }.key
        assertEquals(netflix.key, target.replacementLinks[old])
        assertEquals(1, target.images)

        // The same file again leaves the same data.
        importBackup(document, target)
        assertEquals(2, target.subscriptionRows.size)
    }

    @Test
    fun aMissingRateStaysUnknownAndNoCategoriesKeepTheOldOnes() = runBlocking {
        val document = decodeBackup(
            """{"format":"wallos-user-data","version":1,"main_currency":1,"currencies":[
                {"id":1,"name":"Euro","symbol":"E","code":"EUR","rate":0},
                {"id":2,"name":"Test","symbol":"T","code":"TST","rate":0}],"images":{}}""",
        )
        val target = MemoryTarget()
        importBackup(document, target)
        assertEquals(1.0, target.currencyRows.first { it.first == "EUR" }.second!!, 0.0001)
        assertNull(target.currencyRows.first { it.first == "TST" }.second)
        assertEquals(listOf("Old category"), target.categoryRows)
    }

    @Test
    fun survivesItsOwnRoundTrip() {
        val document = decodeBackup(serverExport)
        assertEquals(document, decodeBackup(encodeBackup(document)))
    }

    @Test
    fun refusesWhatTheServerRefuses() {
        val good = decodeBackup(serverExport)
        val first = good.subscriptions.first()
        val bad = listOf(
            "not json",
            """{"format":"other","version":1}""",
            encodeBackup(good.copy(mainCurrency = 999999)),
            encodeBackup(good.copy(version = 2)),
            encodeBackup(good.copy(subscriptions = listOf(first.copy(cycle = 9)))),
            encodeBackup(good.copy(subscriptions = listOf(first.copy(frequency = 0)))),
            encodeBackup(good.copy(subscriptions = listOf(first.copy(nextPayment = "2027-02-30")))),
            encodeBackup(good.copy(subscriptions = listOf(first.copy(currencyId = 999999)))),
            encodeBackup(good.copy(subscriptions = listOf(first, first))),
        )
        bad.forEach { assertThrows(it.take(80), BackupException::class.java) { decodeBackup(it) } }
    }
}
