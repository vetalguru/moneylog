package org.vetalguru.moneylog.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.TxCheck
import org.vetalguru.moneylog.core.TxType

/** Money that passes between a person and the family, in any order. */
class BetweenTest {
    private val d = Desk().also { it.store.save(Account("common-cash", it.books.family!!, "Envelope", AccountType.CASH, order = 9)) }
    private val books get() = d.books
    private fun claim(k: Claim) = books.claim(k, books.me)
    private fun move(sum: String, from: String, to: String) = Entry(DAY.toString(), Mode.TRANSFER, sum, source = Source.From(from), target = to)
    private fun balances() = books.accounts.associate { it.id to books.balance(it) }

    @Test
    fun `more than the family owes stays its money until it is returned`() {
        d.buy("200")
        val e = move("1000", "common-card", "my-card")
        assertEquals(Effect.HandedOver(200_00, 800_00), d.effect(e))
        d.put(e)
        assertEquals(0L to 800_00L, claim(Claim.BACK) to claim(Claim.BORROW))
        // On to the envelope of the family: no gift, it was never mine.
        val on = move("800", "my-card", "common-cash")
        assertEquals(Effect.Returned(800_00, 0), d.effect(on))
        d.put(on)
        assertEquals(0L, claim(Claim.BORROW))
        assertEquals(listOf(0L, 0L), FamilyView(books).given.map { it.second }.ifEmpty { listOf(0L, 0L) })
        assertEquals(-200_00L, d.balance("common-card") + d.balance("common-cash"))
        for (t in books.operations) assertNull(TxCheck.problem(t))
    }

    @Test
    fun `what the family gave before the purchases is set off when I ask`() {
        d.put(move("1000", "common-card", "my-card"))
        assertEquals(TxType.TRANSFER, books.operations.first().type)
        d.buy("300")
        assertEquals(300_00L to 1000_00L, claim(Claim.BACK) to claim(Claim.BORROW))
        val before = balances()
        val undo = d.app.setOff()!!
        assertEquals(0L to 700_00L, claim(Claim.BACK) to claim(Claim.BORROW))
        assertEquals("no account moves", before, balances())
        assertNull(d.app.setOff())
        assertEquals(300_00L, Operations.rows(books).first { it.type == TxType.GIVE_BACK }.amount)
        undo()
        assertEquals(300_00L to 1000_00L, claim(Claim.BACK) to claim(Claim.BORROW))
    }

    @Test
    fun `a changed transfer forgets what it was before`() {
        d.buy("200")
        d.put(move("1000", "common-card", "my-card"))
        assertNull("one that paid a debt is deleted, not changed", Entry.of(books.operation(books.operations.first { it.type == TxType.COMPENSATION }.id), books))
        val id = d.put(move("500", "common-card", "my-card"))
        val e = Entry.of(books.operation(id), books)!!
        d.app.record(e.copy(amount = "400"))
        assertEquals(1200_00L, claim(Claim.BORROW))
        assertEquals(-1400_00L, d.balance("common-card"))
    }

    @Test
    fun `a share and money to return at once, the person tells which goes first`() {
        d.put(move("1000", "common-card", "my-card"))
        d.earn("5000")
        val e = move("1500", "my-card", "common-card")
        assertTrue(e.mayReturn(books))
        assertEquals(Effect.Settles(Claim.PLEDGE, 1500_00), d.effect(e))
        assertEquals(Effect.Returned(1000_00, 500_00), d.effect(e.copy(returns = true)))
        // Just as much as I hold: that is what it is.
        assertEquals(Effect.Returned(1000_00, 0), d.effect(e.copy(amount = "1000")))
        // 2000 were promised and 1000 are held: only the rest is a gift.
        d.put(e.copy(amount = "3500"))
        assertEquals(0L to 0L, claim(Claim.PLEDGE) to claim(Claim.BORROW))
        assertEquals(500_00L, books.operations(books.mine!!).single { it.type == TxType.GIFT }.lines.single { it.acc.isAccount }.amount.unaryMinus())
    }

    @Test
    fun `a transfer recorded before its income becomes the share`() {
        val gift = d.put(move("2500", "my-card", "common-card"))
        assertTrue(FamilyView(books).earlyGifts.isEmpty())
        d.earn("5000")
        val t = FamilyView(books).earlyGifts.single()
        assertEquals(gift, t.id)
        val before = balances()
        val undo = d.app.asShare(t)
        assertEquals(0L, claim(Claim.PLEDGE))
        assertEquals(TxType.PLEDGE, books.operation(gift).first().type)
        assertEquals("the rest is a gift", 500_00L, FamilyView(books).given.single().second - 2000_00)
        assertEquals(before, balances())
        assertTrue(FamilyView(books).earlyGifts.isEmpty())
        undo()
        assertEquals(2000_00L, claim(Claim.PLEDGE))
        assertEquals(gift, FamilyView(books).earlyGifts.single().id)
        assertEquals(before, balances())
    }
}
