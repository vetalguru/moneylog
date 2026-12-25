package org.vetalguru.moneylog.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * The twenty worked examples of how the personal and the family book work
 * together (docs/accounting.md). [Family.add] checks after every step that
 * each operation adds up and that both books agree.
 */
class FamilyCasesTest {
    private val f = Family()

    /** Compares in whole hryvnias. */
    private fun expect(vararg want: Pair<String, Long>) {
        val got = mapOf(
            "family spent" to f.spent(Family.FAMILY),
            "I spent" to f.spent(Family.MINE),
            "common money" to f.balance(f.pot),
            "my card" to f.balance(f.card),
            "owed to me" to f.claim(Claim.BACK),
            "owed to partner" to f.claim(Claim.BACK, Family.PARTNER),
            "I promised" to f.claim(Claim.PLEDGE),
            "partner promised" to f.claim(Claim.PLEDGE, Family.PARTNER),
            "I borrowed" to f.claim(Claim.BORROW),
        )
        assertEquals(want.toMap(), want.associate { (k, _) -> k to got.getValue(k) / 100 })
    }

    @Test
    fun `01 bought for the family, got all of it back`() {
        f.give(5000)
        f.buy(1000)
        f.compensate(1000)
        expect("owed to me" to 0, "family spent" to 1000, "I spent" to 0, "common money" to 4000, "my card" to -5000)
    }

    @Test
    fun `02 a receipt of 1500, 1100 for the family and 400 mine`() {
        f.buy(1100, own = 400)
        expect("owed to me" to 1100, "family spent" to 1100, "I spent" to 400, "my card" to -1500)
    }

    @Test
    fun `03 one compensation for three purchases`() {
        listOf(300L, 450L, 250L).forEach { f.buy(it) }
        f.compensate(1000)
        expect("owed to me" to 0, "family spent" to 1000)
    }

    @Test
    fun `04 a compensation in part`() {
        f.buy(1000)
        f.compensate(700)
        expect("owed to me" to 300, "family spent" to 1000)
    }

    @Test
    fun `05 returned goods before the compensation`() {
        f.buy(1000)
        f.refund(200)
        expect("owed to me" to 800, "I borrowed" to 0, "family spent" to 800)
    }

    @Test
    fun `06 returned goods after the compensation`() {
        f.buy(1000)
        f.compensate(1000)
        f.refund(200)
        expect("owed to me" to 0, "I borrowed" to 200, "family spent" to 800)
    }

    @Test
    fun `07 the next purchase does not pay off what I owe`() {
        f.buy(1000)
        f.compensate(1000)
        f.refund(200)
        f.buy(500)
        expect("owed to me" to 500, "I borrowed" to 200, "family spent" to 1300)
    }

    @Test
    fun `08 a purchase straight from the common money`() {
        f.partnerGives(2000)
        f.commonBuys(600)
        expect("owed to me" to 0, "owed to partner" to 0, "family spent" to 600, "common money" to 1400)
    }

    @Test
    fun `09 something of mine from the common card, then returned`() {
        f.give(2000)
        f.commonBuys(0, own = 300)
        expect("I borrowed" to 300, "common money" to 1700)
        f.giveBack(300)
        expect("I borrowed" to 0, "family spent" to 0, "I spent" to 300, "common money" to 2000)
    }

    @Test
    fun `10 both paid, each is owed separately`() {
        f.buy(900)
        f.partnerBuys(400)
        f.compensatePartner(400)
        expect("owed to me" to 900, "owed to partner" to 0, "family spent" to 1300)
    }

    @Test
    fun `11 an income of 10000, 4000 waits for the family`() {
        f.earn(10000)
        expect("I promised" to 4000, "common money" to 0, "my card" to 10000)
    }

    @Test
    fun `12 the share and the compensation are separate`() {
        val income = f.earn(10000)
        f.buy(2000)
        f.passOn(4000, income)
        f.compensate(2000)
        expect("I promised" to 0, "owed to me" to 0, "common money" to 2000, "my card" to 6000, "family spent" to 2000)
        assertEquals(4, f.txs.count { it.book == Family.FAMILY })
    }

    @Test
    fun `13 passed on only a part of the share`() {
        val income = f.earn(10000)
        f.passOn(3000, income)
        expect("I promised" to 1000, "common money" to 3000)
        assertEquals(1000_00L, f.left(income))
    }

    @Test
    fun `14 two incomes, each share waits on its own`() {
        val first = f.earn(10000)
        val second = f.earn(3000)
        f.passOn(4000, first)
        expect("I promised" to 1200, "common money" to 4000)
        assertEquals(0L, f.left(first))
        assertEquals(1200_00L, f.left(second))
    }

    @Test
    fun `15 the partner keeps no book, a purchase and a compensation`() {
        f.partnerGives(4000)
        f.partnerBuys(630)
        f.compensatePartner(630)
        expect("owed to partner" to 0, "family spent" to 630, "common money" to 3370)
        assertEquals(emptyList<Tx>(), f.txs.filter { it.book != Family.FAMILY })
    }

    @Test
    fun `16 the partner keeps no book, her share`() {
        val income = f.partnerEarns(8000)
        expect("partner promised" to 3200)
        f.partnerPassesOn(3200, income)
        expect("partner promised" to 0, "common money" to 3200)
    }

    @Test
    fun `17 from one envelope to another is not spending`() {
        f.give(3000)
        f.add(f.rules.transfer(f.facts(), f.pot, f.envelope, 1000_00, 1000_00))
        expect("common money" to 2000, "family spent" to 0, "I spent" to 0)
        assertEquals(1000_00L, f.balance(f.envelope))
    }

    @Test
    fun `18 a whole month`() {
        val income = f.earn(48000)
        f.passOn(19200, income)
        f.partnerGives(15000)
        f.buy(1100, own = 400)
        f.partnerBuys(700)
        f.commonBuys(500)
        f.compensate(1100)
        expect(
            "family spent" to 2300,
            "I spent" to 400,
            "owed to me" to 0,
            "owed to partner" to 700,
            "I promised" to 0,
            "common money" to 32600,
            "my card" to 28400,
        )
    }

    @Test
    fun `19 no more can be given back than is owed`() {
        f.buy(600)
        val e = assertThrows(RefusedException::class.java) { f.compensate(1000) }
        assertEquals(Refusal.MORE_THAN_OWED, e.refusal)
        expect("owed to me" to 600)
    }

    @Test
    fun `20 a purchase in euros, the debt is in hryvnias`() {
        val rate = Rate(Currency.EUR, 51.toBigDecimal())
        f.add(f.rules.expense(f.facts(), Payer.Me(f.euroCard), listOf(Part(Family.FOOD, 50_00, true)), rate))
        expect("owed to me" to 2550, "family spent" to 2550)
        assertEquals(-50_00L, f.balance(f.euroCard))
        f.compensate(2550)
        expect("owed to me" to 0, "my card" to 2550)
    }
}
