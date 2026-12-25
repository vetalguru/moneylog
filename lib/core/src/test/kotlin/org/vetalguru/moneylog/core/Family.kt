package org.vetalguru.moneylog.core

import org.junit.Assert.assertEquals

/** Two books and the people in them, for the tests. All sums are made up. */
class Family {
    val rules = Rules(me = ME, mine = MINE, family = FAMILY)
    val card = AccountRef("card", MINE)
    val euroCard = AccountRef("euro", MINE, Currency.EUR)
    val pot = AccountRef("pot", FAMILY)
    val envelope = AccountRef("envelope", FAMILY)
    val dollars = AccountRef("dollars", FAMILY, Currency.USD)

    val txs = mutableListOf<Tx>()
    private var n = 0

    fun facts(date: String = "2026-12-01") = Facts(id = "t${++n}", date = date)

    /** Records an operation and checks what must hold after every one. Returns its id. */
    fun add(halves: List<Tx>): String {
        txs += halves
        for (t in halves) assertEquals("${t.type} in ${t.book}", null, TxCheck.problem(t))
        assertEquals("halves share an id", 1, halves.map { it.id }.distinct().size)
        for (acc in SHARED) assertEquals("both books agree on $acc", 0L, Balances.of(txs, acc))
        for (k in Claim.entries) for (p in listOf(ME, PARTNER)) check(claim(k, p) >= 0) { "$k of $p is below zero" }
        return halves.first().id
    }

    fun claim(k: Claim, person: String = ME) = Balances.claim(txs.filter { it.book == FAMILY }, k, person)
    fun balance(a: AccountRef) = Balances.of(txs, a.acc)
    fun spent(book: String) = Balances.all(txs, book).filterKeys { it.isCategory }.values.filter { it > 0 }.sum()
    fun left(income: String, person: String = ME) = Balances.openPledges(txs.filter { it.book == FAMILY }, person)[income] ?: 0L

    // The steps of the examples, in whole hryvnias.
    fun buy(shared: Long, own: Long = 0) = add(
        rules.expense(facts(), Payer.Me(card), listOf(Part(FOOD, shared * 100, true), Part(FUN, own * 100, false)).filter { it.amount > 0 }),
    )
    fun partnerBuys(sum: Long) = add(rules.expense(facts(), Payer.Other(PARTNER), listOf(Part(FOOD, sum * 100, true))))
    fun commonBuys(shared: Long, own: Long = 0) = add(
        rules.expense(facts(), Payer.Common(pot), listOf(Part(FOOD, shared * 100, true), Part(FUN, own * 100, false)).filter { it.amount > 0 }),
    )
    fun compensate(sum: Long) = add(rules.compensate(facts(), pot, card, sum * 100, claim(Claim.BACK)))
    fun compensatePartner(sum: Long) = add(rules.compensateOther(facts(), PARTNER, pot, sum * 100, claim(Claim.BACK, PARTNER)))
    fun earn(sum: Long) = add(rules.income(facts(), card, SALARY, sum * 100, sharePercent = SHARE))
    fun partnerEarns(sum: Long) = add(rules.incomeOfOther(facts(), PARTNER, sum * 100, sharePercent = SHARE))
    fun passOn(sum: Long, income: String) = add(rules.passOn(facts(), card, pot, sum * 100, income, left(income)))
    fun partnerPassesOn(sum: Long, income: String) = add(rules.passOnByOther(facts(), PARTNER, pot, sum * 100, income, left(income, PARTNER)))
    fun give(sum: Long) = add(rules.gift(facts(), card, pot, sum * 100))
    fun partnerGives(sum: Long) = add(rules.giftFromOther(facts(), PARTNER, pot, sum * 100))
    fun refund(sum: Long) = add(rules.refundShared(facts(), card, FOOD, sum * 100, claim(Claim.BACK)))
    fun giveBack(sum: Long) = add(rules.giveBack(facts(), card, pot, sum * 100, claim(Claim.BORROW)))

    companion object {
        const val ME = "maria"
        const val PARTNER = "partner"
        const val MINE = "book-mine"
        const val FAMILY = "book-family"
        const val FOOD = "food"
        const val FUN = "fun"
        const val SALARY = "salary"

        /** The share of an income that goes to the family in the examples, per cent. */
        const val SHARE = 40
        private val SHARED = Claim.entries.map { Acc.claim(it, ME) } + Acc.given(ME)
    }
}
