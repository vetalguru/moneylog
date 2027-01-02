package org.vetalguru.moneylog.screens

import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.client.BankLine

/** All that leaves nothing to ask, recorded with one button. */
class ClearTest {
    private val desk = Desk("phone").also { d ->
        d.store.save(d.books.account("my-card")!!.copy(id = "white", name = "White"))
        d.store.save(d.books.account("common-card")!!.copy(id = "common-two", name = "Second"))
    }
    private val books get() = desk.books
    private fun items() = Inbox(books, ZoneOffset.UTC).items()
    private fun clear() = desk.app.clear(items())
    private var n = 0

    private fun line(account: String, days: Long, amount: Long, words: String, mcc: Int = 5411, second: Int = 0) =
        BankLine("l${++n}", books.mine!!, account, DAY.minusDays(days).atTime(10, 0, second).toInstant(ZoneOffset.UTC).toEpochMilli(), amount, words, mcc)

    private fun bring(vararg lines: BankLine) = desk.store.addBank(lines.toList())
    private fun ids() = clear().map { it.item.line.id }.toSet()

    @Test
    fun `what was always the same is clear, the rest is asked about`() {
        repeat(3) { desk.buy("90", party = "Shop A", whose = Whose.SHARED) }
        desk.buy("90", party = "Shop B", category = "home")
        desk.buy("90", party = "Shop B", category = "cafe")
        desk.buy("90", party = "Shop C", whose = Whose.MINE)
        desk.buy("90", party = "Shop C", whose = Whose.SHARED)
        desk.earn("1000")
        val always = line("my-card", 20, -500_00, "Shop A 17")
        bring(
            always,
            line("my-card", 20, -501_00, "Shop B"),
            line("my-card", 20, -502_00, "Shop C"),
            line("my-card", 20, -503_00, "New shop"),
            line("my-card", 20, 5000_00, "Pay", 4829),
        )
        assertEquals(setOf(always.id), ids())
        val e = clear().single().entry!!
        assertEquals("groceries" to Whose.SHARED, e.category to e.whose)
        assertEquals(DAY.minusDays(20).toString(), e.date)
    }

    @Test
    fun `transfers inside one book are clear, those between the person and the family are not`() {
        val out = line("my-card", 9, -700_00, "To a card", 4829)
        val two = line("common-card", 8, -300_00, "To a card", 4829)
        bring(out, line("white", 9, 700_00, "From a card", 4829, second = 50), two, line("common-two", 8, 300_00, "From a card", 4829, second = 50))
        bring(line("my-card", 7, -200_00, "To the family", 4829), line("common-card", 7, 200_00, "From a card", 4829, second = 50))
        // One purse of my own, so the cash went there.
        val cash = line("my-card", 6, -1000_00, "Cash machine", 6011)
        bring(cash)
        assertEquals(4, items().size)
        assertEquals(3, clear().size)
        assertEquals(setOf("white", "common-two", "my-cash"), clear().map { it.entry!!.target }.toSet())
    }

    @Test
    fun `all at once, and all of it back`() {
        desk.buy("90", party = "Shop A")
        val joined = desk.buy("77", party = "Tea", category = "cafe")
        bring(line("my-card", 0, -77_00, "Tea", 5814))
        for (d in 5L..20L) bring(line("my-card", d, -d * 100, "Shop A"))
        bring(line("my-card", 3, -700_00, "To a card", 4829), line("white", 3, 700_00, "From a card", 4829, second = 50))
        val before = items().map { it.line }
        val balances = books.accounts.associate { it.id to books.balance(it) }
        val all = clear()
        assertEquals(18, all.size)
        assertEquals(joined, all.single { it.recorded != null }.recorded!!.operation.id)
        // One of them was left out.
        val out = all.first { it.entry?.mode == Mode.EXPENSE }
        val undo = desk.app.recordAll(all - out)
        assertEquals(listOf(out.item.line), items().map { it.line })
        assertEquals(700_00L, desk.balance("white"))
        assertTrue(books.bank.filter { it.id != out.item.line.id }.all { books.operation(it.tx!!).isNotEmpty() })
        undo()
        assertEquals(before.toSet(), items().map { it.line }.toSet())
        assertEquals(balances, books.accounts.associate { it.id to books.balance(it) })
        assertEquals(18, clear().size)
    }

    @Test
    fun `a year of them takes no minute`() {
        desk.buy("90", party = "Shop A")
        bring(*(1L..365L).flatMap { d -> (1..3).map { line("my-card", d, -d * 100 - it, "Shop A", second = it) } }.toTypedArray())
        val start = System.nanoTime()
        desk.app.recordAll(clear())
        val seconds = (System.nanoTime() - start) / 1e9
        assertTrue("$seconds s", seconds < 20)
        assertTrue(items().isEmpty())
    }
}
