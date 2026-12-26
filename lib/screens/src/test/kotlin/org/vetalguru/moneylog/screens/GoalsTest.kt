package org.vetalguru.moneylog.screens

import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.client.Goal
import org.vetalguru.moneylog.client.GoalBody
import org.vetalguru.moneylog.core.Currency

/** Today is 15 January 2027. */
class GoalsTest {
    private val desk = Desk("phone")
    private val app get() = desk.app
    private val mine get() = Goals(desk.books, shared = false, DAY)
    private fun one() = mine.open.single()

    private fun want(price: Long = 12_000_00, currency: Currency = Currency.BASE, by: String? = null, monthly: Long? = null, id: String = "bike") = Goal(id, desk.books.mine!!, GoalBody("Bike", price, currency, by, monthly)).also(desk.store::save)

    private fun put(sum: Long, day: LocalDate = DAY) = Goals.put(desk.store, one().goal, sum, day)

    @Test
    fun `how much is there and when it will be enough`() {
        want()
        assertNull("nothing goes to it yet", one().ready)
        put(1000_00, DAY.minusMonths(2))
        put(1000_00, DAY.minusMonths(1))
        put(1000_00)
        val v = one()
        assertEquals(3000_00L to 9000_00L, v.saved to v.left)
        assertEquals(0.25f, v.part)
        assertEquals("as it has gone lately", 1000_00L, v.pace)
        assertEquals(DAY.plusMonths(9), v.ready)
        assertNull(v.needed)
        assertFalse(v.late)
    }

    @Test
    fun `by a day it takes so much a month`() {
        want(by = "2027-07-15", monthly = 1500_00)
        val v = one()
        assertEquals(2000_00L, v.needed)
        assertEquals(DAY.plusMonths(8), v.ready)
        assertTrue(v.late)
        put(12_000_00)
        assertTrue(one().enough)
        assertFalse(one().late)
        assertEquals(DAY, one().ready)
        desk.store.save(v.goal.copy(body = v.goal.body.copy(by = "2027-01-01")))
        assertEquals("the day is over", 0L, one().needed)
    }

    @Test
    fun `money put aside does not leave the account and can be taken back`() {
        desk.earn("10000")
        want()
        val before = desk.balance("my-card")
        val undo = put(2000_00)!!
        assertEquals(before, desk.balance("my-card"))
        assertEquals(2000_00L, mine.reserved)
        assertNull("more than there is", put(-2500_00))
        assertNotNull(put(-500_00))
        assertEquals(1500_00L, one().saved)
        undo()
        assertEquals("a goal never holds less than nothing", 0L to 0L, one().saved to mine.reserved)
        assertEquals("no operation", 1, Operations.rows(desk.books).size)
    }

    @Test
    fun `two devices put aside with no network, and nothing is lost`() {
        want()
        val computer = Desk("computer", start = false)
        computer.store.load(desk.store.backup())
        put(1000_00)
        Goals.put(computer.store, Goals(computer.books, false, DAY).open.single().goal, 700_00, DAY)
        computer.store.load(desk.store.backup())
        assertEquals(1700_00L, Goals(computer.books, false, DAY).open.single().saved)
    }

    @Test
    fun `bought is an ordinary purchase, and the savings are free`() {
        desk.earn("30000")
        want()
        put(5000_00)
        val e = Goals.entry(desk.books, one().goal, app.newEntry())
        assertEquals("12000" to "Bike", e.amount to e.party)
        assertEquals(Whose.MINE, e.whose)
        val id = desk.put(desk.type("11500", e).copy(category = "hobby"))
        Goals.buy(desk.store, one().goal, id)
        assertTrue(mine.open.isEmpty())
        assertEquals(0L, mine.reserved)
        assertEquals("Bike", mine.bought.single().body.name)
        assertEquals(11_500_00L, Operations.spent(desk.books, Scope.MINE, "2027-01"))
    }

    @Test
    fun `in dollars it is worth what a dollar is`() {
        want(500_00, Currency.USD, monthly = 100_00)
        put(50_00)
        assertEquals("no rate is known", 0L, mine.reserved)
        Rates.set(desk.store, Currency.USD, RateOn(BigDecimal("40"), DAY.toString()))
        assertEquals(2000_00L, mine.reserved)
        assertEquals(4000_00L, mine.perMonth)
        assertEquals(DAY.plusMonths(5), one().ready)
        val e = Goals.entry(desk.books, one().goal, app.newEntry())
        assertEquals("no dollars of my own, and the family's envelope does not pay", Source.From("my-card"), e.source)
        assertEquals("20000", e.amount)
        desk.dollars()
        val own = Goals.entry(desk.books, one().goal, app.newEntry())
        assertEquals(listOf(Source.From("my-usd"), "500", "40"), listOf(own.source, own.amount, own.rate))
    }

    @Test
    fun `the year ahead has the purchase in it`() {
        for (m in listOf("2026-10", "2026-11", "2026-12")) app.record(desk.type("5000", app.newEntry().inMode(Mode.INCOME)).copy(category = "salary", source = Source.From("my-card"), date = "$m-02"))
        val plain = app.coming.outlook(shared = false)
        want(monthly = 3000_00)
        val with = app.coming.outlook(shared = false)
        assertEquals(listOf(4), with.purchases.map { it.first })
        assertEquals("not before it is bought", plain.after(3).sum, with.after(3).sum)
        assertEquals(12_000_00L, plain.after(4).sum - with.after(4).sum)
        assertEquals(12_000_00L, plain.after(12).sum - with.after(12).sum)
    }

    @Test
    fun `a picture goes with the copy`() {
        val g = want()
        val jpeg = byteArrayOf(-1, -40, -1, 1, 2, 3)
        desk.store.setPicture(g.book, g.id, jpeg)
        val other = Desk("new", start = false)
        other.app.loadCopy(desk.app.copyText())
        assertArrayEquals(jpeg, java.util.Base64.getDecoder().decode(other.books.picture("bike")!!.body.jpeg))
        assertThrows(IllegalArgumentException::class.java) { desk.store.setPicture(g.book, g.id, ByteArray(200_000)) }
        desk.store.setPicture(g.book, g.id, null)
        assertNull(desk.books.picture("bike"))
        put(100_00)
        desk.store.setPicture(g.book, g.id, jpeg)
        desk.store.delete(g)
        assertTrue(desk.books.goals.isEmpty() && desk.books.savings.isEmpty() && desk.books.picture("bike") == null)
    }
}
