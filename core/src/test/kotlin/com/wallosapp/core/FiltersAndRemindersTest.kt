package com.wallosapp.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FiltersAndRemindersTest {

    private val item = FilterItem(
        payerIds = setOf(1, 2), categoryIds = setOf(10), folderId = 5, paymentMethodId = 7, inactive = false,
        cycle = Cycle.MONTHS, autoRenew = true, notify = false, hasCancellationDate = false, paid = false,
    )

    @Test
    fun anyWithinAGroupAndEveryGroup() {
        assertTrue(Filters().matches(item))
        assertTrue(Filters(members = setOf(2, 9), categories = setOf(10, 11)).matches(item))
        assertFalse(Filters(members = setOf(2), categories = setOf(11)).matches(item))
        assertTrue(Filters(folders = setOf(5), paymentMethods = setOf(7)).matches(item))
        assertFalse(Filters(folders = setOf(5)).matches(item.copy(folderId = null)))
        assertFalse(Filters(inactive = true).matches(item))
        assertFalse(Filters(paid = true).matches(item))
    }

    @Test
    fun renewalTypesExcludeOneTimePurchases() {
        val once = item.copy(cycle = Cycle.ONE_TIME, autoRenew = false)
        assertTrue(Filters(renewal = Renewal.AUTOMATIC).matches(item))
        assertTrue(Filters(renewal = Renewal.MANUAL).matches(item.copy(autoRenew = false)))
        assertFalse(Filters(renewal = Renewal.MANUAL).matches(once))
        assertTrue(Filters(renewal = Renewal.ONE_TIME).matches(once))
    }

    @Test
    fun notificationKinds() {
        val cancelling = item.copy(hasCancellationDate = true)
        assertTrue(Filters(notices = setOf(Notice.NONE)).matches(item))
        assertTrue(Filters(notices = setOf(Notice.CANCELLATION)).matches(cancelling))
        assertFalse(Filters(notices = setOf(Notice.NONE)).matches(cancelling))
        assertTrue(Filters(notices = setOf(Notice.NONE)).matches(cancelling.copy(cycle = Cycle.ONE_TIME)))
        assertTrue(Filters(notices = setOf(Notice.REMINDER, Notice.NONE)).matches(item.copy(notify = true)))
    }

    private val today = LocalDate.of(2026, 12, 7)
    private fun reminder(id: Long, inDays: Long, notify: Boolean = true, before: Int? = null) =
        ReminderItem(id, today.plusDays(inDays), Cycle.MONTHS, false, notify, before, null)

    @Test
    fun paymentRemindersFireOnTheirDayOnly() {
        val items = listOf(
            reminder(1, 1), reminder(2, 2), reminder(3, 0, before = 0), reminder(4, 5, before = 5),
            reminder(5, 1, before = -1), reminder(6, 1, notify = false), reminder(7, 1).copy(inactive = true),
            reminder(8, -1),
        )
        assertEquals(
            listOf(Reminder.Payment(1, 1), Reminder.Payment(3, 0), Reminder.Payment(4, 5), Reminder.Payment(5, 1)),
            remindersOn(items, today, defaultDays = 1),
        )
    }

    @Test
    fun cancellationRemindersNeedNoSwitch() {
        val due = reminder(1, 20, notify = false).copy(cancellationDate = today)
        val items = listOf(
            due,
            due.copy(id = 2, cancellationDate = today.plusDays(1)),
            due.copy(id = 3, inactive = true),
            due.copy(id = 4, cycle = Cycle.ONE_TIME),
        )
        assertEquals(listOf(Reminder.Cancellation(1)), remindersOn(items, today, defaultDays = 1))
    }
}
