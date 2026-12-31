package com.wallosapp.core

/** The same estimates the server's statistics use. */
fun pricePerMonth(price: Double, cycle: Cycle, frequency: Int): Double {
    val every = maxOf(1, frequency)
    return when (cycle) {
        Cycle.DAYS -> price * (30.0 / every)
        Cycle.WEEKS -> price * (4.35 / every)
        Cycle.MONTHS -> price * (1.0 / every)
        Cycle.YEARS -> price / (12.0 * every)
        Cycle.ONE_TIME -> 0.0
    }
}

/** Rates are units of a currency per one of the main currency. Null when there is no usable rate. */
fun toMainCurrency(price: Double, rate: Double?): Double? =
    if (rate == null || rate <= 0.0) null else price / rate

/**
 * What the list ranks a subscription by when sorted by price, as the server's
 * getSortPrice: its price in the main currency, and per month when the list
 * shows monthly prices, so the order matches the figures shown. One-time
 * purchases have no monthly price and keep their full one, so they still rank
 * among themselves.
 */
fun sortPrice(price: Double, rate: Double?, cycle: Cycle, frequency: Int, monthly: Boolean): Double {
    val converted = toMainCurrency(price, rate) ?: price
    return if (monthly && cycle.recurring) pricePerMonth(converted, cycle, frequency) else converted
}
