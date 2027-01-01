package com.wallosapp.core

/** The web app's display switches; [key] is the server's name for each. */
enum class Display(val key: String) {
    MONTHLY_PRICE("monthly_price"),
    CONVERT_CURRENCY("convert_currency"),
    /** With [CONVERT_CURRENCY], the dashboard's prices are converted too. */
    CONVERT_DASHBOARD("convert_dashboard_prices"),
    ORIGINAL_PRICE("show_original_price"),
    PROGRESS("show_subscription_progress"),
    WEEK_STARTS_SUNDAY("week_starts_sunday"),
    DISABLED_TO_BOTTOM("disabled_to_bottom"),
    HIDE_DISABLED("hide_disabled"),
    REMOVE_BACKGROUND("remove_background"),
}

/** How many upcoming payments the dashboard can be asked to list. */
val UPCOMING_LIMITS = listOf(3, 5, 10, 20)

const val UPCOMING_KEY = "upcoming_payments_limit"

/** All off and three upcoming payments, as for a new account on the server. */
data class DisplaySettings(
    val on: Set<Display> = emptySet(),
    val upcoming: Int = UPCOMING_LIMITS.first(),
    val widgets: List<WidgetChoice> = DEFAULT_WIDGETS,
) {
    operator fun contains(setting: Display) = setting in on
}
