package org.vetalguru.moneylog.screens

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.client.BankLine
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Tx
import org.vetalguru.moneylog.core.TxType

/** What a line of a bank's statement most likely is. */
sealed interface Guess {
    /** It is recorded already. One tap joins the two, and the bank's sum goes into the operation if they differ. */
    data class Recorded(val operation: OperationRow) : Guess

    /** Several operations look the same, or the sum is close but not equal: the person tells which. */
    data class Similar(val operations: List<OperationRow>) : Guess

    /** Money between two accounts of one's own. [other] is the same transfer in the other account's statement. */
    data class Transfer(val entry: Entry, val other: BankLine?) : Guess

    /** A new one, filled in from the last purchase at this place or from the kind of shop. */
    data class New(val entry: Entry, val known: Boolean) : Guess
}

data class InboxItem(val line: BankLine, val date: String, val guess: Guess)

/**
 * What the bank knows and the books do not. A guess only fills in the
 * form: nothing is recorded, joined or thrown away until the person says so.
 */
class Inbox(private val books: Books, private val zone: ZoneId = ZoneId.systemDefault()) {
    private val waiting = books.bank.filter { waits(it) }

    // One operation moves an account once, so one line of its statement is enough for it.
    private val taken = books.bank.mapNotNull { l -> l.tx?.let { it to l.account } }.toSet()
    private val payments = Payments(books)
    private val coming by lazy { payments.next }
    private val byDay = books.operations.groupBy { it.date }

    /** Newest first. A transfer that stands in two statements is one item. */
    fun items(): List<InboxItem> {
        val shown = HashSet<String>()
        val all = waiting.mapNotNull { l ->
            if (l.id in shown) return@mapNotNull null
            val g = guess(l)
            shown += l.id
            (g as? Guess.Transfer)?.other?.let { shown += it.id }
            InboxItem(l, day(l), g.on(l))
        }
        return afterPurchases(all)
    }

    // Money that a shop gave back stands under its purchase: once that is recorded, it is known whose it was.
    private fun afterPurchases(items: List<InboxItem>): List<InboxItem> {
        val out = items.toMutableList()
        for (r in items.filter { (it.guess as? Guess.New)?.entry?.refund == true }) {
            val at = out.indexOf(r)
            val of = (at + 1 until out.size).firstOrNull { isFor(r.line, out[it].line) } ?: continue
            out.add(of, out.removeAt(at))
        }
        return out
    }

    private fun isFor(back: BankLine, purchase: BankLine): Boolean {
        val shop = place(Refunds.shop(back.description))
        val fits = purchase.account == back.account && -purchase.amount >= back.amount
        return fits && shop.isNotEmpty() && place(purchase.description) == shop
    }

    private fun Guess.on(l: BankLine): Guess = when (this) {
        is Guess.New -> copy(entry = entry.copy(lines = listOf(l.id)))
        is Guess.Transfer -> copy(entry = entry.copy(lines = listOfNotNull(l.id, other?.id)))
        else -> this
    }

    val count: Int get() = waiting.size

    private fun waits(l: BankLine) = !l.skip && books.account(l.account) != null && (operation(l)?.let { differs(l, it) } ?: true)

    /** What the line was recorded as, unless that was deleted. */
    private fun operation(l: BankLine): OperationRow? =
        l.tx?.let(books::operation)?.takeIf { it.isNotEmpty() }?.let { Operations.row(books, it, Scope.ALL) }

    // A held payment was settled for another sum, or the operation was changed by hand.
    private fun differs(l: BankLine, r: OperationRow) =
        r.type == TxType.EXPENSE && r.whose != Whose.SPLIT && r.amount != abs(l.amount) && r.someone.isEmpty()

    fun day(l: BankLine): String = Instant.ofEpochMilli(l.at).atZone(zone).toLocalDate().toString()

    private fun guess(l: BankLine): Guess = operation(l)?.let { Guess.Recorded(it) } ?: recorded(l) ?: planned(l) ?: transfer(l) ?: new(l)

    // --- Recorded already ------------------------------------------------

    private fun recorded(l: BankLine): Guess? {
        val d = LocalDate.parse(day(l))
        val near = (-DAYS..DAYS).asSequence()
            .flatMap { byDay[d.plusDays(it).toString()].orEmpty() }
            .filter { (it.id to l.account) !in taken }
            .mapNotNull { t -> moved(t, l.account)?.let { t to it } }
            .filter { (t, sum) ->
                sum > 0 == l.amount > 0 && (abs(sum - l.amount) <= slack(l) || (paid(t) && ComingModel.near(sum, l.amount)))
            }
            .toList()
        val exact = near.filter { it.second == l.amount }
        if (exact.size == 1) return Guess.Recorded(row(exact[0].first))
        val list = exact.ifEmpty { near }
        return if (list.isEmpty()) null else Guess.Similar(list.sortedBy { distance(it.first, l) }.take(MOST).map { row(it.first) })
    }

    // Confirmed by hand on a reminder, perhaps not to the kopeck.
    private fun paid(t: Tx) = t.id.startsWith(ComingModel.PLANNED)

    /** The bank brought a planned payment before it was confirmed: recording the line pays it. */
    private fun planned(l: BankLine): Guess? {
        val d = LocalDate.parse(day(l)).toEpochDay()
        val x = coming.filter { x ->
            val b = x.planned.body
            b.source == l.account && b.mode == (if (l.amount > 0) Mode.INCOME else Mode.EXPENSE).name.lowercase() && b.own == 0L &&
                abs(x.date.toEpochDay() - d) <= ComingModel.DAYS && ComingModel.near(l.amount, if (l.amount > 0) b.amount else -b.amount)
        }.minByOrNull { abs(it.planned.body.amount - abs(l.amount)) } ?: return null
        val e = payments.entry(x)
        return Guess.New(e.copy(date = day(l), amount = sum(l), party = e.party.ifEmpty { l.description.take(PARTY) }), known = true)
    }

    private fun moved(t: Tx, account: String): Long? =
        t.lines.filter { it.acc.isAccount && it.acc.id == account }.sumOf { it.amount }.takeIf { it != 0L }

    private fun distance(t: Tx, l: BankLine) = abs(LocalDate.parse(t.date).toEpochDay() - LocalDate.parse(day(l)).toEpochDay())

    // People round what they type: 450 for 449,80.
    private fun slack(l: BankLine) = maxOf(ROUNDED, abs(l.amount) / PER_CENT)

    private fun row(t: Tx) = Operations.row(books, books.operation(t.id), Scope.ALL)

    // --- Between one's own accounts --------------------------------------

    private fun transfer(l: BankLine): Guess? {
        val base = Entry(date = day(l), mode = Mode.TRANSFER, amount = sum(l), note = "")
        val here = books.account(l.account) ?: return null
        val other = waiting.find {
            it.account != l.account && it.amount == -l.amount && sameTime(it, l) &&
                books.account(it.account)?.currency == here.currency
        }
        if (other != null) {
            val (from, to) = if (l.amount < 0) l to other else other to l
            return Guess.Transfer(base.copy(source = Source.From(from.account), target = to.account), other)
        }
        if (l.mcc !in CASH_MACHINES || l.amount > 0) return null
        val cash = Catalog.accounts(books).filter { it.type == AccountType.CASH && it.currency == here.currency }
        val target = cash.firstOrNull { it.book == here.book } ?: cash.firstOrNull() ?: return null
        return Guess.Transfer(base.copy(source = Source.From(l.account), target = target.id), null)
    }

    private fun sameTime(a: BankLine, b: BankLine): Boolean {
        val dayAlone = a.isDayAlone || b.isDayAlone
        return if (dayAlone) day(a) == day(b) else abs(a.at - b.at) <= SAME_TIME
    }

    // --- New -------------------------------------------------------------

    /** Filled in as a new operation, whatever it looks like. */
    fun fresh(l: BankLine): Entry = (new(l).on(l) as Guess.New).entry

    private fun new(l: BankLine): Guess = handed(l) ?: refund(l) ?: earnedOrSpent(l)

    /** Money under this name was no income the last time it came. */
    private fun handed(l: BankLine): Guess? {
        val name = place(l.description).takeIf { l.amount > 0 && it.isNotEmpty() } ?: return null
        val before = books.operations.find { t ->
            place(t.party) == name && (t.type == TxType.INCOME || t.type == TxType.REFUND || Entry.giver(t) != null)
        } ?: return null
        val e = Entry.of(books.operation(before.id), books)?.takeIf { it.handed } ?: return null
        val currency = books.account(l.account)!!.currency
        val rate = if (currency == Currency.BASE) "" else Accounts.lastRate(books, currency)
        val next = Entry(day(l), Mode.INCOME, sum(l), came = Came.HANDED, target = e.target, source = Source.From(l.account))
        return Guess.New(next.copy(party = l.description.take(PARTY), rate = rate), known = true)
    }

    /**
     * The bank calls it a cancellation, or it came from a shop where money
     * was only ever spent: a purchase got cheaper, nothing was earned.
     */
    private fun refund(l: BankLine): Guess? {
        if (l.amount <= 0 || Refunds.isTransfer(l.mcc)) return null
        val shop = Refunds.shop(l.description)
        val said = shop != l.description
        val before = last(shop, TxType.EXPENSE)
        if (!said && (before == null || !Refunds.isShop(l.mcc) || last(shop, TxType.INCOME) != null)) return null
        val purchase = purchase(l, shop)
        val row = purchase?.let(::row)
        val whose = if (row != null) row.whose else before?.second
        val shared = books.account(l.account)?.book == books.family
        val base = Entry(
            date = day(l),
            mode = Mode.INCOME,
            came = Came.REFUND,
            purchase = purchase?.id,
            amount = sum(l),
            source = Source.From(l.account),
            party = shop.take(PARTY),
            rate = books.account(l.account)!!.currency.let { if (it == Currency.BASE) "" else Accounts.lastRate(books, it) },
            whose = whose?.takeIf { it != Whose.SPLIT } ?: if (shared) Whose.SHARED else Whose.MINE,
        )
        // Of a split receipt only the person knows which part came back.
        if (whose == Whose.SPLIT) return Guess.New(base, known = false)
        val category = purchase?.let(::category) ?: before?.first
            ?: byShop(l.mcc)?.takeIf { id -> Catalog.categories(books, income = false).any { it.id == id } }
        return Guess.New(base.copy(category = category), known = before != null)
    }

    /** What the money came back for: the last purchase there that cost as much, or else more. */
    private fun purchase(l: BankLine, shop: String): Tx? {
        val name = place(shop).ifEmpty { return null }
        val until = day(l)
        val since = LocalDate.parse(until).minusDays(REFUND_DAYS).toString()
        val there = books.operations.filter { t ->
            t.type == TxType.EXPENSE && t.date in since..until && place(t.party) == name &&
                -(moved(t, l.account) ?: 0) >= l.amount
        }
        return there.find { moved(it, l.account) == -l.amount } ?: there.firstOrNull()
    }

    private fun earnedOrSpent(l: BankLine): Guess {
        val account = books.account(l.account)!!
        val income = l.amount > 0
        val base = Entry(
            date = day(l),
            mode = if (income) Mode.INCOME else Mode.EXPENSE,
            amount = sum(l),
            source = Source.From(l.account),
            party = l.description.take(PARTY),
            rate = if (account.currency == Currency.BASE) "" else Accounts.lastRate(books, account.currency),
            whose = if (account.book == books.family) Whose.SHARED else Whose.MINE,
        )
        val before = last(l.description, if (income) TxType.INCOME else TxType.EXPENSE)
        if (before != null) {
            val whose = before.second?.takeIf { it != Whose.SPLIT } ?: base.whose
            return Guess.New(base.copy(category = before.first, whose = whose), known = true)
        }
        val category = if (income) null else byShop(l.mcc)?.takeIf { id -> Catalog.categories(books, income = false).any { it.id == id } }
        return Guess.New(base.copy(category = category), known = false)
    }

    /** The category and the bearer of the last operation at the same place. */
    private fun last(description: String, type: TxType): Pair<String, Whose?>? {
        val place = place(description)
        if (place.isEmpty()) return null
        val t = books.operations.find { it.type == type && place(it.party) == place } ?: return null
        return (category(t) ?: return null) to row(t).whose
    }

    private fun category(t: Tx): String? = books.operation(t.id).flatMap { it.lines }.find { it.acc.isCategory }?.acc?.id

    // The same shop has a number behind its name in every branch.
    private fun place(s: String) =
        s.lowercase().filter { it.isLetter() || it == ' ' }.split(' ').filter { it.isNotEmpty() }.joinToString(" ")

    private fun sum(l: BankLine) = Entry.typed(abs(l.amount), books.account(l.account)?.currency ?: Currency.BASE)

    companion object {
        private const val DAYS = 3L
        private const val MOST = 4
        private const val ROUNDED = 100L
        private const val PER_CENT = 100
        private const val SAME_TIME = 15 * 60_000L
        private const val PARTY = 200
        private const val REFUND_DAYS = 180L
        private val CASH_MACHINES = setOf(6010, 6011)

        /** A starting category for a merchant category code (ISO 18245), where it is plain. */
        @Suppress("MagicNumber")
        fun byShop(mcc: Int): String? = when (mcc) {
            5411, 5412, 5422, 5441, 5451, 5462, 5499 -> "groceries"
            in 5811..5814 -> "cafe"
            4121, 5511, 5532, 5533, 5541, 5542, 5983, 7523, 7531, 7538, 7542 -> "car"
            5200, 5211, 5231, 5251, 5261, 5712, 5713, 5714, 5718, 5719, 5722 -> "home"
            5912, 5122, 5975, 5976, in 8011..8099 -> "health"
            4812, 4814, 4816, 4899, 4900 -> "bills"
            5611, 5621, 5631, 5651, 5655, 5661, 5681, 5691, 5699 -> "clothes"
            5641, 5945 -> "children"
            5947, 5992 -> "gifts"
            in 3000..3999, 4111, 4112, 4131, 4411, 4511, 4722, 7011, 7512 -> "travel"
            else -> null
        }
    }
}
