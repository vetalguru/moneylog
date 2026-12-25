package org.vetalguru.moneylog.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.core.Claim

class BackupTest {
    private val d = Device("phone")

    private fun Device.copy() = Backup.parse(store.backup().toJson())!!

    @Test
    fun `a new phone gets everything back from the file`() {
        val id = d.buy(shared = 860, own = 380, party = "Shop")
        val gone = d.buy(shared = 1)
        d.store.delete(gone)
        val fresh = Device("new", start = false)
        fresh.store.load(d.copy())
        assertEquals(d.books.operations, fresh.books.operations)
        assertEquals(d.books.accounts, fresh.books.accounts)
        assertEquals(d.books.me, fresh.books.me)
        // What was deleted can still be brought back.
        fresh.store.restore(gone)
        assertEquals(setOf(id, gone), fresh.books.operations.map { it.id }.toSet())
        assertEquals("all of it goes to the server", d.copy().records.size, fresh.store.pendingCount)
    }

    @Test
    fun `a copy loaded into a used device adds to it`() {
        d.buy(shared = 100)
        val other = Device("other")
        val own = other.buy(shared = 30)
        other.store.load(d.copy())
        assertEquals(130_00L, other.books.claim(Claim.BACK, other.books.me))
        assertEquals(2, other.books.operation(own).size)
        assertEquals(3, other.books.accounts.size)
        assertEquals(1, other.books.people.size)
    }

    @Test
    fun `loading an old copy does not undo later changes`() {
        val id = d.buy(shared = 100)
        val old = d.copy()
        d.buy(shared = 250, id = id)
        assertEquals(0, d.store.load(old))
        assertEquals(250_00L, d.books.claim(Claim.BACK, d.books.me))
    }

    @Test
    fun `refuses a file that is not a copy`() {
        val good = d.store.backup()
        val bad = listOf(
            "",
            "[]",
            "{}",
            good.copy(format = "other").toJson(),
            good.copy(version = 2).toJson(),
            good.copy(books = good.books.take(1)).toJson(),
            good.copy(books = good.books + good.books).toJson(),
            good.copy(records = good.records.map { it.copy(book = "x") }).toJson(),
        )
        assertEquals(bad.map { null }, bad.map { Backup.parse(it) })
        assertTrue(good.toJson().startsWith("""{"format":"moneylog-backup","version":1,"exported_at":"""))
    }
}
