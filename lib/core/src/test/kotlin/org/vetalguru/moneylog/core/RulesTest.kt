package org.vetalguru.moneylog.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {
    private val f = Family()
    private val r = f.rules
    private fun facts() = f.facts()

    private fun refused(want: Refusal, op: () -> List<Tx>) = assertEquals(want, assertThrows(RefusedException::class.java) { op() }.refusal)

    @Test
    fun `my own purchase never reaches the family book`() {
        val halves = r.expense(facts(), Payer.Me(f.card), listOf(Part(Family.FUN, 95_00, false)))
        assertEquals(listOf(Family.MINE), halves.map { it.book })
        assertEquals(null, halves.single().pair)
    }

    @Test
    fun `the family half says who paid and nothing about my own part`() {
        val (own, family) = r.expense(facts(), Payer.Me(f.card), listOf(Part(Family.FOOD, 860_00, true), Part(Family.FUN, 380_00, false)))
        assertEquals(Family.ME, family.payer)
        assertEquals(Family.FAMILY to Family.MINE, own.pair to family.pair)
        assertEquals(listOf(Line(Acc.category(Family.FOOD), 860_00), Line(Acc.claim(Claim.BACK, Family.ME), -860_00)), family.lines)
    }

    @Test
    fun `one category in two parts is one line`() {
        val t = r.expense(facts(), Payer.Me(f.card), listOf(Part(Family.FOOD, 10_00, false), Part(Family.FOOD, 5_00, false))).single()
        assertEquals(listOf(Line(f.card.acc, -15_00), Line(Acc.category(Family.FOOD), 15_00)), t.lines)
    }

    @Test
    fun `foreign parts add up to the total to the kopeck`() {
        val rate = Rate(Currency.EUR, "51.337".toBigDecimal())
        val parts = List(7) { Part("c$it", 3_33L + it, it % 2 == 0) }
        f.add(r.expense(facts(), Payer.Me(f.euroCard), parts, rate))
        val total = parts.sumOf { it.amount }
        assertEquals(rate.valueOf(total), f.spent(Family.MINE) + f.spent(Family.FAMILY))
        assertEquals(-total, f.balance(f.euroCard))
    }

    @Test
    fun `the odd kopecks of an income stays with the person`() {
        f.add(r.income(facts(), f.card, Family.SALARY, 101, sharePercent = Family.SHARE))
        assertEquals(40L, f.claim(Claim.PLEDGE))
    }

    @Test
    fun `an income with no share stays in my book`() {
        val t = r.income(facts(), f.card, Family.SALARY, 100_00, sharePercent = 0)
        assertEquals(listOf(Family.MINE), t.map { it.book })
    }

    @Test
    fun `interest on a family deposit is common at once`() {
        f.add(r.commonIncome(facts(), f.pot, "interest", 300_00))
        assertEquals(300_00L, f.balance(f.pot))
        assertEquals(0L, f.claim(Claim.PLEDGE))
    }

    @Test
    fun `buying dollars keeps the value and shows the amounts`() {
        val t = f.add(r.transfer(facts(), f.pot, f.dollars, 4_410_00, 100_00)).let { id -> f.txs.single { it.id == id } }
        assertEquals(listOf(-4_410_00L to -4_410_00L, 100_00L to 4_410_00L), t.lines.map { it.amount to it.value })
    }

    @Test
    fun `dollars for euros need a value in hryvnias`() {
        val euros = AccountRef("euros", Family.FAMILY, Currency.EUR)
        refused(Refusal.RATE_NEEDED) { r.transfer(facts(), f.dollars, euros, 100_00, 86_00) }
        f.add(r.transfer(facts(), f.dollars, euros, 100_00, 86_00, value = 4_405_00))
    }

    @Test
    fun `a counted envelope is set right by one entry`() {
        f.give(1000)
        f.add(r.adjust(facts(), f.pot, recorded = 1000_00, counted = 980_00, category = "lost"))
        assertEquals(980_00L, f.balance(f.pot))
        f.add(r.adjust(facts(), f.pot, recorded = 980_00, counted = 1000_00, category = "lost"))
        assertEquals(1000_00L, f.balance(f.pot))
        assertEquals(0L, Balances.of(f.txs, Acc.category("lost")))
        refused(Refusal.NOTHING_TO_RECORD) { r.adjust(facts(), f.pot, 5, 5, "lost") }
    }

    @Test
    fun `an account may start with money or with a debt`() {
        f.add(r.opening(facts(), f.card, 18_600_00))
        f.add(r.opening(facts(), f.dollars, 300_00, Rate(Currency.USD, 44.toBigDecimal())))
        f.add(r.opening(facts(), AccountRef("credit", Family.MINE), -500_00))
        assertEquals(-13_200_00L, Balances.all(f.txs, Family.FAMILY)[Acc.OPENING])
        refused(Refusal.NOTHING_TO_RECORD) { r.opening(facts(), f.card, 0) }
    }

    @Test
    fun `a refund goes back where it was paid from`() {
        f.give(1000)
        val id = f.commonBuys(600)
        f.add(r.refund(facts(), f.pot, Family.FOOD, 100_00, purchase = id))
        assertEquals(500_00L, f.balance(f.pot))
        assertEquals(500_00L, f.spent(Family.FAMILY))
        assertEquals(id, f.txs.last().settles)
    }

    @Test
    fun `refuses what would not make sense`() {
        val food = listOf(Part(Family.FOOD, 100, true))
        refused(Refusal.NOTHING_TO_RECORD) { r.expense(facts(), Payer.Me(f.card), emptyList()) }
        refused(Refusal.AMOUNT_NOT_POSITIVE) { r.expense(facts(), Payer.Me(f.card), listOf(Part(Family.FOOD, 0, true))) }
        refused(Refusal.AMOUNT_TOO_LARGE) { r.expense(facts(), Payer.Me(f.card), listOf(Part(Family.FOOD, Amounts.MAX + 1, true))) }
        refused(Refusal.NOT_YOUR_PERSONAL_BOOK) { r.expense(facts(), Payer.Other(Family.PARTNER), listOf(Part(Family.FUN, 100, false))) }
        refused(Refusal.OTHER_BOOK) { r.expense(facts(), Payer.Me(f.pot), food) }
        refused(Refusal.OTHER_BOOK) { r.expense(facts(), Payer.Common(f.card), food) }
        refused(Refusal.RATE_NEEDED) { r.expense(facts(), Payer.Me(f.euroCard), food) }
        refused(Refusal.OTHER_BOOK) { r.transfer(facts(), f.card, f.pot, 100, 100) }
        refused(Refusal.SAME_ACCOUNT) { r.transfer(facts(), f.pot, f.pot, 100, 100) }
        refused(Refusal.RATE_NEEDED) { r.transfer(facts(), f.pot, f.envelope, 100, 90) }
        refused(Refusal.BAD_SHARE) { r.income(facts(), f.card, Family.SALARY, 100, sharePercent = 101) }
        refused(Refusal.NOTHING_TO_RECORD) { r.incomeOfOther(facts(), Family.PARTNER, 1, sharePercent = Family.SHARE) }
        refused(Refusal.RATE_NEEDED) { r.gift(facts(), f.card, f.dollars, 100) }
        refused(Refusal.MORE_THAN_OWED) { r.giveBack(facts(), f.card, f.pot, 1, owed = 0) }
        refused(Refusal.MORE_THAN_OWED) { r.passOn(facts(), f.card, f.pot, 2, "x", left = 1) }
    }

    @Test
    fun `any mix of operations keeps both books in step`() {
        // A fixed seed: the same thousand steps every time.
        val rnd = java.util.Random(2026)
        fun some(max: Long) = 1 + (rnd.nextDouble() * (max - 1)).toLong()
        repeat(1000) {
            when (rnd.nextInt(9)) {
                0 -> f.buy(some(2000), own = some(500))
                1 -> f.partnerBuys(some(900))
                2 -> f.earn(some(30000))
                3 -> Balances.openPledges(f.txs.filter { it.book == Family.FAMILY }, Family.ME).entries.firstOrNull()
                    ?.takeIf { it.value >= 100 }?.let { f.passOn(some(it.value / 100), it.key) }
                4 -> f.claim(Claim.BACK).takeIf { it >= 100 }?.let { f.compensate(some(it / 100)) }
                5 -> f.claim(Claim.BORROW).takeIf { it >= 100 }?.let { f.giveBack(some(it / 100)) }
                6 -> f.refund(some(300))
                7 -> f.commonBuys(some(700), own = some(200))
                8 -> f.give(some(1000))
            }
        }
        assertTrue("${f.txs.size} halves", f.txs.size > 1000)
        for (book in listOf(Family.MINE, Family.FAMILY)) assertEquals(0L, Balances.all(f.txs, book).values.sum())
        assertEquals(f.claim(Claim.PLEDGE), Balances.openPledges(f.txs.filter { it.book == Family.FAMILY }, Family.ME).values.sum())
    }
}
