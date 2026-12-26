package org.vetalguru.moneylog.screens

import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.client.BankLine
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Facts
import org.vetalguru.moneylog.core.Rate
import org.vetalguru.moneylog.core.TxType

/** What the person said is on an account stays true, whatever is recorded later of the time before. */
class SaidTest {
    private val d = Desk().also { it.clock = at("2027-01-15", 12) }
    private val card get() = d.books.account("my-card")!!

    private fun at(day: String, hour: Int) = LocalDate.parse(day).atTime(hour, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun say(sum: Long, day: String = "2027-01-15") = Accounts.count(d.store, card, sum, Rate.BASE, day)
    private fun line(id: String, day: String, hour: Int, sum: Long) = BankLine(id, d.books.mine!!, "my-card", at(day, hour), sum, "Shop $id", 5411)

    private fun sort() = Inbox(d.books).items().forEach { i ->
        when (val g = i.guess) {
            is Guess.New -> checkNotNull(d.app.record(g.entry.copy(category = g.entry.category ?: "other")))
            is Guess.Recorded -> d.app.join(i.line, g.operation.id)
            else -> error("$g")
        }
    }

    private fun of(t: TxType) = d.books.operations.filter { it.type == t }
    private fun spent() = Operations.spent(d.books, Scope.ALL, "2027-01")

    @Test
    fun `purchases of the days before are in it already`() {
        say(12_000_00)
        // Bought in the morning, the balance typed at noon, the purchase after it.
        d.buy("2400", category = "children")
        assertEquals("nobody knows yet when it was", 9_600_00L, d.balance("my-card"))
        d.store.addBank(listOf(line("a", "2027-01-03", 9, -1000_00), line("b", "2027-01-09", 9, -700_00), line("c", "2027-01-15", 9, -2400_00)))
        sort()
        assertEquals(12_000_00L, d.balance("my-card"))
        assertEquals(4100_00L, spent())
        val opening = of(TxType.OPENING).single()
        assertEquals("2027-01-03" to 16_100_00L, opening.date to opening.lines.first().amount)
        // What was bought after it lowers it.
        d.store.addBank(listOf(line("d", "2027-01-15", 15, -50_00)))
        sort()
        assertEquals(11_950_00L, d.balance("my-card"))
        assertEquals(0, of(TxType.ADJUSTMENT).size)
    }

    @Test
    fun `what is found later explains a correction`() {
        say(1000_00, "2027-01-02")
        d.clock = at("2027-01-10", 12)
        say(700_00, "2027-01-10")
        assertEquals(300_00L, spent())
        fun buy(sum: String, day: String) = d.put(d.type(sum).copy(category = "cafe", whose = Whose.MINE, date = day))
        val a = buy("200", "2027-01-05")
        assertEquals(-100_00L, of(TxType.ADJUSTMENT).single().lines.first().amount)
        val b = buy("100", "2027-01-06")
        assertEquals("nothing is left of it", 0, of(TxType.ADJUSTMENT).size)
        assertEquals(700_00L to 300_00L, d.balance("my-card") to spent())
        d.store.delete(b)
        assertEquals(700_00L to -100_00L, d.balance("my-card") to of(TxType.ADJUSTMENT).single().lines.first().amount)
        buy("40", "2027-01-01")
        assertEquals("before the start", 1040_00L, of(TxType.OPENING).single().lines.first().amount)
        buy("60", "2027-01-12")
        assertEquals(640_00L, d.balance("my-card"))
        assertFalse(Accounts.canStartOver(d.books, "my-card"))
        d.store.delete(a)
        assertEquals(640_00L, d.balance("my-card"))
    }

    @Test
    fun `a correction or an opening that is deleted stays so, and comes back`() {
        say(1000_00)
        val id = of(TxType.OPENING).single().id
        d.store.delete(id)
        d.buy("10")
        assertEquals(-10_00L, d.balance("my-card"))
        assertFalse(Accounts.isOpened(d.books, "my-card"))
        d.store.restore(id)
        assertEquals(990_00L, d.balance("my-card"))
    }

    @Test
    fun `an opening of an older version is started over`() {
        // 0.5 kept no more than the sum.
        d.store.save(d.store.rules().opening(Facts("start", "2027-01-15"), card.ref, 12_000_00))
        d.store.addBank(listOf(line("a", "2027-01-03", 9, -1000_00), line("c", "2027-01-15", 9, -2400_00)))
        sort()
        assertEquals("it is not touched by itself", 8_600_00L, d.balance("my-card"))
        assertTrue(Accounts.startsWrong(d.books, "my-card"))
        Accounts.startOver(d.store, card, 12_000_00, Rate.BASE, "2027-01-15")
        assertEquals(12_000_00L, d.balance("my-card"))
        assertEquals("start", of(TxType.OPENING).single().id)
        assertEquals(3400_00L, spent())
        d.store.addBank(listOf(line("b", "2027-01-09", 9, -700_00)))
        sort()
        assertEquals(12_000_00L, d.balance("my-card"))
        assertEquals(0, of(TxType.ADJUSTMENT).size)
    }

    @Test
    fun `an opening that turns out to be nothing is remembered`() {
        d.put(d.type("50").copy(category = "cafe", whose = Whose.MINE, date = "2027-01-03"))
        say(100_00)
        d.put(d.type("150", d.app.newEntry().inMode(Mode.INCOME)).copy(category = "other-income", date = "2027-01-02"))
        assertEquals(100_00L to 0, d.balance("my-card") to of(TxType.OPENING).size)
        assertTrue(Accounts.isOpened(d.books, "my-card"))
        d.put(d.type("30").copy(category = "cafe", whose = Whose.MINE, date = "2027-01-04"))
        assertEquals(100_00L to 1, d.balance("my-card") to of(TxType.OPENING).size)
    }

    @Test
    fun `foreign money keeps the rate that was said`() {
        val rate = Rate(Currency.USD, BigDecimal("44.05"))
        d.store.save(Account("usd", d.books.mine!!, "Dollars", AccountType.CASH, Currency.USD))
        val usd = d.books.account("usd")!!
        Accounts.count(d.store, usd, 100_00, rate, "2027-01-15")
        d.put(d.app.pickSource(d.type("20").copy(category = "travel", whose = Whose.MINE, date = "2027-01-03"), Source.From("usd")))
        assertEquals(100_00L, d.books.balance(usd))
        assertEquals(120_00L to 5286_00L, of(TxType.OPENING).single().lines.first().let { it.amount to it.value })
    }

    @Test
    fun `it comes along in a copy`() {
        say(1000_00)
        val other = Desk("copy", start = false)
        other.app.loadCopy(d.app.copyText())
        other.put(other.type("50").copy(category = "cafe", whose = Whose.MINE, date = "2027-01-03"))
        assertEquals(1000_00L, other.balance("my-card"))
    }
}
