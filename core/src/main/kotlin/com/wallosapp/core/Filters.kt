package com.wallosapp.core

/*
 * The web list's filters (endpoints/subscriptions/get.php): any of the choices
 * within one group, and every group that has a choice.
 */

enum class Renewal { AUTOMATIC, MANUAL, ONE_TIME }

enum class Notice { REMINDER, CANCELLATION, NONE }

data class FilterItem(
    val payerIds: Set<Long>,
    val categoryIds: Set<Long>,
    val folderId: Long?,
    val paymentMethodId: Long?,
    val inactive: Boolean,
    val cycle: Cycle,
    val autoRenew: Boolean,
    val notify: Boolean,
    val hasCancellationDate: Boolean,
    val paid: Boolean,
)

data class Filters(
    val members: Set<Long> = emptySet(),
    val categories: Set<Long> = emptySet(),
    val folders: Set<Long> = emptySet(),
    val paymentMethods: Set<Long> = emptySet(),
    val inactive: Boolean? = null,
    val renewal: Renewal? = null,
    val notices: Set<Notice> = emptySet(),
    val paid: Boolean? = null,
) {
    val isEmpty get() = this == Filters()

    fun matches(item: FilterItem): Boolean {
        // A one-time purchase has nothing to cancel.
        val cancellable = item.hasCancellationDate && item.cycle.recurring
        return (members.isEmpty() || item.payerIds.any(members::contains)) &&
            (categories.isEmpty() || item.categoryIds.any(categories::contains)) &&
            (folders.isEmpty() || item.folderId in folders) &&
            (paymentMethods.isEmpty() || item.paymentMethodId in paymentMethods) &&
            (inactive == null || item.inactive == inactive) &&
            when (renewal) {
                null -> true
                Renewal.ONE_TIME -> !item.cycle.recurring
                Renewal.AUTOMATIC -> item.cycle.recurring && item.autoRenew
                Renewal.MANUAL -> item.cycle.recurring && !item.autoRenew
            } &&
            (notices.isEmpty() || notices.any {
                when (it) {
                    Notice.REMINDER -> item.notify
                    Notice.CANCELLATION -> cancellable
                    Notice.NONE -> !item.notify && !cancellable
                }
            }) &&
            (paid == null || item.paid == paid)
    }
}
