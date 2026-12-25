package org.vetalguru.moneylog.screens

import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.client.Every

/** Today is 15 January 2027. */
class InterestTest {
    private val desk = Desk("phone")
    private val app get() = desk.app
    private val deposit = Account("deposit", desk.books.me, "Deposit", AccountType.DEPOSIT, order = 9)

    private fun put(sum: String) {
        desk.store.save(deposit)
        val e = desk.type(sum, app.newEntry().inMode(Mode.TRANSFER)).copy(target = "deposit")
        checkNotNull(app.record(e)) { "${app.plan(e)}" }
        check(desk.balance("deposit") > 0)
    }

    private fun interest(every: Every, months: Long = 12, tax: String = "23") = Interest(
        deposit,
        BigDecimal("12"),
        BigDecimal(tax),
        every,
        DAY,
        DAY.plusMonths(months),
        "my-card",
    )

    @Test
    fun `paid every month, less the tax, and the money comes back`() {
        put("100000")
        app.coming.plan(interest(Every.MONTH))
        val all = app.coming.payments.until(DAY.plusYears(3))
        assertEquals(13, all.size)
        assertEquals("1% less 23%", List(12) { 770_00L }, all.filter { it.planned.body.mode == "income" }.map { it.planned.body.amount })
        assertEquals(DAY.plusMonths(1), all.first().date)
        assertEquals(DAY.plusYears(1), all.last().date)
        all.forEach { checkNotNull(app.coming.pay(it)) }
        assertEquals(0, desk.balance("deposit"))
        assertEquals("the share of the family is still to pass on", 12 * 770_00L, desk.balance("my-card"))
    }

    @Test
    fun `all at the end, by days`() {
        put("100000")
        val i = interest(Every.ONCE, months = 3, tax = "0")
        assertEquals("90 days of 365", 2958_90L, i.payment(desk.books))
        val undo = app.coming.plan(i)
        assertEquals(List(2) { LocalDate.of(2027, 4, 15) }, app.coming.payments.next.map { it.date })
        undo()
        assertTrue(desk.books.planned.isEmpty())
    }

    @Test
    fun `opened a while ago, paid only from now on`() {
        put("100000")
        app.coming.plan(interest(Every.HALF_YEAR, tax = "0").copy(start = DAY.minusMonths(8), end = DAY.plusMonths(16), giveBack = false))
        val days = app.coming.payments.until(DAY.plusYears(5)).map { it.date }
        assertEquals(listOf(DAY.plusMonths(4), DAY.plusMonths(10), DAY.plusMonths(16)), days)
        assertEquals(6000_00L, desk.books.planned.single().body.amount)
    }

    @Test
    fun `what does not make sense is not ready`() {
        assertTrue(interest(Every.MONTH).isReady)
        assertFalse(interest(Every.MONTH).copy(percent = BigDecimal.ZERO).isReady)
        assertFalse(interest(Every.MONTH).copy(tax = BigDecimal(100)).isReady)
        assertFalse(interest(Every.MONTH).copy(end = DAY).isReady)
        assertFalse("shorter than one payment", interest(Every.YEAR, months = 6).isReady)
    }

    @Test
    fun `where it can go`() {
        put("1")
        assertEquals(listOf("my-card", "my-cash", "deposit"), Interest.targets(desk.books, deposit).map { it.id })
        assertEquals("23", Interest.usualTax(deposit))
        assertEquals("0", Interest.usualTax(deposit.copy(type = AccountType.BOND)))
    }

    @Test
    fun `an end for any payment`() {
        app.record(desk.type("100").copy(category = "home", whose = Whose.MINE, date = DAY.plusDays(1).toString(), every = Every.MONTH))
        val p = desk.books.planned.single()
        app.coming.until(p, DAY.plusMonths(2).toString())
        assertEquals(2, app.coming.payments.until(DAY.plusYears(1)).size)
        val changed = desk.books.planned.single()
        app.coming.replan(changed, app.coming.payments.template(changed).copy(amount = "200"))
        assertEquals("a change keeps the end", 2, app.coming.payments.until(DAY.plusYears(1)).size)
    }
}
