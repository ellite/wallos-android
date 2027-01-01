package com.wallosapp.core

import java.time.LocalDate
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put

/** What happens to a subscription's logo when it is saved. */
sealed interface LogoChange {
    data object Keep : LogoChange
    data object Remove : LogoChange
    class Replace(val png: ByteArray) : LogoChange
}

data class SubscriptionChange(
    /** 0 for a new one. */
    val id: Long,
    val name: String,
    val price: Double,
    val currencyId: Long,
    val cycle: Cycle,
    val frequency: Int,
    val nextPayment: LocalDate,
    val startDate: LocalDate?,
    val cancellationDate: LocalDate?,
    val autoRenew: Boolean,
    val inactive: Boolean,
    val notify: Boolean,
    val notifyDaysBefore: Int?,
    val notes: String,
    val url: String,
    val paymentMethodId: Long?,
    val folderId: Long?,
    /** The server wants at least one of each, so pass its defaults when none are chosen. */
    val categoryIds: List<Long>,
    val payerIds: List<Long>,
    val replacementId: Long?,
    val logo: LogoChange = LogoChange.Keep,
)

data class Snapshot(val data: BackupDocument, val notifyDays: Int, val display: DisplaySettings = DisplaySettings())

/** The server's API in the app's terms. Every call throws [ServerException] on failure. */
class WallosServer(internal val client: ServerClient) {

    val baseUrl get() = client.baseUrl

    /** A file the web app serves, fetched with everything the server asks for. */
    fun download(path: String): ByteArray? = client.download(path)

    /** Everything the app mirrors, without the images. */
    fun snapshot(): Snapshot {
        val data = parseBackup(export(withImages = false))
        val settings = client.call("api/notifications/get_notification_settings.php")["notification_settings"] as? JsonObject
        val display = client.call("api/settings/get_settings.php")["settings"] as? JsonObject
        return Snapshot(
            data,
            notifyDays = (settings?.get("days") as? JsonPrimitive)?.intOrNull ?: 1,
            display = DisplaySettings(
                on = Display.entries.filter { (display?.get(it.key) as? JsonPrimitive)?.intOrNull == 1 }.toSet(),
                upcoming = (display?.get(UPCOMING_KEY) as? JsonPrimitive)?.intOrNull?.takeIf { it in UPCOMING_LIMITS }
                    ?: UPCOMING_LIMITS.first(),
                widgets = widgetLayout(display?.get("dashboard_widgets")),
            ),
        )
    }

    /** The export document as text, which is also a backup file. */
    fun export(withImages: Boolean = true): String {
        val answer = client.call("api/data/export_data.php", mapOf("images" to if (withImages) "1" else "0"))
        // An older server has no export at all, which the client reports as such.
        return answer["data"]?.toString() ?: throw ServerException(ServerException.Problem.NOT_WALLOS)
    }

    /** Replaces the account's data with the file's; returns how many subscriptions it now has from it. */
    fun import(text: String): Int {
        val answer = client.call("api/data/import_data.php", upload = Upload("file", "backup.json", text.toByteArray()))
        val added = (answer["added"] as? JsonObject)?.get("subscriptions") as? JsonPrimitive
        return added?.intOrNull ?: 0
    }

    fun logo(name: String): ByteArray? =
        if (Regex("^[A-Za-z0-9._ -]+$").matches(name) && !name.startsWith(".")) {
            client.download("images/uploads/logos/" + name.replace(" ", "%20"))
        } else {
            null
        }

    fun save(change: SubscriptionChange) {
        val new = change.id == 0L
        val fields = buildMap {
            put("action", if (new) "add" else "edit")
            if (!new) put("id", change.id.toString())
            put("name", change.name)
            put("price", change.price.toBigDecimal().toPlainString())
            put("currency_id", change.currencyId.toString())
            put("cycle", change.cycle.id.toString())
            put("frequency", change.frequency.toString())
            put("next_payment", change.nextPayment.toString())
            // Empty clears; left out, the server would put today.
            put("start_date", change.startDate?.toString().orEmpty())
            put("cancellation_date", change.cancellationDate?.toString().orEmpty())
            put("auto_renew", flag(change.autoRenew))
            put("inactive", flag(change.inactive))
            put("notify", flag(change.notify))
            put("notify_days_before", (change.notifyDaysBefore ?: -1).toString())
            put("notes", change.notes)
            put("url", change.url)
            // When adding, an empty value would be read as method 0 and refused.
            if (change.paymentMethodId != null) put("payment_method_id", change.paymentMethodId.toString())
            else if (!new) put("payment_method_id", "")
            put("folder_id", (change.folderId ?: 0).toString())
            put("category_id", change.categoryIds.joinToString(","))
            put("payer_user_id", change.payerIds.joinToString(","))
            put("replacement_subscription_id", change.replacementId?.toString().orEmpty())
            if (change.logo is LogoChange.Remove) put("remove_logo", "1")
        }
        val upload = (change.logo as? LogoChange.Replace)?.let { Upload("logo", "logo.png", it.png) }
        client.call("api/subscriptions/set_subscriptions.php", fields, upload)
    }

    fun delete(id: Long) = act("api/subscriptions/set_subscriptions.php", "action" to "delete", "id" to "$id")
    fun clone(id: Long) = act("api/subscriptions/clone.php", "id" to "$id")
    fun renew(id: Long) = act("api/subscriptions/renew.php", "id" to "$id")
    fun setPaid(id: Long, paid: Boolean) =
        act("api/subscriptions/${if (paid) "mark_paid" else "unmark_paid"}.php", "id" to "$id")

    fun bulk(ids: Collection<Long>, action: BulkAction) {
        val value = action.value?.let { listOf("value" to it.toString()) }.orEmpty()
        act(
            "api/subscriptions/bulk_edit.php",
            "ids" to ids.joinToString(","), "action" to action.id, *value.toTypedArray(),
        )
    }

    fun saveCategory(id: Long, name: String) = save("api/categories/set_categories.php", id, "name" to name)
    fun deleteCategory(id: Long) = delete("api/categories/set_categories.php", id)
    /** [ids] without "No category", which keeps the first place. */
    fun sortCategories(ids: List<Long>) = sort("api/categories/set_categories.php", ids)

    fun saveMember(id: Long, name: String, email: String) =
        save("api/household/set_household.php", id, "name" to name, "email" to email)
    fun deleteMember(id: Long) = delete("api/household/set_household.php", id)

    fun saveFolder(id: Long, name: String, color: String) =
        save("api/folders/set_folders.php", id, "name" to name, "color" to color)
    fun deleteFolder(id: Long) = delete("api/folders/set_folders.php", id)
    fun sortFolders(ids: List<Long>) = sort("api/folders/set_folders.php", ids)

    fun sortPaymentMethods(ids: List<Long>) {
        val fields = ids.withIndex().associate { (index, id) -> "paymentMethodIds[$index]" to id.toString() }
        client.call("api/payment_methods/sort_payment_methods.php", fields)
    }

    private fun sort(path: String, ids: List<Long>) {
        client.call(path, mapOf("action" to "sort", "ids" to ids.joinToString(",")))
    }

    /** [icon] is a PNG to use from now on; null leaves it as it is. */
    fun savePaymentMethod(id: Long, name: String, enabled: Boolean, icon: ByteArray? = null) = save(
        "api/payment_methods/set_payment_methods.php", id, "name" to name, "enabled" to flag(enabled),
        upload = icon?.let { Upload("paymenticon", "icon.png", it) },
    )
    fun deletePaymentMethod(id: Long) = delete("api/payment_methods/set_payment_methods.php", id)

    /** Without a [rate] a new currency gets the server's 1 and an edited one keeps its rate. */
    fun saveCurrency(id: Long, code: String, name: String, symbol: String, rate: Double?) = save(
        "api/currencies/set_currencies.php", id,
        *listOfNotNull(
            "code" to code, "name" to name, "symbol" to symbol,
            rate?.let { "rate" to it.toBigDecimal().toPlainString() },
        ).toTypedArray(),
    )

    fun deleteCurrency(id: Long) = delete("api/currencies/set_currencies.php", id)

    /** An amount of 0 removes that budget. */
    fun setBudget(budget: Budget) {
        fun amount(value: Double?) = (value ?: 0.0).toBigDecimal().toPlainString()
        val fields = buildList {
            add("monthly_budget" to amount(budget.monthly))
            add("period_budget" to amount(budget.period))
            add("budget_period_type" to budget.type.id)
            budget.anchor?.let { add("budget_period_anchor_date" to it.toString()) }
            add("budget_period_second_day" to budget.secondDay.toString())
            add("use_custom_period" to flag(budget.usePeriod))
        }
        client.call("api/users/set_budget.php", fields.toMap())
    }

    /** The provider the server fetches rates from, null when there is none. */
    fun rateProvider(): RateProvider? {
        val fixer = client.call("api/fixer/get_fixer.php")["fixer"] as? JsonObject
        return RateProvider.fromId((fixer?.get("provider") as? JsonPrimitive)?.intOrNull)
    }

    /** Null turns fetching off. A keyed provider needs its key each time. */
    fun setRateProvider(provider: RateProvider?, key: String = "") = act(
        "api/fixer/set_fixer.php",
        "provider" to (provider?.id ?: 0).toString(),
        "fixer_api_key" to if (provider?.needsKey == true) key else "",
    )

    fun updateRates() = act("api/currencies/update_rates.php")

    fun setMainCurrency(id: Long) = act("api/users/set_profile.php", "main_currency" to "$id")

    fun setDisplay(setting: Display, on: Boolean) {
        client.call("api/settings/set_settings.php", mapOf(setting.key to if (on) "1" else "0"))
    }

    fun setWidgets(widgets: List<WidgetChoice>) {
        client.callJson("api/settings/set_dashboard_widgets.php", buildJsonObject { put("widgets", widgets.toJson()) })
    }

    fun setUpcoming(limit: Int) {
        client.call("api/settings/set_settings.php", mapOf(UPCOMING_KEY to limit.toString()))
    }

    fun setNotifyDays(days: Int) {
        val current = client.call("api/notifications/get_notification_settings.php")["notification_settings"] as? JsonObject
        // The server saves this pair together, so the other one is sent back.
        val summary = (current?.get("period_summary_at_period_start") as? JsonPrimitive)?.intOrNull ?: 0
        client.callJson(
            "api/notifications/set_notification_settings.php",
            buildJsonObject {
                put("channel", "general")
                put("days", days)
                put("period_summary_at_period_start", summary)
            },
        )
    }

    private fun flag(value: Boolean) = if (value) "1" else "0"

    private fun act(path: String, vararg fields: Pair<String, String>) {
        client.call(path, fields.toMap())
    }

    private fun save(path: String, id: Long, vararg fields: Pair<String, String>, upload: Upload? = null) {
        val action = if (id == 0L) mapOf("action" to "add") else mapOf("action" to "edit", "id" to "$id")
        client.call(path, action + fields, upload)
    }

    private fun delete(path: String, id: Long) = act(path, "action" to "delete", "id" to "$id")
}
