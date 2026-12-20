package com.wallosapp.android

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.wallosapp.android.data.AppSettings
import com.wallosapp.android.data.RemoteStore
import com.wallosapp.android.data.SubscriptionDetails
import com.wallosapp.android.ui.formatDate
import com.wallosapp.android.ui.formatMoney
import com.wallosapp.core.Reminder
import com.wallosapp.core.ReminderItem
import com.wallosapp.core.remindersOn
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

/** Set on the intent of a tapped reminder. */
const val EXTRA_SUBSCRIPTION = "subscription"

private const val WORK = "reminders"
private const val PAYMENTS = "payments"
private const val CANCELLATIONS = "cancellations"

/** True when the app may post notifications at all. */
fun canNotify(context: Context): Boolean =
    NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

/**
 * Plans the next daily check: right away if today's time has passed without one,
 * otherwise at the next reminder time. WorkManager keeps it across reboots.
 * [fromTomorrow] is for the check itself, which must not plan another for now.
 */
fun scheduleReminders(context: Context, settings: AppSettings, policy: ExistingWorkPolicy, fromTomorrow: Boolean = false) {
    val now = LocalDateTime.now()
    val time = LocalTime.ofSecondOfDay(settings.notifyMinute * 60L)
    val today = now.toLocalDate()
    val doneToday = settings.lastReminded == today.toString()
    val at = when {
        !doneToday && now.toLocalTime().isBefore(time) -> today.atTime(time)
        !doneToday && !fromTomorrow -> now
        else -> today.plusDays(1).atTime(time)
    }
    // Through the zone, so a clock change does not shift the hour.
    val zone = ZoneId.systemDefault()
    val delay = Duration.between(now.atZone(zone), at.atZone(zone)).toMillis().coerceAtLeast(0)
    WorkManager.getInstance(context).enqueueUniqueWork(
        WORK, policy, OneTimeWorkRequestBuilder<ReminderWorker>().setInitialDelay(delay, TimeUnit.MILLISECONDS).build(),
    )
}

class ReminderWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val app = applicationContext as WallosApplication
        val settings = app.settings.settings.first()
        val now = LocalDateTime.now()
        val today = now.toLocalDate()
        val due = now.toLocalTime().toSecondOfDay() >= settings.notifyMinute * 60 && settings.lastReminded != today.toString()
        // The trend needs its weekly point even when the app stays closed.
        if (settings.isSetUp && !settings.isConnected) app.recordCost()
        // Without permission today stays open, to be sent once it is granted.
        if (settings.isSetUp && due && canNotify(applicationContext)) {
            val store = app.store()
            // Offline, the last copy of the server will have to do.
            if (store is RemoteStore) store.sync()
            // Renewals that happened since the app was last open.
            store.rollForward()
            send(AppLanguage.wrap(applicationContext), store.subscriptions.first(), today, app.settings.settings.first().notifyDays)
            app.settings.setLastReminded(today.toString())
        }
        // Appended, so it does not cancel this run.
        scheduleReminders(
            applicationContext, app.settings.settings.first(), ExistingWorkPolicy.APPEND_OR_REPLACE,
            fromTomorrow = due,
        )
        return Result.success()
    }
}

private fun channels(context: Context) {
    val manager = context.getSystemService(NotificationManager::class.java)
    listOf(PAYMENTS to R.string.channel_payments, CANCELLATIONS to R.string.channel_cancellations).forEach { (id, name) ->
        manager.createNotificationChannel(NotificationChannel(id, context.getString(name), NotificationManager.IMPORTANCE_DEFAULT))
    }
}

private fun send(context: Context, subscriptions: List<SubscriptionDetails>, today: LocalDate, defaultDays: Int) {
    val items = subscriptions.map {
        with(it.subscription) { ReminderItem(id, nextPayment, cycle, inactive, notify, notifyDaysBefore, cancellationDate) }
    }
    val byId = subscriptions.associateBy { it.subscription.id }
    for (reminder in remindersOn(items, today, defaultDays)) {
        val item = byId.getValue(reminder.id)
        val price = formatMoney(item.subscription.price, item.currency)
        when (reminder) {
            is Reminder.Payment -> {
                val due = when (reminder.daysAhead) {
                    0 -> context.getString(R.string.due_today)
                    1 -> context.getString(R.string.due_tomorrow)
                    else -> context.resources.getQuantityString(R.plurals.due_in, reminder.daysAhead, reminder.daysAhead)
                }
                post(context, PAYMENTS, reminder.id, item.subscription.name, "$price · $due")
            }
            is Reminder.Cancellation -> post(
                context, CANCELLATIONS, reminder.id, item.subscription.name,
                context.getString(R.string.cancel_today, price, formatDate(item.subscription.nextPayment)),
            )
        }
    }
}

fun sendTestNotification(context: Context) {
    val localized = AppLanguage.wrap(context)
    post(localized, PAYMENTS, 0, localized.getString(R.string.app_name), localized.getString(R.string.test_notification_body))
}

private fun post(context: Context, channel: String, id: Long, title: String, text: String) {
    if (!canNotify(context)) return
    channels(context)
    val intent = Intent(context, MainActivity::class.java)
        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra(EXTRA_SUBSCRIPTION, id)
    val open = PendingIntent.getActivity(
        context, id.toInt(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
    val notification = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_notification)
        .setColor(0xFF2563EB.toInt())
        .setContentTitle(title)
        .setContentText(text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(text))
        .setContentIntent(open)
        .setAutoCancel(true)
        .build()
    try {
        // Tagged by channel: a payment and a cancellation can both stand for one subscription.
        NotificationManagerCompat.from(context).notify(channel, id.toInt(), notification)
    } catch (error: SecurityException) {
        // The permission was withdrawn between the check and here.
    }
}
