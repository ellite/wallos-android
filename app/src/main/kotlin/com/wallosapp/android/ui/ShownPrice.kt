package com.wallosapp.android.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.wallosapp.android.data.Currency
import com.wallosapp.android.data.SubscriptionDetails
import com.wallosapp.core.Display
import com.wallosapp.core.DisplaySettings
import com.wallosapp.core.listPrice
import com.wallosapp.core.toMainCurrency
import java.time.LocalDate

/** A price as the subscriptions page is set to show it; [original] where that differs. */
class ShownPrice(val text: String, val original: String? = null)

fun shownPrice(item: SubscriptionDetails, display: DisplaySettings, main: Currency?): ShownPrice {
    val subscription = item.subscription
    var amount = subscription.price
    var currency = item.currency
    if (Display.CONVERT_CURRENCY in display && main != null && main.code != currency.code) {
        // Without a rate the price stays in its own currency.
        toMainCurrency(amount, currency.rate)?.let {
            amount = it
            currency = main
        }
    }
    amount = listPrice(amount, subscription.cycle, subscription.frequency, Display.MONTHLY_PRICE in display)
    val original = formatMoney(subscription.price, item.currency)
        .takeIf { Display.ORIGINAL_PRICE in display && amount != subscription.price }
    return ShownPrice(formatMoney(amount, currency), original)
}

/** The price on a dashboard card: as it will be charged, unless converting there is switched on too. */
fun dashboardPrice(item: SubscriptionDetails, display: DisplaySettings, main: Currency?): ShownPrice {
    val price = item.subscription.price
    val charged = formatMoney(price, item.currency)
    if (Display.CONVERT_CURRENCY !in display || Display.CONVERT_DASHBOARD !in display ||
        main == null || main.code == item.currency.code
    ) {
        return ShownPrice(charged)
    }
    // Without a rate the price stays in its own currency.
    val converted = toMainCurrency(price, item.currency.rate) ?: return ShownPrice(charged)
    return ShownPrice(formatMoney(converted, main), charged.takeIf { Display.ORIGINAL_PRICE in display })
}

/** How far into the billing period, or null where no bar belongs. */
fun shownProgress(item: SubscriptionDetails, display: DisplaySettings, today: LocalDate): Float? =
    if (Display.PROGRESS !in display || item.subscription.inactive) null
    else item.progress(today).coerceIn(0, 100) / 100f

/** The web app's thin bar along the foot of a card. */
fun Modifier.progressBar(progress: Float?, color: Color): Modifier = if (progress == null) this else drawWithContent {
    drawContent()
    // Clear of the rounded corners.
    val inset = 16.dp.toPx()
    val height = 3.dp.toPx()
    val width = (size.width - inset * 2) * progress
    val start = if (layoutDirection == LayoutDirection.Rtl) size.width - inset - width else inset
    drawRect(color, Offset(start, size.height - height), Size(width, height))
}
