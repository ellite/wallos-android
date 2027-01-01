package com.wallosapp.core

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/** The dashboard's sections, in the app's own order; [id] is the server's name for each. */
enum class Widget(val id: String) {
    OVERDUE("overdue"),
    UPCOMING("upcoming"),
    MONTHLY_BUDGET("monthly_budget"),
    PERIOD_BUDGET("period_budget"),
    SUBSCRIPTIONS("subscriptions"),
    SAVINGS("savings"),
    AI("ai"),
}

data class WidgetChoice(val widget: Widget, val shown: Boolean = true)

val DEFAULT_WIDGETS: List<WidgetChoice> = Widget.entries.map { WidgetChoice(it) }

/** A saved order, with whatever it does not mention after it; the default if there is none. */
fun widgetLayout(saved: JsonElement?): List<WidgetChoice> {
    val choices = (saved as? JsonArray).orEmpty().mapNotNull { item ->
        val entry = item as? JsonObject ?: return@mapNotNull null
        val id = (entry["widget_id"] as? JsonPrimitive)?.contentOrNull
        val widget = Widget.entries.firstOrNull { it.id == id } ?: return@mapNotNull null
        WidgetChoice(widget, (entry["enabled"] as? JsonPrimitive)?.booleanOrNull ?: true)
    }.distinctBy { it.widget }
    return choices + DEFAULT_WIDGETS.filter { default -> choices.none { it.widget == default.widget } }
}

fun List<WidgetChoice>.toJson(): JsonArray = JsonArray(
    map { buildJsonObject { put("widget_id", it.widget.id); put("enabled", it.shown) } },
)
