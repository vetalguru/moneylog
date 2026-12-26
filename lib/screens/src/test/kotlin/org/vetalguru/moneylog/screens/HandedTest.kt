package org.vetalguru.moneylog.screens

import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.client.BankLine
import org.vetalguru.moneylog.client.Every
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.TxType

/** Money that someone hands over: there is more on the account, and nobody earned it. */
class HandedTest {
    private val desk = Desk()
    private val books get() = desk.books
    private fun claims() = Claim.entries.flatMap { k -> books.people.map { books.claim(k, it.id) } }
    private fun handed(sum: String, by: String? = desk.maria.id) = desk.type(sum, desk.app.newEntry().inMode(Mode.INCOME).asCame(Came.HANDED)).copy(target = by)
    private fun open(id: String) = Entry.of(books.operation(id), books)!!
    private fun income(shared: Boolean = false) = Budget(books, shared, "2027-01", DAY).income("2027-01")

    private var n = 0
    private fun line(sum: Long, text: String) {
        val at = DAY.atTime(12, n++).toInstant(ZoneOffset.UTC).toEpochMilli()
        desk.store.addBank(listOf(BankLine("line-$n", books.mine!!, "my-card", at, sum, text, mcc = 4829)))
    }
    private fun guess() = (Inbox(books, ZoneOffset.UTC).items().first().guess as Guess.New).entry

    @Test
    fun `the balance grows and nothing else changes`() {
        desk.buy("300")
        val before = claims()
        val id = desk.put(handed("5000"))
        assertEquals(4_700_00L, desk.balance("my-card"))
        assertEquals("debts stay as they were", before, claims())
        assertEquals(0L, income())
        assertEquals(0L, income(shared = true))
        assertEquals(0L, Operations.spent(books, Scope.MINE, "2027-01"))
        assertEquals(0L, Charts(books, false, DAY).bars.sumOf { it.income })
        assertTrue(FamilyView(books).given.isEmpty())
        val row = Operations.rows(books, Scope.MINE).single { it.id == id }
        assertEquals(listOf("Maria", true, TxType.TRANSFER), listOf(row.someone, row.income, row.type))
        assertEquals(1, Operations.rows(books, query = "maria").size)
        assertTrue("От кого: Maria" in desk.app.table(Russian))
    }

    @Test
    fun `it opens as it was and can be changed`() {
        val id = desk.put(handed("5000"))
        val e = open(id)
        assertEquals(listOf(Came.HANDED, desk.maria.id, "5000"), listOf(e.came, e.target, e.amount))
        desk.app.record(e.copy(amount = "4000", target = null))
        assertEquals(4000_00L, desk.balance("my-card"))
        assertEquals(null, open(id).target)
        // An income after all.
        desk.app.record(open(id).asCame(Came.INCOME).copy(category = "salary"))
        assertEquals(1600_00L, books.claim(Claim.PLEDGE, books.me))
    }

    @Test
    fun `an income recorded before is turned into it`() {
        val id = desk.earn("5000")
        assertEquals(2000_00L, books.claim(Claim.PLEDGE, books.me))
        desk.app.record(open(id).asCame(Came.HANDED).copy(target = desk.maria.id))
        assertEquals(0L, books.claim(Claim.PLEDGE, books.me))
        assertEquals(0L, income())
        assertEquals(5000_00L, desk.balance("my-card"))
        assertEquals(1, books.operation(id).size)
    }

    @Test
    fun `an income whose share was passed on says so`() {
        val id = desk.earn("1000")
        desk.put(Entry(DAY.toString(), Mode.TRANSFER, "400", source = Source.From("my-card"), target = "common-card"))
        assertEquals(Missing.SHARE_PASSED, desk.missing(open(id).asCame(Came.HANDED)))
    }

    @Test
    fun `into a common account and in dollars`() {
        desk.put(desk.app.pickSource(handed("100", by = null), Source.From("common-card")))
        assertEquals(100_00L, desk.balance("common-card"))
        assertEquals(0L, income(shared = true))
        assertTrue(FamilyView(books).given.isEmpty())
        desk.put(desk.app.pickSource(handed("50"), desk.dollars()).copy(rate = "40"))
        assertEquals(50_00L, desk.balance("my-usd"))
        assertEquals(0L, income())
    }

    @Test
    fun `it comes every month and is no income then either`() {
        desk.app.record(handed("5000").copy(date = DAY.plusDays(5).toString(), every = Every.MONTH))
        val x = desk.app.coming.payments.next.single()
        val e = desk.app.coming.entry(x)
        assertEquals(Came.HANDED to desk.maria.id, e.came to e.target)
        assertEquals(5000_00L, Forecast(books, false, DAY, desk.app::plan).lines.first().change)
        assertEquals(0L, YearPlan(books, false, 2027, DAY, desk.app::plan).totals[1].income)
        desk.app.coming.pay(x, e)
        assertEquals(5000_00L, desk.balance("my-card"))
        assertEquals(0L, income())
    }

    @Test
    fun `the bank's next one from the same person needs one tap`() {
        line(5_000_00, "From: Maria")
        val first = guess()
        assertEquals(Came.INCOME, first.came)
        desk.put(first.asCame(Came.HANDED).copy(target = desk.maria.id))
        line(3_000_00, "From: Maria")
        val next = guess()
        assertEquals(Came.HANDED to desk.maria.id, next.came to next.target)
        desk.put(next)
        assertEquals(8_000_00L, desk.balance("my-card"))
        assertEquals(0L, income())
        // The last word counts.
        line(1_000_00, "From: Maria")
        desk.put(guess().asCame(Came.INCOME).copy(category = "salary"))
        line(1_000_00, "From: Maria")
        assertEquals(Came.INCOME, guess().came)
    }

    @Test
    fun `what is chosen goes away with the choice`() {
        val e = handed("10")
        assertEquals(null, e.asCame(Came.INCOME).target)
        assertEquals(null, e.inMode(Mode.TRANSFER).target)
        assertEquals(null, desk.app.record(e)!!.target)
        assertEquals(null, handed("1").copy(source = Source.Someone(desk.maria.id)).inMode(Mode.INCOME).asCame(Came.INCOME).asCame(Came.HANDED).source)
    }
}
