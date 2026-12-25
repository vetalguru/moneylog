package org.vetalguru.moneylog.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class TxCheckTest {
    private val ok = Tx("t1", "b1", TxType.EXPENSE, "2026-12-25", listOf(Line(Acc.account("card"), -100), Line(Acc.category("food"), 100)))
    private fun with(vararg l: Line) = ok.copy(lines = l.toList())

    @Test
    fun `passes a plain purchase`() = assertEquals(null, TxCheck.problem(ok))

    @Test
    fun `names what is wrong`() {
        val card = Acc.account("card")
        val food = Acc.category("food")
        val cases = listOf(
            ok.copy(id = "") to "id: is not an id",
            ok.copy(book = "a b") to "book: is not an id",
            ok.copy(date = "2026-02-30") to "date: is not a date",
            ok.copy(date = "25.12.2026") to "date: is not a date",
            ok.copy(party = "я".repeat(201)) to "party: is too long",
            ok.copy(note = "я".repeat(2001)) to "note: is too long",
            ok.copy(payer = "?") to "payer: is not an id",
            ok.copy(pair = "b1") to "pair: is not another book",
            ok.copy(settles = "") to "settles: is not an id",
            with(Line(card, 1)) to "lines: must have 2 to 200 items",
            with(Line(card, -100), Line(food, 99)) to "lines: do not add up to zero",
            with(Line(card, 0), Line(food, 0)) to "lines[0].amount: is out of range",
            with(Line(card, -100), Line(food, Amounts.MAX + 1)) to "lines[1].amount: is out of range",
            with(Line(card, -100, Currency.USD, 4400), Line(food, 4400)) to "lines[0].value: is out of range",
            with(Line(card, -100, Currency.UAH, -99), Line(food, 99)) to "lines[0].value: differs from the amount",
            with(Line(card, -4400), Line(food, 100, Currency.USD, 4400)) to
                "lines[1].currency: only an account holds a foreign currency",
        )
        assertEquals(cases.map { it.second }, cases.map { TxCheck.problem(it.first) })
    }

    @Test
    fun `an account name has a known form`() {
        listOf("a:card", "c:food-1", "s:back:maria", "s:opening").forEach { Acc(it) }
        listOf("", "card", "a:", "x:1", "s:back", "s:other:me", "a:a b").forEach { bad ->
            assertThrows(IllegalArgumentException::class.java) { Acc(bad) }
        }
    }
}
