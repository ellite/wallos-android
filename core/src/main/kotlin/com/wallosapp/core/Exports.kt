package com.wallosapp.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/*
 * The web app's two ways of taking the list elsewhere: its subscription export
 * (endpoints/subscriptions/export.php) and its calendar feed
 * (api/subscriptions/get_ical_feed.php). Keep them in step.
 */

data class ExportItem(
    val id: Long,
    val name: String,
    val price: Double,
    val symbol: String,
    val cycle: Cycle,
    val frequency: Int,
    val nextPayment: LocalDate,
    val autoRenew: Boolean = true,
    val inactive: Boolean = false,
    val notify: Boolean = false,
    val notifyDaysBefore: Int? = null,
    val cancellationDate: LocalDate? = null,
    val paymentMethod: String? = null,
    val categories: List<String> = emptyList(),
    val payers: List<String> = emptyList(),
    val notes: String = "",
    val url: String = "",
)

private fun cycleText(cycle: Cycle, frequency: Int): String {
    val (name, many) = when (cycle) {
        Cycle.DAYS -> "Daily" to "Days"
        Cycle.WEEKS -> "Weekly" to "Weeks"
        Cycle.MONTHS -> "Monthly" to "Months"
        Cycle.YEARS -> "Yearly" to "Years"
        Cycle.ONE_TIME -> return "One-time"
    }
    return if (frequency == 1) name else "Every $frequency $many"
}

private fun plain(price: Double) = price.toBigDecimal().stripTrailingZeros().toPlainString()

/** The web export's columns, in its order. It takes commas out of the text. */
private fun columns(item: ExportItem): List<Pair<String, String>> {
    fun String.flat() = replace(',', ' ')
    return listOf(
        "Name" to item.name.flat(),
        "Payment Cycle" to cycleText(item.cycle, item.frequency),
        "Next Payment" to item.nextPayment.toString(),
        "Renewal" to if (item.autoRenew) "Automatic" else "Manual",
        "Category" to item.categories.joinToString(" / ").flat(),
        "Payment Method" to item.paymentMethod.orEmpty().flat(),
        "Paid By" to item.payers.joinToString(" / ").flat(),
        "Price" to item.symbol + plain(item.price),
        "Notes" to item.notes.flat(),
        "URL" to item.url,
        "State" to if (item.inactive) "Disabled" else "Enabled",
        "Notifications" to if (item.notify) "Enabled" else "Disabled",
        "Cancellation Date" to item.cancellationDate?.toString().orEmpty(),
        "Active" to if (item.inactive) "No" else "Yes",
    )
}

fun subscriptionsJson(items: List<ExportItem>): String = JsonArray(
    items.map { item -> buildJsonObject { columns(item).forEach { (key, value) -> put(key, value) } } },
).toString()

/** With the mark that tells Excel the file is UTF-8. */
fun subscriptionsCsv(items: List<ExportItem>): String {
    fun field(value: String) =
        if (value.any { it == '"' || it == ',' || it == '\r' || it == '\n' }) "\"" + value.replace("\"", "\"\"") + "\"" else value
    val header = columns(ExportItem(0, "", 0.0, "", Cycle.MONTHS, 1, LocalDate.EPOCH)).map { it.first }
    val rows = listOf(header) + items.map { item -> columns(item).map { it.second } }
    return "\uFEFF" + rows.joinToString("\n") { row -> row.joinToString(",", transform = ::field) }
}

private fun escape(value: String) = value.replace("\\", "\\\\")
    .replace("\r\n", "\\n").replace("\r", "\\n").replace("\n", "\\n")
    .replace(",", "\\,").replace(";", "\\;")

/** To the format's 75 octets a line, never inside a character. */
private fun fold(line: String): String {
    val out = StringBuilder()
    var length = 0
    var index = 0
    while (index < line.length) {
        val point = line.codePointAt(index)
        val character = String(Character.toChars(point))
        val size = character.toByteArray().size
        if (length + size > 75) {
            out.append("\r\n ")
            length = 0
        }
        out.append(character)
        length += size
        index += Character.charCount(point)
    }
    return out.toString()
}

/** What a calendar entry for a payment says about it. */
fun eventDescription(item: ExportItem): String = listOf(
    "Price: ${item.symbol}${String.format(Locale.US, "%,.2f", item.price)}",
    "Category: ${item.categories.joinToString().ifEmpty { "No category" }}",
    "Payment Method: ${item.paymentMethod ?: "Unknown payment method"}",
    "Payer: ${item.payers.joinToString().ifEmpty { "Unknown member" }}",
    "Notes: ${item.notes}",
).joinToString("\n")

/**
 * The active subscriptions as the web app's calendar file has them. [notifyDays] is the general setting,
 * [serverUrl] the server the events link to, when there is one.
 */
fun calendarFile(items: List<ExportItem>, notifyDays: Int, now: Instant, serverUrl: String? = null): String {
    // Without control characters, so the address cannot start another property.
    val link = serverUrl?.filterNot { it.isISOControl() }?.trim().orEmpty()
    val date = DateTimeFormatter.BASIC_ISO_DATE
    val stamp = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC).format(now)
    val lines = mutableListOf("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//Wallos//iCalendar//EN", "NAME:Wallos", "X-WR-CALNAME:Wallos")
    items.filterNot { it.inactive }.sortedBy { it.nextPayment }.forEach { item ->
        val before = item.notifyDaysBefore
        val days = if (before == -1) notifyDays else before ?: 1
        val day = date.format(item.nextPayment)
        lines += listOf(
            "BEGIN:VEVENT",
            "UID:wallos-subscription-${item.id}@wallos",
            "DTSTAMP:$stamp",
            fold("SUMMARY:" + escape(item.name)),
            fold("DESCRIPTION:" + escape(eventDescription(item))),
            "DTSTART;VALUE=DATE:$day",
            "DTEND;VALUE=DATE:$day",
            fold("LOCATION:" + escape(item.url)),
        )
        if (link.isNotEmpty()) lines += fold("URL:$link")
        lines += listOf(
            "STATUS:CONFIRMED",
            "TRANSP:OPAQUE",
            "BEGIN:VALARM",
            "ACTION:DISPLAY",
            "DESCRIPTION:Reminder",
            "TRIGGER:-P${days}D",
            "END:VALARM",
            "END:VEVENT",
        )
    }
    lines += "END:VCALENDAR"
    return lines.joinToString("\r\n", postfix = "\r\n")
}
