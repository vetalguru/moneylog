package org.vetalguru.moneylog.screens

import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.client.BankLine
import org.vetalguru.moneylog.core.TxType

/** Transfers between two cards of one's own, each with a statement of its bank. */
class TransfersTest {
    private val desk = Desk("phone").also { d -> d.store.save(d.books.account("my-card")!!.copy(id = "white", name = "White")) }
    private val books get() = desk.books

    private fun items() = Inbox(books, ZoneOffset.UTC).items()
    private fun at(day: Long, hour: Int, second: Int = 0) =
        DAY.minusDays(day).atTime(hour, 0, second).toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun line(id: String, account: String, at: Long, amount: Long, words: String = "Transfer") =
        BankLine(id, books.mine!!, account, at, amount, words, 4829)

    private fun bring(vararg lines: BankLine) = desk.store.addBank(lines.toList())

    /** As he would: the money that came is said to be a transfer from the white card. */
    private fun record(line: BankLine) {
        val e = Entry(Inbox(books, ZoneOffset.UTC).day(line), Mode.TRANSFER, "700", source = Source.From("white"), target = "my-card")
        assertNotNull(desk.app.record(e.copy(lines = listOf(line.id), party = "From the white card")))
    }

    private fun InboxItem.operation() = (guess as Guess.Recorded).operation.id
    private fun of(line: String) = books.bank.single { it.id == line }.tx

    @Test
    fun `three equal transfers on near days, one side of each came later`() {
        val days = listOf(3L, 2L, 0L)
        val came = days.map { line("in$it", "my-card", at(it, 10, 5), 700_00) }
        bring(*came.toTypedArray())
        came.forEach(::record)
        assertTrue(items().isEmpty())
        bring(*days.map { line("out$it", "white", at(it, 10), -700_00) }.toTypedArray())

        // One question each, and the right one.
        val left = items()
        assertEquals(3, left.size)
        for (i in left) assertEquals(of(i.line.id.replace("out", "in")), i.operation())
        assertEquals(3, desk.app.clear(left).size)

        val undo = desk.app.recordAll(desk.app.clear(left))
        assertTrue(items().isEmpty())
        assertEquals(3, books.operations.count { it.type == TxType.TRANSFER })
        assertEquals(-2100_00L to 2100_00L, desk.balance("white") to desk.balance("my-card"))
        undo()
        assertEquals(left.map { it.line to it.operation() }, items().map { it.line to it.operation() })
    }

    @Test
    fun `two on one day are told apart by their time`() {
        val came = listOf(line("in1", "my-card", at(0, 9, 3), 700_00), line("in2", "my-card", at(0, 18, 3), 700_00))
        bring(*came.toTypedArray())
        came.forEach(::record)
        bring(line("out2", "white", at(0, 18), -700_00))
        assertEquals(of("in2"), items().single().operation())
        bring(line("out1", "white", at(0, 9), -700_00))
        assertEquals(mapOf("out1" to of("in1"), "out2" to of("in2")), items().associate { it.line.id to it.operation() })
    }

    @Test
    fun `both sides at once are one item, each with its own`() {
        bring(
            line("in1", "my-card", at(0, 9, 3), 700_00),
            line("out1", "white", at(0, 9), -700_00),
            line("in2", "my-card", at(0, 9, 50), 700_00),
            line("out2", "white", at(0, 9, 45), -700_00),
        )
        val pairs = items().map { i -> (i.guess as Guess.Transfer).entry.lines.toSet() }
        assertEquals(setOf(setOf("in1", "out1"), setOf("in2", "out2")), pairs.toSet())
        for (i in items()) desk.app.record((i.guess as Guess.Transfer).entry)
        assertTrue(items().isEmpty())
        assertEquals(1400_00L, desk.balance("my-card"))
    }

    @Test
    fun `typed by hand first, both statements are joined with one tap`() {
        desk.app.record(Entry(DAY.toString(), Mode.TRANSFER, "700", source = Source.From("white"), target = "my-card"))
        bring(line("in", "my-card", at(0, 9, 3), 700_00), line("out", "white", at(0, 9), -700_00))
        val i = items().single()
        val g = i.guess as Guess.Recorded
        assertTrue(g.sure)
        val undo = desk.app.join(i.line, g.operation.id, g.other)
        assertTrue(items().isEmpty())
        undo()
        assertEquals(1, items().size)
    }

    @Test
    fun `another day alone is asked about, not joined with the rest`() {
        desk.app.record(Entry(DAY.minusDays(1).toString(), Mode.TRANSFER, "700", source = Source.From("white"), target = "my-card"))
        bring(line("out", "white", at(0, 9), -700_00))
        val g = items().single().guess as Guess.Recorded
        assertFalse(g.sure)
        desk.app.recordAll(desk.app.clear(items()))
        assertEquals(1, items().size)
    }
}
