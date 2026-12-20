package com.wallosapp.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/*
 * Which reminders are due on a day, as the server's sendnotifications and
 * sendcancellationnotifications jobs decide it.
 */

data class ReminderItem(
    val id: Long,
    val nextPayment: LocalDate,
    val cycle: Cycle,
    val inactive: Boolean,
    val notify: Boolean,
    /** Null or -1 for the default from the settings. */
    val notifyDaysBefore: Int?,
    val cancellationDate: LocalDate?,
)

sealed interface Reminder {
    val id: Long

    data class Payment(override val id: Long, val daysAhead: Int) : Reminder
    data class Cancellation(override val id: Long) : Reminder
}

fun remindersOn(items: List<ReminderItem>, today: LocalDate, defaultDays: Int): List<Reminder> {
    val active = items.filterNot { it.inactive }
    val payments = active.filter { it.notify }.mapNotNull { item ->
        val days = item.notifyDaysBefore?.takeIf { it >= 0 } ?: defaultDays
        if (ChronoUnit.DAYS.between(today, item.nextPayment) == days.toLong()) Reminder.Payment(item.id, days) else null
    }
    // Cancellation reminders do not depend on the notification switch.
    val cancellations = active.filter { it.cycle.recurring && it.cancellationDate == today }.map { Reminder.Cancellation(it.id) }
    return payments + cancellations
}
