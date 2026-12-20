package com.wallosapp.android.data

/** Where the server keeps the payment icons it ships; the app has the same files. */
const val BUNDLED_ICONS = "images/uploads/icons/"

/** The starting data a new Wallos account gets (English names). */
object Defaults {
    /** code, name, symbol */
    val currencies = listOf(
        Triple("EUR", "Euro", "€"),
        Triple("USD", "US Dollar", "\$"),
        Triple("JPY", "Japanese Yen", "¥"),
        Triple("BGN", "Bulgarian Lev", "лв"),
        Triple("CZK", "Czech Republic Koruna", "Kč"),
        Triple("DKK", "Danish Krone", "kr"),
        Triple("GBP", "British Pound Sterling", "£"),
        Triple("HUF", "Hungarian Forint", "Ft"),
        Triple("PLN", "Polish Zloty", "zł"),
        Triple("RON", "Romanian Leu", "lei"),
        Triple("SEK", "Swedish Krona", "kr"),
        Triple("CHF", "Swiss Franc", "Fr"),
        Triple("ISK", "Icelandic Króna", "kr"),
        Triple("NOK", "Norwegian Krone", "kr"),
        Triple("RUB", "Russian Ruble", "₽"),
        Triple("TRY", "Turkish Lira", "₺"),
        Triple("AUD", "Australian Dollar", "\$"),
        Triple("BRL", "Brazilian Real", "R\$"),
        Triple("CAD", "Canadian Dollar", "\$"),
        Triple("CNY", "Chinese Yuan", "¥"),
        Triple("HKD", "Hong Kong Dollar", "HK\$"),
        Triple("IDR", "Indonesian Rupiah", "Rp"),
        Triple("ILS", "Israeli New Sheqel", "₪"),
        Triple("INR", "Indian Rupee", "₹"),
        Triple("KRW", "South Korean Won", "₩"),
        Triple("MXN", "Mexican Peso", "Mex\$"),
        Triple("MYR", "Malaysian Ringgit", "RM"),
        Triple("NZD", "New Zealand Dollar", "NZ\$"),
        Triple("PHP", "Philippine Peso", "₱"),
        Triple("SGD", "Singapore Dollar", "S\$"),
        Triple("THB", "Thai Baht", "฿"),
        Triple("ZAR", "South African Rand", "R"),
        Triple("UAH", "Ukrainian Hryvnia", "₴"),
        Triple("TWD", "New Taiwan Dollar", "NT\$"),
    )

    val categories = listOf(
        "No category",
        "Entertainment",
        "Music",
        "Utilities",
        "Food & Beverages",
        "Health & Wellbeing",
        "Productivity",
        "Banking",
        "Transport",
        "Education",
        "Insurance",
        "Gaming",
        "News & Magazines",
        "Software",
        "Technology",
        "Cloud Services",
        "Charity & Donations",
    )

    val paymentMethods = listOf(
        "PayPal",
        "Credit Card",
        "Bank Transfer",
        "Direct Debit",
        "Money",
        "Google Pay",
        "Samsung Pay",
        "Apple Pay",
        "Crypto",
        "Klarna",
        "Amazon Pay",
        "SEPA",
        "Skrill",
        "Sofort",
        "Stripe",
        "Affirm",
        "AliPay",
        "Elo",
        "Facebook Pay",
        "GiroPay",
        "iDeal",
        "Union Pay",
        "Interac",
        "WeChat",
        "Paysafe",
        "Poli",
        "Qiwi",
        "ShopPay",
        "Venmo",
        "VeriFone",
        "WebMoney",
    )

    /** The icon of a default payment method, named after it. */
    fun paymentIcon(name: String) = BUNDLED_ICONS + name.lowercase().replace(" ", "") + ".png"
}
