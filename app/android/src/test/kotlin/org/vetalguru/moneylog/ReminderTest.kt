package org.vetalguru.moneylog

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.vetalguru.moneylog.screens.Mode
import org.vetalguru.moneylog.screens.Russian
import org.vetalguru.moneylog.screens.Source
import org.vetalguru.moneylog.screens.Whose

@RunWith(RobolectricTestRunner::class)
class ReminderTest {
    private val app: MoneylogApplication = ApplicationProvider.getApplicationContext()
    private val notes = shadowOf(app.getSystemService(NotificationManager::class.java))
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))

    private fun ring() = Reminder().onReceive(app, Intent(Reminder.REMIND))

    @Test
    fun `says in the morning that a payment waits`() {
        val model = app.ui.model
        model.start(Russian, "Alex", 40, "Maria")
        ring()
        assertEquals("nothing to say", 0, notes.size())

        val rent = model.newEntry().copy(
            date = LocalDate.now().plusDays(1).toString(),
            mode = Mode.EXPENSE,
            amount = "450",
            category = "home",
            whose = Whose.MINE,
            source = Source.From("my-card"),
        )
        model.record(rent)
        val p = model.books.planned.single()
        model.store.save(p.copy(body = p.body.copy(first = LocalDate.now().toString())))
        ring()
        val note = notes.getNotification(Reminder.ID)
        assertEquals(app.ui.words.due(1), note.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Дом", note.extras.getString(Notification.EXTRA_TEXT))

        model.coming.pay(model.coming.due.single())
        ring()
        assertEquals("paid, and the notice is gone", 0, notes.size())
    }

    @Test
    fun `rings at the next nine in the morning`() {
        val zone = ZoneId.of("Europe/Kyiv")
        fun next(hour: Int): ZonedDateTime {
            Reminder.schedule(app, ZonedDateTime.of(2027, 1, 15, hour, 30, 0, 0, zone))
            return java.time.Instant.ofEpochMilli(alarms.scheduledAlarms.last().triggerAtMs).atZone(zone)
        }
        assertEquals("2027-01-15T09:00", next(8).toLocalDateTime().toString())
        assertEquals("2027-01-16T09:00", next(9).toLocalDateTime().toString())
        assertTrue("one alarm, not many", alarms.scheduledAlarms.size == 1)
    }
}
