package org.vetalguru.moneylog.core

/** Why an operation cannot be recorded. The screens turn it into words. */
enum class Refusal {
    NOTHING_TO_RECORD,
    AMOUNT_NOT_POSITIVE,
    AMOUNT_TOO_LARGE,

    /** Someone else's personal spending is not ours to record. */
    NOT_YOUR_PERSONAL_BOOK,

    /** More than is owed: the rest would be a gift or a new debt, and that is another operation. */
    MORE_THAN_OWED,
    SAME_ACCOUNT,
    BAD_SHARE,

    /** The value in hryvnias was needed and is missing. */
    RATE_NEEDED,

    /** The two books are only joined by the family operations. */
    OTHER_BOOK,
}

class RefusedException(val refusal: Refusal) : IllegalArgumentException(refusal.name)

private fun refuse(r: Refusal): Nothing = throw RefusedException(r)

/** An account as the rules need it: where it is and what it holds. */
data class AccountRef(val id: String, val book: String, val currency: Currency = Currency.BASE) {
    val acc get() = Acc.account(id)
}

/** The words around an operation. */
data class Facts(val id: String, val date: String, val party: String = "", val note: String = "")

/** A part of a receipt: a category and whether the family or the person pays for it in the end. */
data class Part(val category: String, val amount: Long, val shared: Boolean)

/** Who paid, and from where. */
sealed interface Payer {
    /** Me, from my own card or cash. */
    data class Me(val account: AccountRef) : Payer

    /** Someone whose own book is not here: only the family half is recorded. */
    data class Other(val person: String) : Payer

    /** The common card or a cash envelope. */
    data class Common(val account: AccountRef) : Payer
}

/**
 * Turns what a person did into operations in the books. [me] is the id of
 * the person who keeps [mine]; [family] is the family book.
 *
 * Every function returns the halves to save together. None of them sets one
 * debt off against another.
 */
class Rules(private val me: String, private val mine: String, private val family: String) {
    /** A purchase; [parts] split the receipt by category and by who bears it. */
    fun expense(f: Facts, payer: Payer, parts: List<Part>, rate: Rate = Rate.BASE): List<Tx> {
        if (parts.isEmpty()) refuse(Refusal.NOTHING_TO_RECORD)
        parts.forEach { check(it.amount) }
        val account = when (payer) {
            is Payer.Me -> payer.account.also { inBook(it, mine) }
            is Payer.Common -> payer.account.also { inBook(it, family) }
            is Payer.Other -> null
        }
        if (account != null && rate.currency != account.currency) refuse(Refusal.RATE_NEEDED)
        val total = check(parts.sumOf { it.amount })
        val values = values(parts.map { it.amount }, rate)
        val shared = parts.zip(values).filter { it.first.shared }
        val own = parts.zip(values).filterNot { it.first.shared }
        val sharedValue = shared.sumOf { it.second }
        val ownValue = own.sumOf { it.second }
        val paid = account?.let { Line(it.acc, -total, it.currency, -(sharedValue + ownValue)) }
        val back = Acc.claim(Claim.BACK, me)
        val borrow = Acc.claim(Claim.BORROW, me)

        return when (payer) {
            is Payer.Me -> pair(
                f,
                TxType.EXPENSE,
                personal = listOf(paid!!) + categories(own) + line(back, sharedValue),
                family = if (shared.isEmpty()) emptyList() else categories(shared) + line(back, -sharedValue),
                payer = me,
            )

            is Payer.Other -> {
                if (own.isNotEmpty()) refuse(Refusal.NOT_YOUR_PERSONAL_BOOK)
                val owed = Acc.claim(Claim.BACK, payer.person)
                pair(f, TxType.EXPENSE, emptyList(), categories(shared) + line(owed, -sharedValue), payer.person)
            }

            is Payer.Common -> pair(
                f,
                TxType.EXPENSE,
                personal = if (own.isEmpty()) emptyList() else categories(own) + line(borrow, -ownValue),
                family = listOf(paid!!) + categories(shared) + line(borrow, ownValue),
                payer = "",
            )
        }
    }

    /**
     * My income. [sharePercent] of it is promised to the family at once and
     * waits until [passOn] records the transfer.
     */
    fun income(f: Facts, to: AccountRef, category: String, amount: Long, sharePercent: Int, rate: Rate = Rate.BASE): List<Tx> {
        inBook(to, mine)
        val value = worth(to, check(amount), rate)
        val share = share(value, sharePercent)
        return pair(
            f,
            TxType.INCOME,
            personal = listOf(Line(to.acc, amount, to.currency, value), Line(Acc.category(category), -value)) + promise(me, -share),
            family = promise(me, share),
            payer = me,
        )
    }

    /** The income of someone whose book is not here: only their share is recorded. */
    fun incomeOfOther(f: Facts, person: String, amount: Long, sharePercent: Int): List<Tx> {
        val share = share(check(amount), sharePercent)
        if (share == 0L) refuse(Refusal.NOTHING_TO_RECORD)
        return pair(f, TxType.INCOME, emptyList(), promise(person, share), person)
    }

    /** Income straight into the common money, such as interest on a family deposit. */
    fun commonIncome(f: Facts, to: AccountRef, category: String, amount: Long, rate: Rate = Rate.BASE): List<Tx> {
        inBook(to, family)
        val value = worth(to, check(amount), rate)
        val lines = listOf(Line(to.acc, amount, to.currency, value), Line(Acc.category(category), -value))
        return pair(f, TxType.INCOME, emptyList(), lines, "")
    }

    /**
     * I pass on [amount] of the share promised from [income]; [left] is what
     * is still open there. Always in hryvnias.
     */
    fun passOn(f: Facts, from: AccountRef, to: AccountRef, amount: Long, income: String, left: Long): List<Tx> =
        settle(f, TxType.PLEDGE, Claim.PLEDGE, from, to, amount, left, income)

    /** The same for someone whose book is not here: the money arrives in [to]. */
    fun passOnByOther(f: Facts, person: String, to: AccountRef, amount: Long, income: String, left: Long): List<Tx> {
        upTo(amount, left)
        val lines = common(to, amount) + line(Acc.claim(Claim.PLEDGE, person), -amount)
        return pair(f, TxType.PLEDGE, emptyList(), lines, person, income)
    }

    /** The family gives me back what I paid; [owed] is what it owes me now. */
    fun compensate(f: Facts, from: AccountRef, to: AccountRef, amount: Long, owed: Long): List<Tx> {
        upTo(amount, owed)
        inBook(to, mine)
        val back = Acc.claim(Claim.BACK, me)
        return pair(f, TxType.COMPENSATION, own(to, amount) + line(back, -amount), common(from, -amount) + line(back, amount), me)
    }

    /** The same for someone whose book is not here. */
    fun compensateOther(f: Facts, person: String, from: AccountRef, amount: Long, owed: Long): List<Tx> {
        upTo(amount, owed)
        return pair(
            f,
            TxType.COMPENSATION,
            emptyList(),
            common(from, -amount) + line(Acc.claim(Claim.BACK, person), amount),
            person,
        )
    }

    /**
     * The family hands me [amount]. What it [owed] me is paid first; the rest
     * is still common money, which I hold: now I owe it.
     */
    fun handOver(f: Facts, from: AccountRef, to: AccountRef, amount: Long, owed: Long): List<Tx> {
        val settled = minOf(check(amount), maxOf(owed, 0))
        if (settled == amount) return compensate(f, from, to, amount, owed)
        inBook(to, mine)
        val back = Acc.claim(Claim.BACK, me)
        val borrow = Acc.claim(Claim.BORROW, me)
        val held = amount - settled
        return pair(
            f,
            if (settled > 0) TxType.COMPENSATION else TxType.TRANSFER,
            personal = own(to, amount) + line(back, -settled) + line(borrow, -held),
            family = common(from, -amount) + line(back, settled) + line(borrow, held),
            payer = me,
        )
    }

    /**
     * What the family owes me and the common money that I hold, both less by
     * [amount]. Only when I ask: by themselves debts are never netted. No account moves.
     */
    fun setOff(f: Facts, amount: Long, owed: Long, held: Long): List<Tx> {
        upTo(amount, minOf(owed, held))
        val back = Acc.claim(Claim.BACK, me)
        val borrow = Acc.claim(Claim.BORROW, me)
        return pair(f, TxType.GIVE_BACK, line(borrow, amount) + line(back, -amount), line(borrow, -amount) + line(back, amount), me)
    }

    /** I return common money that I spent on myself; [owed] is how much. */
    fun giveBack(f: Facts, from: AccountRef, to: AccountRef, amount: Long, owed: Long): List<Tx> =
        settle(f, TxType.GIVE_BACK, Claim.BORROW, from, to, amount, owed, null)

    /** I add to the common money beyond any promise. */
    fun gift(f: Facts, from: AccountRef, to: AccountRef, amount: Long): List<Tx> {
        check(amount)
        inBook(from, mine)
        val given = Acc.given(me)
        return pair(f, TxType.GIFT, own(from, -amount) + line(given, amount), common(to, amount) + line(given, -amount), me)
    }

    /** The same from someone whose book is not here. */
    fun giftFromOther(f: Facts, person: String, to: AccountRef, amount: Long): List<Tx> {
        check(amount)
        return pair(f, TxType.GIFT, emptyList(), common(to, amount) + line(Acc.given(person), -amount), person)
    }

    /**
     * Money from one account to another of the same book: a withdrawal, an
     * envelope, an exchange. [value] is what it was worth in hryvnias; when
     * one side is in hryvnias it is that side, otherwise it must be given.
     */
    fun transfer(f: Facts, from: AccountRef, to: AccountRef, sent: Long, received: Long, value: Long? = null): List<Tx> {
        check(sent)
        check(received)
        if (from.book != to.book) refuse(Refusal.OTHER_BOOK)
        if (from.id == to.id) refuse(Refusal.SAME_ACCOUNT)
        if (from.currency == to.currency && sent != received) refuse(Refusal.RATE_NEEDED)
        val worth = when (Currency.BASE) {
            from.currency -> sent
            to.currency -> received
            else -> check(value ?: refuse(Refusal.RATE_NEEDED))
        }
        val lines = listOf(Line(from.acc, -sent, from.currency, -worth), Line(to.acc, received, to.currency, worth))
        return listOf(tx(f, from.book, TxType.TRANSFER, lines))
    }

    /**
     * Money that came in and is no income: from someone else of the
     * family, a debt that a friend gave back, my own from an account that is
     * not here.
     * [giver] is a person of the family or [Acc.SOMEONE]. Nothing that is owed
     * changes by it.
     */
    fun handed(f: Facts, to: AccountRef, amount: Long, giver: String = Acc.SOMEONE, rate: Rate = Rate.BASE): List<Tx> {
        val value = worth(to, check(amount), rate)
        val from = if (to.book == family) Acc.SOMEONE else giver
        val lines = listOf(Line(to.acc, amount, to.currency, value), Line(Acc.given(from), -value))
        return listOf(tx(f, to.book, TxType.TRANSFER, lines))
    }

    /** I pay off a part of the family's debt to a bank from my own money: the family owes it to me. */
    fun repayShared(f: Facts, from: AccountRef, loan: AccountRef, amount: Long): List<Tx> {
        check(amount)
        val back = Acc.claim(Claim.BACK, me)
        return pair(f, TxType.TRANSFER, own(from, -amount) + line(back, amount), common(loan, amount) + line(back, -amount), me)
    }

    /** The same for someone whose book is not here. */
    fun repayByOther(f: Facts, person: String, loan: AccountRef, amount: Long): List<Tx> {
        check(amount)
        return pair(f, TxType.TRANSFER, emptyList(), common(loan, amount) + line(Acc.claim(Claim.BACK, person), -amount), person)
    }

    /**
     * A shop returned money for a family purchase that I had paid. What the
     * family still [owed] me goes down first; the rest came out of money it
     * had already given back, so now I owe it.
     */
    fun refundShared(f: Facts, to: AccountRef, category: String, amount: Long, owed: Long, purchase: String? = null): List<Tx> {
        check(amount)
        inBook(to, mine)
        val fromDebt = minOf(amount, maxOf(owed, 0))
        val back = Acc.claim(Claim.BACK, me)
        val borrow = Acc.claim(Claim.BORROW, me)
        return pair(
            f,
            TxType.REFUND,
            personal = own(to, amount) + line(back, -fromDebt) + line(borrow, -(amount - fromDebt)),
            family = line(Acc.category(category), -amount) + line(back, fromDebt) + line(borrow, amount - fromDebt),
            payer = me,
            settles = purchase,
        )
    }

    /** A shop returned money into the account it was paid from: my own spending or common money. */
    fun refund(f: Facts, to: AccountRef, category: String, amount: Long, rate: Rate = Rate.BASE, purchase: String? = null): List<Tx> {
        val value = worth(to, check(amount), rate)
        val lines = listOf(Line(to.acc, amount, to.currency, value), Line(Acc.category(category), -value))
        return listOf(tx(f, to.book, TxType.REFUND, lines).copy(settles = purchase))
    }

    /** What an account held when its history starts; a debt is negative. */
    fun opening(f: Facts, account: AccountRef, balance: Long, rate: Rate = Rate.BASE): List<Tx> {
        if (balance == 0L) refuse(Refusal.NOTHING_TO_RECORD)
        bounded(balance)
        val value = worth(account, balance, rate)
        return listOf(
            tx(f, account.book, TxType.OPENING, listOf(Line(account.acc, balance, account.currency, value), Line(Acc.OPENING, -value))),
        )
    }

    /** The money was counted: [counted] against [recorded]. The difference goes to [category]. */
    fun adjust(f: Facts, account: AccountRef, recorded: Long, counted: Long, category: String, rate: Rate = Rate.BASE): List<Tx> {
        val diff = bounded(counted) - bounded(recorded)
        if (diff == 0L) refuse(Refusal.NOTHING_TO_RECORD)
        val value = worth(account, diff, rate)
        val lines = listOf(Line(account.acc, diff, account.currency, value), Line(Acc.category(category), -value))
        return listOf(tx(f, account.book, TxType.ADJUSTMENT, lines))
    }

    // A debt of mine that a transfer into the common money settles.
    private fun settle(
        f: Facts,
        type: TxType,
        claim: Claim,
        from: AccountRef,
        to: AccountRef,
        amount: Long,
        owed: Long,
        settles: String?,
    ): List<Tx> {
        upTo(amount, owed)
        inBook(from, mine)
        val acc = Acc.claim(claim, me)
        return pair(f, type, own(from, -amount) + line(acc, amount), common(to, amount) + line(acc, -amount), me, settles)
    }

    // The two halves of a share: what is promised, and that it was given.
    // [sign] < 0 in the person's own book, > 0 in the family's.
    private fun promise(person: String, signed: Long) = line(Acc.claim(Claim.PLEDGE, person), signed) + line(Acc.given(person), -signed)

    private fun own(a: AccountRef, amount: Long) = hryvnias(a, mine, amount)
    private fun common(a: AccountRef, amount: Long) = hryvnias(a, family, amount)

    private fun hryvnias(a: AccountRef, book: String, amount: Long): List<Line> {
        inBook(a, book)
        if (a.currency != Currency.BASE) refuse(Refusal.RATE_NEEDED)
        return listOf(Line(a.acc, amount))
    }

    private fun line(acc: Acc, amount: Long) = if (amount == 0L) emptyList() else listOf(Line(acc, amount))

    // One line a category: two parts of a receipt in one category are one sum.
    private fun categories(parts: List<Pair<Part, Long>>) =
        parts.groupBy { it.first.category }.flatMap { (c, ps) -> line(Acc.category(c), ps.sumOf { it.second }) }

    // The parts in hryvnias; rounding never loses a kopeck of the total.
    private fun values(amounts: List<Long>, rate: Rate): List<Long> {
        var sum = 0L
        var done = 0L
        return amounts.map { a ->
            sum += a
            val upToHere = rate.valueOf(sum)
            (upToHere - done).also { done = upToHere }
        }
    }

    private fun worth(a: AccountRef, amount: Long, rate: Rate): Long {
        if (rate.currency != a.currency) refuse(Refusal.RATE_NEEDED)
        return rate.valueOf(amount)
    }

    private fun share(value: Long, percent: Int): Long {
        if (percent !in 0..PERCENT) refuse(Refusal.BAD_SHARE)
        return value * percent / PERCENT
    }

    private fun check(amount: Long): Long {
        if (amount <= 0) refuse(Refusal.AMOUNT_NOT_POSITIVE)
        return bounded(amount)
    }

    private fun bounded(amount: Long): Long {
        if (amount > Amounts.MAX || amount < -Amounts.MAX) refuse(Refusal.AMOUNT_TOO_LARGE)
        return amount
    }

    private fun upTo(amount: Long, owed: Long) {
        check(amount)
        if (amount > owed) refuse(Refusal.MORE_THAN_OWED)
    }

    private fun inBook(a: AccountRef, book: String) {
        if (a.book != book) refuse(Refusal.OTHER_BOOK)
    }

    private fun pair(f: Facts, type: TxType, personal: List<Line>, family: List<Line>, payer: String, settles: String? = null): List<Tx> {
        val both = personal.isNotEmpty() && family.isNotEmpty()
        return listOfNotNull(
            personal.takeIf { it.isNotEmpty() }?.let { tx(f, mine, type, it).copy(pair = this.family.takeIf { both }, settles = settles) },
            family.takeIf { it.isNotEmpty() }
                ?.let { tx(f, this.family, type, it).copy(pair = mine.takeIf { both }, payer = payer, settles = settles) },
        )
    }

    private fun tx(f: Facts, book: String, type: TxType, lines: List<Line>) =
        Tx(id = f.id, book = book, type = type, date = f.date, lines = lines, party = f.party, note = f.note)

    private companion object {
        const val PERCENT = 100
    }
}
