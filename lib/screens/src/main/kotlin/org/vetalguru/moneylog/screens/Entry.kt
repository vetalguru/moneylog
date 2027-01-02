package org.vetalguru.moneylog.screens

import java.math.BigDecimal
import java.math.RoundingMode
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.client.Every
import org.vetalguru.moneylog.core.Acc
import org.vetalguru.moneylog.core.AccountRef
import org.vetalguru.moneylog.core.Amounts
import org.vetalguru.moneylog.core.Balances
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Facts
import org.vetalguru.moneylog.core.Part
import org.vetalguru.moneylog.core.Payer
import org.vetalguru.moneylog.core.Rate
import org.vetalguru.moneylog.core.Rules
import org.vetalguru.moneylog.core.Tx
import org.vetalguru.moneylog.core.TxType

enum class Mode { EXPENSE, INCOME, TRANSFER }

/** What money that came in was. */
enum class Came {
    INCOME,

    /** A shop gave it back for a purchase: the category and the bearer are the purchase's. */
    REFUND,

    /** Handed over by someone, such as another person of the family: there is more on the account, and nothing was earned. */
    HANDED,
}

/** Who bears a purchase in the end. */
enum class Whose { MINE, SHARED, SPLIT }

/** Which number the keypad types into. */
enum class Field { AMOUNT, OWN, RECEIVED, RATE, INTEREST }

/** Where the money comes from: an account, or a person whose own accounts are not here. */
sealed interface Source {
    data class From(val account: String) : Source
    data class Someone(val person: String) : Source
}

/** What still keeps an operation from being recorded. */
enum class Missing {
    AMOUNT,
    CATEGORY,
    SOURCE,
    TARGET,
    SAME_ACCOUNT,
    RATE,
    RECEIVED,

    /** My part is larger than the whole receipt. */
    OWN_PART,

    /** Someone else's personal spending is not ours to record. */
    NOT_YOURS,

    /** Common money goes to a person only against what the family owes them. */

    /** The two books meet in hryvnias. */
    HRYVNIAS_ONLY,

    /** A loan is paid in its own currency. */
    LOAN_CURRENCY,

    /** Common money does not pay my own loan. */
    OTHER_LOAN,

    /** A common account does not pay: someone did, and the family returns it. */
    PAYER,

    /** The family has got the share of this income already: that transfer goes first. */
    SHARE_PASSED,
}

/** What the button will do. */
sealed interface Plan {
    data class Not(val missing: Missing) : Plan

    /** [operations] are saved together, each with its halves. */
    data class Ready(val operations: List<List<Tx>>, val effect: Effect = Effect.None) : Plan
}

/** What recording it changes between me and the family, in kopecks. */
sealed interface Effect {
    data object None : Effect
    data class FamilyOwesMe(val amount: Long) : Effect
    data class FamilyOwes(val person: String, val amount: Long) : Effect
    data class IOwe(val amount: Long) : Effect
    data class Shared(val toFamily: Long, val left: Long) : Effect
    data class Settles(val claim: Claim, val amount: Long) : Effect
    data object Gift : Effect

    /** The family pays [settled] of what it owes; [held] is beyond that, and stays common money in my hands. */
    data class HandedOver(val settled: Long, val held: Long) : Effect

    /** Common money that I held goes back, and with it the [share] of an income. */
    data class Returned(val amount: Long, val share: Long) : Effect
}

/**
 * The entry screen: what is typed and chosen so far. Never changes: every
 * tap makes the next one. [plan] turns it into operations.
 */
data class Entry(
    val date: String,
    val mode: Mode = Mode.EXPENSE,
    val amount: String = "",
    /** My part of a receipt that is split. */
    val own: String = "",
    /** What arrives when the two accounts hold different currencies. */
    val received: String = "",
    /** How much of a loan's payment is interest; the rest makes the debt smaller. */
    val interest: String = "",
    /** Hryvnias for one unit of the source's currency. */
    val rate: String = "",
    val field: Field = Field.AMOUNT,
    val category: String? = null,
    val whose: Whose = Whose.SHARED,
    val source: Source? = null,
    /** The account a transfer goes to; of money that was [handed] over, the person it came from. */
    val target: String? = null,
    val party: String = "",
    val note: String = "",
    /** The operation being changed; null for a new one. */
    val id: String? = null,
    /** The per cent promised when the income was recorded, if it is being changed. */
    val sharePercent: Int? = null,
    /** Whether the family gets its share of this income. Not all that comes in is earned. */
    val sharing: Boolean = true,
    val came: Came = Came.INCOME,
    /** The purchase that the money came back for, if it is known. */
    val purchase: String? = null,
    /** Money for the family is first what I hold of it, not the share of an income; null when it was not said. */
    val returns: Boolean? = null,
    /** Lines of bank statements that this operation explains. */
    val lines: List<String> = emptyList(),
    /** How often it comes again. */
    val every: Every = Every.ONCE,
    /** The sum was filled in, not typed: the first digit starts a new one. */
    val fresh: Boolean = false,
) {
    val refund: Boolean get() = came == Came.REFUND
    val handed: Boolean get() = came == Came.HANDED

    /** A key of the keypad: a digit, `00`, `,`, `+`, `=`, [CLEAR] or [BACK]. */
    fun press(key: String): Entry {
        val before = if (fresh && field == Field.AMOUNT && key.first().isDigit()) "" else value(field)
        return with(field, Keypad.press(before, key, currencyDigits(field))).copy(fresh = fresh && field != Field.AMOUNT)
    }

    fun value(f: Field) = when (f) {
        Field.AMOUNT -> amount
        Field.OWN -> own
        Field.RECEIVED -> received
        Field.INTEREST -> interest
        Field.RATE -> rate
    }

    fun with(f: Field, text: String) = when (f) {
        Field.AMOUNT -> copy(amount = text)
        Field.OWN -> copy(own = text)
        Field.RECEIVED -> copy(received = text)
        Field.INTEREST -> copy(interest = text)
        Field.RATE -> copy(rate = text)
    }

    // Satoshi need eight digits after the comma, a rate four.
    private fun currencyDigits(f: Field) = if (f == Field.RATE) RATE_DIGITS else MOST_DIGITS

    fun inMode(m: Mode): Entry {
        if (m == mode) return this
        return copy(
            mode = m,
            category = null,
            field = Field.AMOUNT,
            own = "",
            received = "",
            interest = "",
            sharing = true,
            came = Came.INCOME,
            target = target.takeUnless { handed },
            purchase = null,
        )
    }

    /** Tells what came in. A refund does not repeat, and only an income comes from a person straight into common money. */
    fun asCame(c: Came): Entry {
        if (c == came) return this
        return copy(
            came = c,
            category = null,
            purchase = null,
            own = "",
            whose = if (whose == Whose.SPLIT) Whose.SHARED else whose,
            source = source.takeUnless { c != Came.INCOME && it is Source.Someone },
            target = null,
            every = if (c == Came.REFUND) Every.ONCE else every,
        )
    }

    /** The per cent of this income that goes to the family; zero where there is nothing to choose. */
    fun share(books: Books): Int {
        val mine = mode == Mode.INCOME && came == Came.INCOME && sourceAccount(books)?.book == books.mine
        return if (mine) sharePercent ?: books.sharePercent else 0
    }

    /** Picks who bears it; a split receipt goes on with my part. */
    fun borneBy(w: Whose) = copy(
        whose = w,
        field = if (w ==
            Whose.SPLIT
        ) {
            Field.OWN
        } else {
            Field.AMOUNT
        },
        own = if (w == Whose.SPLIT) own else "",
    )

    /** Money for the family may be a share of an income or what I hold of the family's, and only the person knows which. */
    fun mayReturn(books: Books): Boolean = mode == Mode.TRANSFER && sourceAccount(books)?.book == books.mine &&
        targetAccount(books)?.let { it.book == books.family && it.type != AccountType.LOAN } == true &&
        held(books) > 0 && books.claim(Claim.PLEDGE, books.me) > 0

    /** The family's money that I held on the day of this: a line of an old statement does not return what came later. */
    fun held(books: Books): Long {
        val borrow = Acc.claim(Claim.BORROW, books.me)
        val then = Balances.of(books.operations(books.family.orEmpty()).filter { it.date <= date }, borrow)
        return minOf(then, books.claim(Claim.BORROW, books.me)).coerceAtLeast(0)
    }

    /** What was said, or else what is likely: a share when one is waited for, unless the sum is just what I hold. */
    fun returnsFirst(books: Books): Boolean {
        val held = held(books)
        return returns ?: (held > 0 && (books.claim(Claim.PLEDGE, books.me) <= 0 || total(books) == held))
    }

    fun currency(books: Books): Currency = sourceAccount(books)?.currency ?: Currency.BASE

    /** The whole sum in the smallest units, if it is one. */
    fun total(books: Books): Long? = Amounts.parse(amount, currency(books))

    fun sourceAccount(books: Books): Account? = (source as? Source.From)?.let { books.account(it.account) }
    fun targetAccount(books: Books): Account? = target?.let(books::account)

    /** Whether the rate has to be known: a foreign currency meets hryvnias. */
    fun needsRate(books: Books): Boolean {
        val from = currency(books)
        if (from == Currency.BASE) return false
        if (repays(books)) return true
        val to = targetAccount(books)?.currency
        return mode != Mode.TRANSFER || (to != null && to != Currency.BASE)
    }

    fun needsReceived(books: Books): Boolean {
        val to = targetAccount(books) ?: return false
        return mode == Mode.TRANSFER && to.currency != currency(books)
    }

    /** Whether it pays off a debt to a bank or a shop. */
    fun repays(books: Books): Boolean = mode == Mode.TRANSFER && targetAccount(books)?.type == AccountType.LOAN

    /**
     * Whether it would spend straight from a common account. An operation
     * recorded so before stays as it is, and so does a line of a bank: the
     * bank knows where the money went from.
     */
    fun paidByFamily(books: Books): Boolean {
        val from = sourceAccount(books)?.takeIf { it.book == books.family } ?: return false
        if (mode != Mode.EXPENSE && !repays(books)) return false
        val before = id?.let { of(books.operation(it), books) }
        if (before?.source == source && before?.mode == mode && (mode == Mode.EXPENSE || before.repays(books))) return false
        return books.bank.none { it.id in lines && it.account == from.id }
    }

    fun plan(books: Books, rules: Rules, newId: () -> String): Plan = try {
        val ready = Planner(this, books, rules, newId)
        when (mode) {
            Mode.EXPENSE -> ready.expense()
            Mode.INCOME -> when (came) {
                Came.INCOME -> ready.income()
                Came.REFUND -> ready.refund()
                Came.HANDED -> ready.handed()
            }
            Mode.TRANSFER -> ready.transfer()
        }
    } catch (e: NotYet) {
        Plan.Not(e.missing)
    }

    /** The next one after this was recorded: the same place and account, a new sum. */
    fun next() = Entry(
        date = date,
        mode = mode,
        source = source,
        target = target.takeUnless { handed },
        whose = if (whose ==
            Whose.SPLIT
        ) {
            Whose.SHARED
        } else {
            whose
        },
    )

    companion object {
        const val CLEAR = "C"
        const val BACK = "<"
        private const val RATE_DIGITS = 4
        private const val MOST_DIGITS = 8
        private const val PERCENT = 100
        private const val GIVEN = "s:given:"

        /** Opens a recorded operation for a change. Null when only its deletion makes sense. */
        fun of(halves: List<Tx>, books: Books): Entry? {
            val t = halves.firstOrNull() ?: return null
            val base = Entry(date = t.date, party = t.party, note = t.note, id = t.id)
            return when (t.type) {
                TxType.EXPENSE -> base.expense(halves, books)
                TxType.INCOME -> base.income(halves, books)
                TxType.REFUND -> base.refund(halves, books)
                TxType.TRANSFER -> base.transfer(t, books)
                else -> null
            }
        }

        private fun Entry.expense(halves: List<Tx>, books: Books): Entry? {
            val lines = halves.flatMap { t -> t.lines.map { t to it } }
            val parts = lines.filter { it.second.acc.isCategory }
            val category = parts.map { it.second.acc.id }.distinct().singleOrNull() ?: return null
            val paid = lines.singleOrNull { it.second.acc.isAccount }?.second
            val shared = parts.filter { it.first.book == books.family }.sumOf { it.second.value }
            val mine = parts.filter { it.first.book == books.mine }.sumOf { it.second.value }
            val currency = paid?.currency ?: Currency.BASE
            val total = paid?.let { -it.amount } ?: shared
            val payer = halves.find { it.book == books.family }?.payer.orEmpty()
            return copy(
                mode = Mode.EXPENSE,
                category = category,
                amount = typed(total, currency),
                own = if (shared > 0 && mine > 0) typed(part(total, mine, shared + mine), currency) else "",
                whose = if (shared == 0L) {
                    Whose.MINE
                } else if (mine == 0L) {
                    Whose.SHARED
                } else {
                    Whose.SPLIT
                },
                source = paid?.let { Source.From(it.acc.id) } ?: Source.Someone(payer),
                rate = paid?.let { rate(it.amount, it.value, currency) }.orEmpty(),
            )
        }

        private fun Entry.income(halves: List<Tx>, books: Books): Entry? {
            val lines = halves.flatMap { it.lines }
            val category = lines.singleOrNull { it.acc.isCategory }?.acc?.id ?: return null
            val got = lines.singleOrNull { it.acc.isAccount } ?: return null
            val promised = lines.find { it.acc == Acc.claim(Claim.PLEDGE, books.me) }?.value ?: 0
            return copy(
                mode = Mode.INCOME,
                category = category,
                amount = typed(got.amount, got.currency),
                source = Source.From(got.acc.id),
                rate = rate(got.amount, got.value, got.currency),
                // One that was recorded with no share keeps none, whatever the settings say now.
                sharePercent = part(PERCENT.toLong(), kotlin.math.abs(promised), got.value).toInt().takeIf { promised != 0L },
                sharing = promised != 0L,
            )
        }

        private fun Entry.refund(halves: List<Tx>, books: Books): Entry? {
            val lines = halves.flatMap { t -> t.lines.map { t.book to it } }
            val (book, of) = lines.singleOrNull { it.second.acc.isCategory } ?: return null
            val got = lines.singleOrNull { it.second.acc.isAccount }?.second ?: return null
            return copy(
                mode = Mode.INCOME,
                came = Came.REFUND,
                purchase = halves.first().settles,
                category = of.acc.id,
                whose = if (book == books.mine) Whose.MINE else Whose.SHARED,
                amount = typed(got.amount, got.currency),
                source = Source.From(got.acc.id),
                rate = rate(got.amount, got.value, got.currency),
            )
        }

        private fun Entry.transfer(t: Tx, books: Books): Entry? {
            if (t.pair != null || t.payer.isNotEmpty()) return repaid(books.operation(t.id), books)
            giver(t)?.let { return handed(t, it, books) }
            val from = t.lines.singleOrNull { it.amount < 0 } ?: return null
            val to = t.lines.singleOrNull { it.amount > 0 } ?: return null
            if (books.account(from.acc.id) == null || books.account(to.acc.id) == null) return null
            return copy(
                mode = Mode.TRANSFER,
                amount = typed(-from.amount, from.currency),
                received = if (from.currency == to.currency) "" else typed(to.amount, to.currency),
                source = Source.From(from.acc.id),
                target = to.acc.id,
                rate = rate(from.amount, from.value, from.currency),
            )
        }

        /** Who handed this money over; null when it is another operation. */
        internal fun giver(t: Tx): String? =
            t.takeIf { it.type == TxType.TRANSFER }?.lines?.find { it.acc.key.startsWith(GIVEN) }?.acc?.key?.removePrefix(GIVEN)

        private fun Entry.handed(t: Tx, giver: String, books: Books): Entry? {
            val got = t.lines.singleOrNull { it.acc.isAccount } ?: return null
            return copy(
                mode = Mode.INCOME,
                came = Came.HANDED,
                amount = typed(got.amount, got.currency),
                source = Source.From(got.acc.id),
                target = giver.takeIf { books.person(it) != null },
                rate = rate(got.amount, got.value, got.currency),
            )
        }

        // The family's debt paid from my card: one line of an account in each half.
        private fun Entry.repaid(halves: List<Tx>, books: Books): Entry? {
            val lines = halves.flatMap { it.lines }.filter { it.acc.isAccount }
            val from = lines.singleOrNull { it.amount < 0 }?.let { Source.From(it.acc.id) } ?: someone(halves, books) ?: return null
            val to = lines.singleOrNull { it.amount > 0 && books.account(it.acc.id) != null } ?: return null
            return copy(mode = Mode.TRANSFER, amount = typed(to.amount, to.currency), source = from, target = to.acc.id)
        }

        private fun someone(halves: List<Tx>, books: Books): Source? =
            halves.singleOrNull()?.payer?.takeIf { it != books.mine && books.person(it) != null }?.let { Source.Someone(it) }

        /** A sum as the keypad would have typed it. */
        fun typed(minor: Long, currency: Currency): String =
            BigDecimal(minor).movePointLeft(currency.digits).stripTrailingZeros().toPlainString().replace('.', ',')

        private fun part(whole: Long, some: Long, of: Long): Long =
            BigDecimal(whole).multiply(BigDecimal(some)).divide(BigDecimal(of), 0, RoundingMode.HALF_UP).toLong()

        private fun rate(amount: Long, value: Long, currency: Currency): String {
            if (currency == Currency.BASE || amount == 0L) return ""
            val units = BigDecimal(amount).movePointLeft(currency.digits)
            return BigDecimal(value).movePointLeft(Currency.BASE.digits).divide(units, RATE_DIGITS, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString().replace('.', ',')
        }
    }
}

private class NotYet(val missing: Missing) : Exception(missing.name)

private fun not(m: Missing): Nothing = throw NotYet(m)

/** Applies the accounting rules to what was typed. */
private class Planner(private val e: Entry, private val books: Books, private val rules: Rules, private val newId: () -> String) {
    private val facts = Facts(e.id ?: newId(), e.date, e.party.trim(), e.note.trim())

    fun expense(): Plan {
        val total = e.total(books) ?: not(Missing.AMOUNT)
        val category = e.category ?: not(Missing.CATEGORY)
        val payer = payer()
        val own = when (e.whose) {
            Whose.MINE -> total
            Whose.SHARED -> 0
            Whose.SPLIT -> Amounts.parse(e.own, e.currency(books)) ?: not(Missing.OWN_PART)
        }
        if (e.whose == Whose.SPLIT && own >= total) not(Missing.OWN_PART)
        if (payer is Payer.Other && own > 0) not(Missing.NOT_YOURS)
        val parts = listOf(Part(category, total - own, shared = true), Part(category, own, shared = false)).filter { it.amount > 0 }
        val rate = rate()
        val txs = rules.expense(facts, payer, parts, rate)
        val shared = rate.valueOf(total) - rate.valueOf(own)
        val effect = when {
            payer is Payer.Me && shared > 0 -> Effect.FamilyOwesMe(shared)
            payer is Payer.Other -> Effect.FamilyOwes(payer.person, shared)
            payer is Payer.Common && own > 0 -> Effect.IOwe(rate.valueOf(own))
            else -> Effect.None
        }
        return Plan.Ready(listOf(txs), effect)
    }

    private fun payer(): Payer = when (val s = e.source) {
        null -> not(Missing.SOURCE)
        is Source.Someone -> Payer.Other(s.person)
        is Source.From -> account(s.account).let { if (it.book == books.family) Payer.Common(it) else Payer.Me(it) }
    }

    fun income(): Plan {
        val amount = e.total(books) ?: not(Missing.AMOUNT)
        val s = e.source ?: not(Missing.SOURCE)
        // Someone's share arrives as common money: which account is the target.
        if (s is Source.Someone) {
            val to = hryvnias(e.target ?: not(Missing.TARGET))
            return Plan.Ready(listOf(rules.giftFromOther(facts, s.person, to, amount)), Effect.Gift)
        }
        val to = account((s as Source.From).account)
        val category = e.category ?: not(Missing.CATEGORY)
        if (to.book == books.family) return Plan.Ready(listOf(rules.commonIncome(facts, to, category, amount, rate())))
        val percent = if (e.sharing) e.share(books) else 0
        if (!e.sharing) nothingPassed()
        val txs = rules.income(facts, to, category, amount, percent, rate())
        val value = rate().valueOf(amount)
        val promised = txs.flatMap { it.lines }.find { it.acc == Acc.claim(Claim.PLEDGE, books.me) }?.value ?: 0
        val share = kotlin.math.abs(promised)
        return Plan.Ready(listOf(txs), if (share == 0L) Effect.None else Effect.Shared(share, value - share))
    }

    /** Money back is no income: the purchase costs less, and so does what the family owes for it. */
    fun refund(): Plan {
        val amount = e.total(books) ?: not(Missing.AMOUNT)
        val to = account((e.source as? Source.From ?: not(Missing.SOURCE)).account)
        val category = e.category ?: not(Missing.CATEGORY)
        nothingPassed()
        if (to.book == books.family || e.whose == Whose.MINE) {
            return Plan.Ready(listOf(rules.refund(facts, to, category, amount, rate(), e.purchase)))
        }
        if (to.currency != Currency.BASE) not(Missing.HRYVNIAS_ONLY)
        // When it is only being changed, what it took off the debt before comes back first.
        val back = Acc.claim(Claim.BACK, books.me)
        val before = books.operation(facts.id).filter { it.type == TxType.REFUND && it.book == books.family }
            .flatMap { it.lines }.filter { it.acc == back }.sumOf { it.value }
        val owed = books.claim(Claim.BACK, books.me) + before
        return Plan.Ready(listOf(rules.refundShared(facts, to, category, amount, owed, e.purchase)))
    }

    /** More on the account and nothing else: no income, no share, no debt paid. */
    fun handed(): Plan {
        val amount = e.total(books) ?: not(Missing.AMOUNT)
        val to = account((e.source as? Source.From ?: not(Missing.SOURCE)).account)
        nothingPassed()
        return Plan.Ready(listOf(rules.handed(facts, to, amount, e.target ?: Acc.SOMEONE, rate())))
    }

    // Its share went to the family by a transfer of its own, which would be left with nothing to pay.
    private fun nothingPassed() {
        val family = books.family ?: return
        if (e.id != null && books.operations(family).any { it.type == TxType.PLEDGE && it.settles == e.id }) not(Missing.SHARE_PASSED)
    }

    fun transfer(): Plan {
        val amount = e.total(books) ?: not(Missing.AMOUNT)
        val payer = e.source
        if (payer is Source.Someone && e.repays(books)) return repay(payer.person, account(e.target!!), amount)
        val from = account((payer as? Source.From ?: not(Missing.SOURCE)).account)
        val to = account(e.target ?: not(Missing.TARGET))
        if (from.id == to.id) not(Missing.SAME_ACCOUNT)
        if (e.repays(books)) return repay(from, to, amount)
        if (from.book != to.book) {
            if (from.currency != Currency.BASE || to.currency != Currency.BASE) not(Missing.HRYVNIAS_ONLY)
            return if (from.book == books.family) back(from, to, amount) else intoCommon(from, to, amount)
        }
        if (from.currency == to.currency) {
            val value = if (from.currency == Currency.BASE) null else rate().valueOf(amount)
            return Plan.Ready(listOf(rules.transfer(facts, from, to, amount, amount, value)))
        }
        val received = Amounts.parse(e.received, to.currency) ?: not(Missing.RECEIVED)
        val value = if (from.currency == Currency.BASE || to.currency == Currency.BASE) null else rate().valueOf(amount)
        return Plan.Ready(listOf(rules.transfer(facts, from, to, amount, received, value)))
    }

    /** The interest is spending; the rest is no spending: the money goes and the debt goes with it. */
    private fun repay(from: AccountRef, loan: AccountRef, amount: Long): Plan {
        if (from.currency != loan.currency) not(Missing.LOAN_CURRENCY)
        val typed = Amounts.parse(e.interest, loan.currency) ?: 0
        val interest = minOf(typed, amount)
        val rest = amount - interest
        val mine = from.book == books.mine && loan.book == books.family
        if (from.book != loan.book && (!mine || from.currency != Currency.BASE)) not(Missing.OTHER_LOAN)
        val value = if (from.currency == Currency.BASE) null else rate()
        val body = when {
            rest == 0L -> null
            mine -> rules.repayShared(facts, from, loan, rest)
            else -> rules.transfer(facts, from, loan, rest, rest, value?.valueOf(rest))
        }
        val cost = if (interest == 0L) {
            null
        } else {
            val payer = if (from.book == books.family) Payer.Common(from) else Payer.Me(from)
            cost(payer, interest, loan.book == books.family, value ?: Rate.BASE)
        }
        return Plan.Ready(listOfNotNull(body, cost), if (mine) Effect.FamilyOwesMe(amount) else Effect.None)
    }

    /** Someone whose accounts are not here pays off the family's loan: the family owes it all to them. */
    private fun repay(person: String, loan: AccountRef, amount: Long): Plan {
        if (loan.book != books.family) not(Missing.OTHER_LOAN)
        if (loan.currency != Currency.BASE) not(Missing.LOAN_CURRENCY)
        val interest = minOf(Amounts.parse(e.interest, loan.currency) ?: 0, amount)
        val body = if (interest == amount) null else rules.repayByOther(facts, person, loan, amount - interest)
        val cost = if (interest == 0L) null else cost(Payer.Other(person), interest, true, Rate.BASE)
        return Plan.Ready(listOfNotNull(body, cost), Effect.FamilyOwes(person, amount))
    }

    private fun cost(payer: Payer, interest: Long, shared: Boolean, rate: Rate): List<Tx> {
        val category = e.category ?: Loans.category(books) ?: not(Missing.CATEGORY)
        return rules.expense(facts.copy(id = facts.id + Loans.INTEREST), payer, listOf(Part(category, interest, shared)), rate)
    }

    // The family gives me back what I paid for it. More than that stays its
    // money: it passes through my card, or a purchase is not recorded yet.
    private fun back(from: AccountRef, to: AccountRef, amount: Long): Plan {
        val back = Acc.claim(Claim.BACK, books.me)
        // When it is only being changed, what it settled before is owed again.
        val before = books.operation(facts.id).filter { it.book == books.family }.flatMap { it.lines }.filter { it.acc == back }
        val owed = maxOf(books.claim(Claim.BACK, books.me) + before.sumOf { it.value }, 0)
        val settled = minOf(amount, owed)
        val effect = if (settled == amount) Effect.Settles(Claim.BACK, amount) else Effect.HandedOver(settled, amount - settled)
        return Plan.Ready(listOf(rules.handOver(facts, from, to, amount, owed)), effect)
    }

    // What I promised goes first, oldest income first, then what I hold of
    // the family's money, or the other way round when that was said. Only
    // what is beyond both is a gift.
    private fun intoCommon(from: AccountRef, to: AccountRef, amount: Long): Plan {
        val made = ArrayList<List<Tx>>()
        fun next() = if (made.isEmpty()) facts else facts.copy(id = newId())
        var rest = amount
        var returned = 0L

        fun giveBack() {
            val held = e.held(books)
            returned = minOf(rest, held)
            if (returned > 0) made += rules.giveBack(next(), from, to, returned, held)
            rest -= returned
        }
        if (e.returnsFirst(books)) giveBack()
        val (shares, left) = Settling.passOn(books, rules, next(), from, to, rest, newId)
        val share = rest - left
        made += shares
        rest = left
        if (returned == 0L) giveBack()
        if (rest > 0) made += rules.gift(next(), from, to, rest)
        val effect = when {
            returned > 0 -> Effect.Returned(returned, share)
            share > 0 -> Effect.Settles(Claim.PLEDGE, share)
            else -> Effect.Gift
        }
        return Plan.Ready(made, effect)
    }

    private fun account(id: String): AccountRef = books.account(id)?.ref ?: not(Missing.SOURCE)
    private fun hryvnias(id: String) = account(id).also { if (it.currency != Currency.BASE) not(Missing.HRYVNIAS_ONLY) }

    private fun rate(): Rate {
        val c = e.currency(books)
        if (c == Currency.BASE) return Rate.BASE
        return Rate(c, Keypad.number(e.rate)?.takeIf { it.signum() > 0 } ?: not(Missing.RATE))
    }
}
