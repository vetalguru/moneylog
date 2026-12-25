package org.vetalguru.moneylog

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.time.LocalTime
import java.time.ZonedDateTime
import org.vetalguru.moneylog.screens.Payment
import org.vetalguru.moneylog.ui.Ui

/**
 * Once a day, in the morning, says that planned payments wait. It reminds
 * and no more: a payment is recorded by the person, and nothing is ever paid. The system
 * picks the exact minute: nobody needs it sooner, and the battery lasts.
 */
class Reminder : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            REMIND -> show(context)
            LATER -> later(context, intent)
        }
        // A new day: another sum for it.
        Widget.update(context)
        // An alarm does not outlive a restart of the phone, and it rings once.
        schedule(context)
    }

    /** One notice for each payment. Those that no longer wait go away. */
    private fun show(context: Context) {
        val ui = (context.applicationContext as MoneylogApplication).ui
        val waiting = ui.model.coming.reminders
        val manager = context.getSystemService(NotificationManager::class.java)
        val shown = waiting.map { it.operation }.toSet()
        manager.activeNotifications.filter { it.id == ID && it.tag !in shown }.forEach { manager.cancel(it.tag, ID) }
        if (waiting.isEmpty()) return
        val channel = NotificationChannel(CHANNEL, ui.words.payments, NotificationManager.IMPORTANCE_DEFAULT)
        manager.createNotificationChannel(channel)
        for (x in waiting) manager.notify(x.operation, ID, notice(context, ui, x))
    }

    private fun notice(context: Context, ui: Ui, x: Payment): Notification {
        val w = ui.words
        val coming = ui.model.coming
        val currency = coming.payments.entry(x).currency(ui.model.books)
        val sum = if (coming.sumInReminder) ", " + w.money(x.planned.body.amount, currency) else ""
        // Each payment has an intent of its own: the address tells them apart.
        val uri = Uri.fromParts("payment", x.operation, null)
        val open = Intent(context, MainActivity::class.java).setAction(OPEN).setData(uri)
        val opens = PendingIntent.getActivity(context, 0, open, FLAGS)
        val later = Intent(context, Reminder::class.java).setAction(LATER).setData(uri)
        val puts = PendingIntent.getBroadcast(context, 0, later, FLAGS)
        val outside = Notification.Builder(
            context,
            CHANNEL,
        ).setSmallIcon(R.drawable.ic_launcher_foreground).setContentTitle(w.due(1)).build()
        return Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(coming.title(x, w) + sum)
            .setContentText(w.nearDay(x.date.toString()))
            .setContentIntent(opens)
            .setAutoCancel(true)
            // Where the phone hides what is private on the lock screen, only this is seen.
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(outside)
            // It opens the payment to be confirmed; nothing is recorded or paid by itself.
            .addAction(Notification.Action.Builder(null, w.payNow, opens).build())
            .addAction(Notification.Action.Builder(null, w.later, puts).build())
            .build()
    }

    private fun later(context: Context, intent: Intent) {
        val operation = intent.data?.schemeSpecificPart ?: return
        val coming = (context.applicationContext as MoneylogApplication).ui.model.coming
        coming.reminders.find { it.operation == operation }?.let(coming::later)
        context.getSystemService(NotificationManager::class.java).cancel(operation, ID)
    }

    companion object {
        /** The app was opened from the reminder. */
        const val OPEN = "org.vetalguru.moneylog.PAYMENTS"
        internal const val REMIND = "org.vetalguru.moneylog.REMIND"
        internal const val LATER = "org.vetalguru.moneylog.LATER"
        internal const val ID = 1
        private const val CHANNEL = "payments"
        private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        private val MORNING = LocalTime.of(9, 0)

        /** The next morning. Setting it again replaces it. */
        fun schedule(context: Context, now: ZonedDateTime = ZonedDateTime.now()) {
            val today = now.with(MORNING)
            val next = if (today > now) today else today.plusDays(1)
            val intent = Intent(context, Reminder::class.java).setAction(REMIND)
            context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                next.toInstant().toEpochMilli(),
                PendingIntent.getBroadcast(context, 0, intent, FLAGS),
            )
        }
    }
}
