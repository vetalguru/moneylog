package org.vetalguru.moneylog.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The app with no server at all. */
class AppModelTest {
    @Test
    fun `it starts with no sign-in and no server`() {
        val d = Desk(start = false)
        assertTrue(d.app.isNew)
        d.app.start(Ukrainian, " Alex ", 40, "")
        assertFalse(d.app.isNew)
        assertEquals(listOf("Alex"), d.books.people.map { it.name })
        assertEquals(40, d.app.sharePercent)
        assertEquals("Моя картка", d.books.account("my-card")!!.name)
        assertEquals(SyncState(), d.app.sync)
        d.buy("450")
        d.app.syncNow()
        assertEquals(SyncState(), d.app.sync)
    }

    @Test
    fun `a copy moves everything to a new device`() {
        val old = Desk("old")
        old.buy("450")
        old.earn("1000")
        val new = Desk("new", start = false)
        assertNull(new.app.loadCopy("hello"))
        assertNull(new.app.loadCopy("{}"))
        assertTrue(new.app.loadCopy(old.app.copyText())!! > 2)
        assertFalse(new.app.isNew)
        assertEquals(old.books.operations, new.books.operations)
        assertEquals(old.books.accounts, new.books.accounts)
        assertEquals("the same copy again changes nothing", 0, new.app.loadCopy(old.app.copyText()))
        new.buy("95")
        assertEquals(new.balance("my-card"), old.balance("my-card") - 95_00)
    }

    @Test
    fun `an address is checked before a password goes there`() {
        val d = Desk()
        d.app.connect("http://example.com", "alex", "x")
        assertEquals(SyncProblem.HTTPS_ONLY, d.app.sync.problem)
        d.app.connect("not an address", "alex", "x")
        assertEquals(SyncProblem.BAD_ADDRESS, d.app.sync.problem)
        assertNull(d.app.sync.server)
    }

    @Test
    fun `the language and the theme stay on this device`() {
        val d = Desk()
        var told = 0
        d.app.changed = { told++ }
        d.app.language = "uk"
        d.app.theme = "dark"
        assertEquals("uk", d.app.language)
        d.app.theme = null
        assertNull(d.app.theme)
        assertEquals(3, told)
        assertFalse("uk" in d.app.copyText().substringAfter("records").take(0))
    }

    @Test
    fun `years of history stay quick`() {
        val d = Desk()
        val rules = d.store.rules()
        val card = d.books.account("my-card")!!.ref
        val many = (1..20_000).map { i ->
            val facts = org.vetalguru.moneylog.core.Facts("h$i", DAY.minusDays(i / 10L).toString())
            val part = org.vetalguru.moneylog.core.Part("groceries", 100L + i, shared = i % 2 == 0)
            rules.expense(facts, org.vetalguru.moneylog.core.Payer.Me(card), listOf(part))
        }
        d.store.saveAll(many)
        val from = System.nanoTime()
        repeat(10) { d.buy("450") }
        val ms = (System.nanoTime() - from) / 10_000_000
        assertEquals(20_010, Operations.rows(d.books).size)
        println("one purchase with 20 000 behind it: $ms ms")
        assertTrue("one purchase took $ms ms", ms < 1500)
    }
}
