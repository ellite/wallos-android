package com.wallosapp.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assume.assumeTrue
import org.junit.Test

class ServerTest {

    @Test
    fun tidiesAddresses() {
        assertEquals("https://wallos.example.com", normalizeServerUrl(" wallos.example.com/ "))
        assertEquals("http://192.168.1.2:8282", normalizeServerUrl("http://192.168.1.2:8282/index.php"))
        assertEquals("https://example.com/wallos", normalizeServerUrl("HTTPS://example.com/wallos/subscriptions.php?a=1"))
        listOf("", "ftp://example.com", "https://user:pass@example.com", "https://").forEach {
            assertThrows(it, ServerException::class.java) { normalizeServerUrl(it) }
        }
    }

    /**
     * Every call against a real server. Skipped unless WALLOS_TEST_URL and
     * WALLOS_TEST_KEY name a test account; it removes what it creates.
     */
    @Test
    fun worksAgainstAServer() {
        val url = System.getenv("WALLOS_TEST_URL")
        val key = System.getenv("WALLOS_TEST_KEY")
        assumeTrue(!url.isNullOrEmpty() && !key.isNullOrEmpty())
        val server = WallosServer(ServerClient(normalizeServerUrl(url!!), key!!))
        val before = server.snapshot()
        val tag = "app-test-${System.currentTimeMillis()}"
        fun now() = server.snapshot().data

        val wrong = assertThrows(ServerException::class.java) {
            WallosServer(ServerClient(server.baseUrl, "not-a-key")).snapshot()
        }
        assertEquals(ServerException.Problem.KEY_REJECTED, wrong.problem)

        server.saveCategory(0, "$tag & co")
        server.saveMember(0, "$tag member", "")
        server.saveFolder(0, "$tag folder", "#112233")
        server.savePaymentMethod(0, "$tag method", true)
        var data = now()
        val category = data.categories.single { it.name == "$tag & co" }
        val member = data.household.single { it.name == "$tag member" }
        val folder = data.folders.single { it.name == "$tag folder" }
        val method = data.paymentMethods.single { it.name == "$tag method" }
        try {
            val png = javaClass.getResource("/logo.png")!!.readBytes()
            val change = SubscriptionChange(
                id = 0, name = "$tag \"sub\"", price = 12.5, currencyId = data.mainCurrency, cycle = Cycle.MONTHS,
                frequency = 1, nextPayment = LocalDate.now().plusDays(10), startDate = null, cancellationDate = null,
                autoRenew = false, inactive = false, notify = true, notifyDaysBefore = null,
                notes = "**bold** <x> & more", url = "https://example.com/?a=1&b=2", paymentMethodId = null,
                folderId = folder.id, categoryIds = listOf(category.id), payerIds = listOf(member.id),
                replacementId = null, logo = LogoChange.Replace(png),
            )
            server.save(change)
            var saved = now().subscriptions.single { it.name == change.name }
            assertEquals(change.notes, saved.notes)
            assertEquals(change.url, saved.url)
            assertNull(saved.startDate)
            assertNull(saved.paymentMethodId)
            assertEquals(folder.id, saved.folderId)
            assertEquals(listOf(category.id), saved.categoryIds)
            assertEquals(listOf(member.id), saved.payerIds)
            assertEquals(-1, saved.notifyDaysBefore)

            val ids = listOf(saved.id)
            fun saved() = now().subscriptions.single { it.id == ids[0] }
            server.bulk(ids, BulkAction.NotifyDays(5))
            assertEquals(5, saved().notifyDaysBefore)
            server.bulk(ids, BulkAction.DisableNotifications)
            assertEquals(false, saved().notify)
            server.bulk(ids, BulkAction.EnableNotifications)
            assertEquals(true, saved().notify)
            server.bulk(ids, BulkAction.SetPaymentMethod(method.id))
            assertEquals(method.id, saved().paymentMethodId)
            server.bulk(ids, BulkAction.SetCategory(now().categories.first().id))
            assertEquals(listOf(now().categories.first().id), saved().categoryIds)
            // Back to what the rest of the test expects.
            server.save(change.copy(id = ids[0], logo = LogoChange.Keep))
            assertNotNull("logo stored", saved.logo)
            assertNotNull("logo served", server.logo(saved.logo!!))

            server.save(change.copy(id = saved.id, price = 13.0, paymentMethodId = method.id, folderId = null, logo = LogoChange.Keep))
            var edited = now().subscriptions.single { it.id == saved.id }
            assertEquals(13.0, edited.price, 0.001)
            assertEquals(method.id, edited.paymentMethodId)
            assertNull(edited.folderId)
            assertEquals(saved.logo, edited.logo)

            server.save(change.copy(id = saved.id, paymentMethodId = null, logo = LogoChange.Remove))
            edited = now().subscriptions.single { it.id == saved.id }
            assertNull(edited.logo)
            assertNull(edited.paymentMethodId)

            server.setPaid(saved.id, true)
            assertNotNull(now().subscriptions.single { it.id == saved.id }.paidAt)
            server.setPaid(saved.id, false)
            assertNull(now().subscriptions.single { it.id == saved.id }.paidAt)
            server.renew(saved.id)
            assertEquals(change.nextPayment.plusMonths(1).toString(), now().subscriptions.single { it.id == saved.id }.nextPayment)

            server.clone(saved.id)
            data = now()
            assertEquals(before.data.subscriptions.size + 2, data.subscriptions.size)
            data.subscriptions.filter { it.name.startsWith(tag) }.forEach { server.delete(it.id) }

            server.saveCategory(category.id, "$tag renamed")
            server.saveMember(member.id, "$tag renamed", "a@example.com")
            server.saveFolder(folder.id, "$tag renamed", "#445566")
            server.savePaymentMethod(method.id, "$tag method", false)
            data = now()
            assertEquals("$tag renamed", data.categories.single { it.id == category.id }.name)
            assertEquals("a@example.com", data.household.single { it.id == member.id }.email)
            assertEquals("#445566", data.folders.single { it.id == folder.id }.color)
            assertEquals(false, data.paymentMethods.single { it.id == method.id }.enabled)

            val currency = data.currencies.first { it.id != data.mainCurrency }
            server.saveCurrency(currency.id, currency.code, currency.name, currency.symbol, 1.2345)
            assertEquals(1.2345, now().currencies.single { it.id == currency.id }.rate, 0.00001)
            server.saveCurrency(currency.id, currency.code, currency.name, currency.symbol, currency.rate)

            server.saveCurrency(0, "$tag".take(3).uppercase(), "$tag currency", "¤", null)
            val added = now().currencies.single { it.name == "$tag currency" }
            // A new one has the server's rate of 1, and an edit without a rate keeps it.
            assertEquals(1.0, added.rate, 0.00001)
            server.saveCurrency(added.id, added.code, "$tag renamed currency", added.symbol, null)
            assertEquals("$tag renamed currency", now().currencies.single { it.id == added.id }.name)
            server.deleteCurrency(added.id)
            assertEquals(false, now().currencies.any { it.id == added.id })

            val budget = Budget.fromJson(before.data.budget)
            val changed = Budget(123.45, 50.0, PeriodType.SEMIMONTHLY, LocalDate.of(2027, 1, 5), 20, true)
            server.setBudget(changed)
            assertEquals(changed, Budget.fromJson(now().budget))
            server.setBudget(budget)

            val provider = server.rateProvider()
            if (provider == null) {
                server.setRateProvider(RateProvider.FRANKFURTER)
                assertEquals(RateProvider.FRANKFURTER, server.rateProvider())
                server.updateRates()
                server.setRateProvider(null)
                assertNull(server.rateProvider())
                val refused = assertThrows(ServerException::class.java) { server.updateRates() }
                assertEquals(ServerException.Problem.REFUSED, refused.problem)
            }

            val main = before.data.mainCurrency
            val other = now().currencies.first { it.id != main && it.rate > 0 }
            server.setMainCurrency(other.id)
            assertEquals(other.id, now().mainCurrency)
            assertEquals(1.0, now().currencies.single { it.id == other.id }.rate, 0.000001)
            server.setMainCurrency(main)

            server.savePaymentMethod(method.id, "$tag method", true, png)
            val icon = now().paymentMethods.single { it.id == method.id }.image
            assertNotNull("icon stored", icon)
            assertNotNull("icon served", server.logo(icon!!))

            val categories = now().categories.map { it.id }
            server.sortCategories(categories.drop(1).reversed())
            assertEquals(categories.take(1) + categories.drop(1).reversed(), now().categories.map { it.id })
            server.sortCategories(categories.drop(1))
            val folders = now().folders.map { it.id }
            server.sortFolders(folders.reversed())
            assertEquals(folders.reversed(), now().folders.map { it.id })
            server.sortFolders(folders)
            val methods = now().paymentMethods.map { it.id }
            server.sortPaymentMethods(methods.reversed())
            assertEquals(methods.reversed(), now().paymentMethods.map { it.id })
            server.sortPaymentMethods(methods)

            server.setNotifyDays(4)
            assertEquals(4, server.snapshot().notifyDays)
            server.setNotifyDays(before.notifyDays)

            Display.entries.forEach { setting ->
                val was = setting in before.display
                server.setDisplay(setting, !was)
                assertEquals(setting.key, !was, setting in server.snapshot().display)
                server.setDisplay(setting, was)
            }
            val limit = UPCOMING_LIMITS.first { it != before.display.upcoming }
            server.setUpcoming(limit)
            assertEquals(limit, server.snapshot().display.upcoming)
            server.setUpcoming(before.display.upcoming)
        } finally {
            now().subscriptions.filter { it.name.startsWith(tag) }.forEach { server.delete(it.id) }
            server.deleteCategory(category.id)
            server.deleteMember(member.id)
            server.deleteFolder(folder.id)
            server.deletePaymentMethod(method.id)
        }
        assertEquals(before.data.subscriptions.size, now().subscriptions.size)

        // Last, because it replaces the account with its own export: the same data under new ids.
        val export = server.export()
        val names = decodeBackup(export).subscriptions.map { it.name }.sorted()
        assertEquals(names.size, server.import(export))
        assertEquals(names, now().subscriptions.map { it.name }.sorted())
    }
}
