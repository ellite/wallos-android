package com.wallosapp.core

/** What can be done to several subscriptions at once, as on the web; [id] is the server's name for it. */
sealed class BulkAction(val id: String, val value: Long? = null) {
    data object EnableNotifications : BulkAction("enable_notifications")
    data object DisableNotifications : BulkAction("disable_notifications")
    /** Also turns the notifications on. -1 stands for the default notice. */
    data class NotifyDays(val days: Int) : BulkAction("set_notify_days", days.toLong())
    /** Replaces whatever categories each one had. */
    data class SetCategory(val categoryId: Long) : BulkAction("set_category", categoryId)
    data class SetPaymentMethod(val paymentMethodId: Long) : BulkAction("set_payment_method", paymentMethodId)
    data object Delete : BulkAction("delete")
}
