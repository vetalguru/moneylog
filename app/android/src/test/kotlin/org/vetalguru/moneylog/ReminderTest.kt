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
        val x = model.coming.reminders.single()
        val w = app.ui.words
        fun title() = notes.getNotification(x.operation, Reminder.ID).extras.getString(Notification.EXTRA_TITLE)
        assertEquals("no sum unless asked for", "Дом", title())
        val note = notes.getNotification(x.operation, Reminder.ID)
        assertEquals("a locked screen", w.due(1), note.publicVersion.extras.getString(Notification.EXTRA_TITLE))
        assertEquals(listOf(w.payNow, w.later), note.actions.map { it.title })
        model.coming.sumInReminder = true
        ring()
        assertEquals("Дом, " + w.money(450_00), title())

        val later = Intent(Reminder.LATER).setData(android.net.Uri.fromParts("payment", x.operation, null))
        Reminder().onReceive(app, later)
        assertEquals(0, notes.size())
        ring()
        assertEquals("not again today", 0, notes.size())
        assertTrue("nothing was recorded", model.books.operations.isEmpty())

        app.ui.confirm(x.operation)
        assertTrue(app.ui.paying)
        app.ui.pay(x, model.coming.entry(x).copy(amount = "500"))
        assertEquals(500_00L, org.vetalguru.moneylog.screens.Operations.rows(model.books).single().amount)
        assertEquals(450_00L, model.books.planned.single().body.amount)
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
