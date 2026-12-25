package org.vetalguru.moneylog.screens

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.client.Every
import org.vetalguru.moneylog.client.Kinds

class PaymentsTest {
    private val desk = Desk("phone")
    private val app get() = desk.app
    private fun rent(date: LocalDate, every: Every = Every.MONTH, whose: Whose = Whose.MINE) = desk.type("450").copy(category = "home", whose = whose, date = date.toString(), every = every, party = "Rent")

    private val days get() = app.coming.payments.until(DAY.plusYears(1)).map { it.date }

    @Test
    fun `a day to come makes a plan and no operation`() {
        val before = desk.balance("my-card")
        val next = app.record(rent(DAY.plusDays(3), Every.ONCE))!!
        assertEquals(DAY.toString(), next.date)
        assertEquals(before, desk.balance("my-card"))
        assertTrue(app.coming.due.isEmpty())
        assertEquals(listOf(DAY.plusDays(3)), days)
    }

    @Test
    fun `recorded today and again every month`() {
        assertNotNull(app.record(rent(DAY)))
        assertEquals(1, desk.books.operations.size)
        assertEquals(DAY.plusMonths(1), days.first())
        assertEquals(12, days.size)
    }

    @Test
    fun `the 31st comes back after a short month`() {
        val first = LocalDate.of(2027, 1, 31)
        app.record(rent(first))
        assertEquals(listOf("2027-01-31", "2027-02-28", "2027-03-31", "2027-04-30"), days.take(4).map { it.toString() })
    }

    @Test
    fun `every kind of repeat`() {
        for ((every, second) in mapOf(
            Every.WEEK to DAY.plusWeeks(1),
            Every.MONTH to DAY.plusMonths(1),
            Every.QUARTER to DAY.plusMonths(3),
            Every.YEAR to DAY.plusYears(1),
        )) {
            val d = Desk("d")
            d.app.record(rent(DAY, every))
            assertEquals(second, d.app.coming.payments.next.single().date)
        }
    }

    /** Planned some days ago, due today. */
    private fun due(whose: Whose = Whose.MINE, every: Every = Every.MONTH): Payment {
        app.record(rent(DAY.plusDays(1), every, whose))
        val p = desk.books.planned.single()
        desk.store.save(p.copy(body = p.body.copy(first = DAY.minusDays(1).toString())))
        return app.coming.due.single()
    }

    @Test
    fun `one tap records it on its own day, and can be taken back`() {
        val x = due(Whose.SHARED)
        val undo = app.coming.pay(x)!!
        val rows = Operations.rows(desk.books)
        assertEquals(listOf(DAY.minusDays(1).toString() to 450_00L), rows.map { it.date to it.amount })
        assertEquals("the family owes for it", Whose.SHARED, rows.single().whose)
        assertTrue(app.coming.due.isEmpty())
        undo()
        assertEquals(x, app.coming.due.single())
        assertTrue(desk.books.operations.isEmpty())
    }

    @Test
    fun `another sum this time, the plan stays`() {
        val x = due()
        app.record(app.coming.payments.entry(x).copy(amount = "512", date = DAY.toString()))
        assertEquals(512_00L, Operations.rows(desk.books).single().amount)
        assertTrue(app.coming.due.isEmpty())
        assertEquals(450_00L, app.coming.payments.next.single().planned.body.amount)
    }

    @Test
    fun `skipped, and taken back`() {
        val x = due()
        val undo = app.coming.skip(x)
        assertEquals(DAY.minusDays(1).plusMonths(1), app.coming.payments.next.single().date)
        undo()
        assertEquals(x, app.coming.due.single())
        app.record(rent(DAY.plusDays(2), Every.ONCE))
        val once = app.coming.payments.next.last()
        app.coming.skip(once)
        assertEquals("a single one is over", 1, app.coming.payments.next.size)
    }

    @Test
    fun `paid on two devices with no network, recorded once`() {
        val x = due()
        val computer = Desk("computer", start = false)
        computer.store.load(desk.store.backup())
        assertNotNull(app.coming.pay(x))
        assertNotNull(computer.app.coming.pay(computer.app.coming.due.single()))
        computer.store.load(desk.store.backup())
        assertEquals(1, computer.books.operations.size)
        assertEquals(desk.books.operation(x.operation).map { it.id }, computer.books.operation(x.operation).map { it.id })
    }

    @Test
    fun `changed and deleted, what was paid stays`() {
        app.coming.pay(due())
        val p = desk.books.planned.single()
        val e = app.coming.payments.template(p)
        assertEquals(DAY.minusDays(1).plusMonths(1).toString(), e.date)
        assertFalse(app.coming.replan(p, e.copy(amount = "")))
        app.coming.replan(p, e.copy(amount = "500", every = Every.QUARTER))
        val x = app.coming.payments.until(DAY.plusMonths(5))
        assertEquals(listOf(500_00L, 500_00L), x.map { it.planned.body.amount })
        desk.store.delete(desk.books.planned.single())
        assertTrue(desk.books.planned.isEmpty())
        assertEquals(1, desk.books.operations.size)
    }

    @Test
    fun `a salary, a transfer, a purchase someone else pays`() {
        val day = DAY.plusDays(1).toString()
        val income = desk.type("10000", app.newEntry().inMode(Mode.INCOME)).copy(category = "salary", date = day)
        val transfer = desk.type("100", app.newEntry().inMode(Mode.TRANSFER)).copy(target = "my-cash", date = day)
        val hers = rent(DAY.plusDays(1), whose = Whose.SHARED).copy(source = Source.Someone(desk.maria.id))
        val split = rent(DAY.plusDays(1), whose = Whose.SPLIT).copy(own = "50")
        for (e in listOf(income, transfer, hers, split)) {
            val before = desk.books.planned
            assertNotNull(app.record(e))
            val again = app.coming.payments.template(desk.books.planned.single { it !in before })
            assertEquals(e.copy(id = null), again.copy(whose = e.whose))
        }
        assertEquals(4, app.coming.payments.until(DAY.plusDays(1)).map { app.coming.pay(it) }.filterNotNull().size)
        assertEquals(4, Operations.rows(desk.books).size)
    }

    @Test
    fun `dollars ask for the rate where none is known`() {
        val e = desk.type("100", app.newEntry()).copy(source = Source.From("envelope-usd"), category = "gifts", rate = "41,5", date = DAY.plusDays(1).toString())
        app.record(e)
        val x = app.coming.payments.next.single()
        assertNull(app.coming.pay(x))
        assertEquals(Missing.RATE, desk.missing(app.coming.payments.entry(x)))
        assertEquals(100_00L, x.planned.body.amount)
    }

    @Test
    fun `it is a record of its own kind`() {
        app.record(rent(DAY.plusDays(1)))
        val r = desk.store.backup().records.single { it.kind == Kinds.PLANNED }
        assertEquals(desk.books.me, r.book)
    }

    @Test
    fun `paid more than planned, and the plan stays unless asked`() {
        val x = due()
        val e = app.coming.entry(x)
        assertEquals("the planned sum is filled in", "450", e.amount)
        assertNull("the same sum", app.coming.otherSum(x, e))
        val paid = desk.type("512,40", e).copy(source = Source.From("my-cash"))
        assertEquals("the first digit starts anew", "512,40", paid.amount)
        assertEquals("4500", e.copy(fresh = false).press("0").amount)
        assertEquals("45", e.press(Entry.BACK).press("5").press(Entry.BACK).amount)
        assertNotNull(app.coming.pay(x, paid))
        val row = Operations.rows(desk.books).single()
        assertEquals(512_40L to desk.books.account("my-cash")!!.name, row.amount to row.account)
        assertEquals(450_00L, app.coming.payments.next.single().planned.body.amount)
        val sum = app.coming.otherSum(x, paid)!!
        val undo = app.coming.plan(x, sum)
        assertEquals(512_40L, app.coming.payments.next.single().planned.body.amount)
        assertEquals("next month, not again now", DAY.minusDays(1).plusMonths(1), app.coming.payments.next.single().date)
        undo()
        assertEquals(450_00L, app.coming.payments.next.single().planned.body.amount)
    }

    @Test
    fun `reminds some days before, and later means tomorrow`() {
        app.record(rent(DAY.plusDays(3), Every.MONTH))
        assertTrue(app.coming.reminders.isEmpty())
        app.coming.remind(desk.books.planned.single(), 3)
        val x = app.coming.reminders.single()
        assertTrue("it is not due yet", app.coming.due.isEmpty())
        app.coming.later(x)
        assertTrue(app.coming.reminders.isEmpty())
        desk.prefs["reminders_later"] = "${x.operation}:$DAY"
        assertEquals("the day has come", listOf(x), app.coming.reminders)
        app.coming.replan(x.planned, app.coming.payments.template(x.planned).copy(amount = "500"))
        assertEquals("a change keeps it", 3, desk.books.planned.single().body.remind)
        assertFalse(app.coming.sumInReminder)
        app.coming.sumInReminder = true
        assertTrue(app.coming.sumInReminder)
    }

    @Test
    fun `finds what was recorded already, even for another sum`() {
        val x = due()
        assertTrue(app.coming.recorded(x).isEmpty())
        desk.buy("700", Whose.MINE, "groceries")
        desk.buy("470", Whose.MINE, "home", from = Source.From("my-cash"))
        assertTrue("another sum, another account", app.coming.recorded(x).isEmpty())
        val it = desk.buy("498,70", Whose.MINE, "home")
        assertEquals(listOf(it), app.coming.recorded(x).map { r -> r.id })
        app.coming.skip(x)
        assertTrue(app.coming.due.isEmpty())
        assertEquals("not a second time", 3, Operations.rows(desk.books).size)
    }

    @Test
    fun `the 31st in a short month is its last day`() {
        app.record(rent(LocalDate.of(2027, 1, 31), Every.MONTH))
        assertEquals(listOf("2027-01-31", "2027-02-28", "2027-03-31", "2027-04-30"), days.take(4).map { it.toString() })
    }
}
