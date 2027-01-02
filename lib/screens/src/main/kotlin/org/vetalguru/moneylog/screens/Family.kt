package org.vetalguru.moneylog.screens

import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.client.Person
import org.vetalguru.moneylog.core.Acc
import org.vetalguru.moneylog.core.AccountRef
import org.vetalguru.moneylog.core.Balances
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.Facts
import org.vetalguru.moneylog.core.Rules
import org.vetalguru.moneylog.core.Tx
import org.vetalguru.moneylog.core.TxType

/** One thing that is owed. Each stands on its own: none is set off against another unless the person asks. */
data class Debt(val kind: Claim, val person: Person, val amount: Long, val mine: Boolean)

/** The share of one income that is still to pass on. */
data class OpenShare(val income: String, val date: String, val name: String, val left: Long)

/** The family screen. */
class FamilyView(private val books: Books) {
    /** What is owed now, mine first, in the order: owed to a person, promised, taken. */
    val debts: List<Debt> = books.people.sortedBy { it.id != books.mine }.flatMap { p ->
        Claim.entries.mapNotNull { k -> books.claim(k, p.id).takeIf { it != 0L }?.let { Debt(k, p, it, p.id == books.mine) } }
    }

    fun openShares(person: String): List<OpenShare> = books.openPledges(person).filterValues { it > 0 }.map { (income, left) ->
        val halves = books.operation(income)
        val t = halves.first()
        val category = halves.flatMap { it.lines }.find { it.acc.isCategory }?.acc?.id
        OpenShare(income, t.date, t.party.ifEmpty { category?.let { Catalog.name(books, it) }.orEmpty() }, left)
    }

    /** What the family owes me, as far as I hold its money: one may be set off against the other, if I ask. */
    val toSetOff: Long = books.mine?.let { me -> minOf(books.claim(Claim.BACK, me), books.claim(Claim.BORROW, me)) }?.coerceAtLeast(0) ?: 0

    /**
     * My transfers to the family that were recorded before the income they
     * are the share of, and so count as gifts. Newest first; empty when no share is open.
     */
    val earlyGifts: List<Tx> = run {
        val me = books.mine ?: return@run emptyList()
        val since = openShares(me).minOfOrNull { it.date } ?: return@run emptyList()
        books.operations(me).filter { it.type == TxType.GIFT && it.date >= since }
    }

    /** What each has put into the common money in all. A share that is only promised is not there yet. */
    val given: List<Pair<Person, Long>> = books.people.map { p ->
        p to -Balances.of(books.operations(books.family.orEmpty()), Acc.given(p.id)) - books.claim(Claim.PLEDGE, p.id)
    }.filter { it.second != 0L }
}

/** Closing a debt, in full or in part. */
object Settling {
    /**
     * [amount] against [debt]. [from] and [to] are the accounts that are in
     * the books: for someone whose own accounts are not here only the common
     * side is needed. Null when it does not fit the debt.
     */
    @Suppress("LongParameterList")
    fun settle(
        books: Books,
        rules: Rules,
        debt: Debt,
        facts: Facts,
        own: AccountRef?,
        common: AccountRef,
        amount: Long,
        newId: () -> String,
    ): List<List<Tx>>? {
        val owed = books.claim(debt.kind, debt.person.id)
        if (amount <= 0 || amount > owed) return null
        if (!debt.mine) return ofOther(books, rules, debt, facts, common, amount, newId)
        if (own == null) return null
        return when (debt.kind) {
            Claim.BACK -> listOf(rules.compensate(facts, common, own, amount, owed))
            Claim.BORROW -> listOf(rules.giveBack(facts, own, common, amount, owed))
            Claim.PLEDGE -> passOn(books, rules, facts, own, common, amount, newId).takeIf { it.second == 0L }?.first
        }
    }

    /** [gift] was the share of an income after all: the same transfer, now under that income. What is beyond the share stays a gift. */
    fun asShare(books: Books, rules: Rules, gift: Tx, newId: () -> String): List<List<Tx>> {
        val moved = books.operation(gift.id).flatMap { it.lines }.filter { it.acc.isAccount }
        val from = books.account(moved.single { it.amount < 0 }.acc.id)!!.ref
        val to = books.account(moved.single { it.amount > 0 }.acc.id)!!.ref
        val amount = moved.single { it.amount > 0 }.amount
        val facts = Facts(gift.id, gift.date, gift.party, gift.note)
        val (shares, rest) = passOn(books, rules, facts, from, to, amount, newId)
        return if (rest == 0L || shares.isEmpty()) shares else shares + listOf(rules.gift(facts.copy(id = newId()), from, to, rest))
    }

    @Suppress("LongParameterList")
    private fun ofOther(
        books: Books,
        rules: Rules,
        debt: Debt,
        facts: Facts,
        common: AccountRef,
        amount: Long,
        newId: () -> String,
    ): List<List<Tx>>? = when (debt.kind) {
        Claim.BACK -> listOf(rules.compensateOther(facts, debt.person.id, common, amount, books.claim(Claim.BACK, debt.person.id)))

        Claim.PLEDGE -> spread(books, debt.person.id, amount) { i, income, part, left ->
            rules.passOnByOther(facts.nth(i, newId), debt.person.id, common, part, income, left)
        }.takeIf { it.second == 0L }?.first

        // Taking common money for oneself is recorded only in one's own book.
        Claim.BORROW -> null
    }

    /** Passes on what is promised, the oldest income first. Returns the operations and what is left of [amount]. */
    @Suppress("LongParameterList")
    fun passOn(
        books: Books,
        rules: Rules,
        facts: Facts,
        from: AccountRef,
        to: AccountRef,
        amount: Long,
        newId: () -> String,
    ): Pair<List<List<Tx>>, Long> = spread(books, books.me, amount) { i, income, part, left ->
        rules.passOn(facts.nth(i, newId), from, to, part, income, left)
    }

    private fun Facts.nth(i: Int, newId: () -> String) = if (i == 0) this else copy(id = newId())

    private fun spread(
        books: Books,
        person: String,
        amount: Long,
        one: (Int, String, Long, Long) -> List<Tx>,
    ): Pair<List<List<Tx>>, Long> {
        var rest = amount
        val out = ArrayList<List<Tx>>()
        for ((income, left) in books.openPledges(person)) {
            val part = minOf(rest, left)
            if (part <= 0) continue
            out += one(out.size, income, part, left)
            rest -= part
        }
        return out to rest
    }
}
