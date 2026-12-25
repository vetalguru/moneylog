package org.vetalguru.moneylog.screens

import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Facts
import org.vetalguru.moneylog.core.Rate
import org.vetalguru.moneylog.core.TxType

class GuideTest {
    private val desk = Desk("phone")
    private val guide get() = desk.app.guide

    @Test
    fun `opens with the first start and goes on where it was left`() {
        assertEquals(GuideStep.ABOUT, guide.step)
        assertFalse(guide.back())
        guide.next()
        assertEquals("after a restart", GuideStep.ACCOUNTS, Desk("phone", start = false, before = desk).app.guide.step)
        assertTrue(guide.back())
        repeat(3) { guide.next() }
        assertNull("over", guide.step)
        guide.next()
        assertNull(guide.step)
        val before = desk.store.backup().records
        guide.open()
        guide.close()
        assertEquals("nothing recorded changes", before, desk.store.backup().records)
        assertNull("a phone that took a copy knows its accounts", Desk("new", start = false).app.guide.step)
    }

    @Test
    fun `ready accounts of every kind, in every language`() {
        for ((code, _) in Words.languages) {
            val all = guide.ready(Words.of(code))
            assertEquals(AccountType.entries.toSet(), all.map { it.type }.toSet())
            assertEquals("the last one is the person's own", 1, all.count { it.name.isEmpty() })
            assertEquals(all.size, all.distinctBy { it.name }.size)
        }
    }

    @Test
    fun `an account starts with money in it, and that is no income`() {
        val family = desk.books.family!!
        val jar = guide.make(guide.ready(Russian).first { it.currency == Currency.USD }, family)
        assertEquals("after the other accounts", 5, jar.order)
        desk.store.save(jar)
        val facts = Facts("open", DAY.toString())
        val rate = Rate(Currency.USD, BigDecimal("42"))
        desk.store.save(Accounts.count(desk.books, desk.store.rules(), facts, jar, 300_00, rate)!!)
        assertEquals(300_00L, desk.books.balance(desk.books.account(jar.id)!!))
        assertEquals(TxType.OPENING, desk.books.operations.single().type)
        val charts = desk.app.coming.charts(shared = true)
        assertEquals(listOf(MonthBar("2027-01", 0, 0)), charts.bars)
        assertEquals(mapOf(AccountType.CASH to 12_600_00L), charts.wealth.single().byKind)
    }
}
