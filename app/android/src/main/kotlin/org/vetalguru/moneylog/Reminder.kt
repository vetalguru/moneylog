package org.vetalguru.moneylog

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * Once a day, in the morning, says that planned payments wait. The system
 * picks the exact minute: nobody needs it sooner, and the battery lasts.
 */
class Reminder : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == REMIND) show(context)
        // A new day: another sum for it.
        Widget.update(context)
        // An alarm does not outlive a restart of the phone, and it rings once.
        schedule(context)
    }

    private fun show(context: Context) {
        val ui = (context.applicationContext as MoneylogApplication).ui
        val due = ui.model.coming.due
        val manager = context.getSystemService(NotificationManager::class.java)
        if (due.isEmpty()) return manager.cancel(ID)
        val w = ui.words
        manager.createNotificationChannel(NotificationChannel(CHANNEL, w.payments, NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).setAction(OPEN), FLAGS)
        val note = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(w.due(due.size))
            .setContentText(due.joinToString(", ") { ui.model.coming.title(it, w) })
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        manager.notify(ID, note)
    }

    companion object {
        /** The app was opened from the reminder. */
        const val OPEN = "org.vetalguru.moneylog.PAYMENTS"
        internal const val REMIND = "org.vetalguru.moneylog.REMIND"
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
