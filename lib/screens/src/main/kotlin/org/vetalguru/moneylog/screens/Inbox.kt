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
    data class Recorded(
        val operation: OperationRow,
        /** Nothing else comes near: many of these can be joined with one tap. */
        val sure: Boolean = false,
        /** The same transfer in the other account's statement, which waits too. */
        val other: BankLine? = null,
    ) : Guess

    /** Several operations look the same, or the sum is close but not equal: the person tells which. */
    data class Similar(val operations: List<OperationRow>) : Guess

    /**
     * Money between two accounts of one's own. [other] is the same transfer in
     * the other account's statement. Not [sure] when the account was only chosen from several.
     */
    data class Transfer(val entry: Entry, val other: BankLine?, val sure: Boolean = true) : Guess

    /** A new one, filled in from the last purchase at this place or from the kind of shop. */
    data class New(
        val entry: Entry,
        val known: Boolean,
        /** What was bought there before was always of this category and borne by the same. */
        val always: Boolean = false,
    ) : Guess
}

data class InboxItem(val line: BankLine, val date: String, val guess: Guess)

/**
 * What the bank knows and the books do not. A guess only fills in the
 * form: nothing is recorded, joined or thrown away until the person says so.
 */
class Inbox(private val books: Books, private val zone: ZoneId = ZoneId.systemDefault(), jars: List<JarLink> = emptyList()) {
    private val jars = Jars(books, jars)
    private val waiting = books.bank.filter { waits(it) }

    private val payments = Payments(books)
    private val coming by lazy { payments.next }
    private val matches by lazy { Matches(books, waiting.filter { operation(it) == null }) { LocalDate.parse(day(it)) } }
    private val transfers by lazy { transfers() }

    /**
     * Newest first, or as it happened with [oldestFirst]: then an income is
     * there before its share is passed on, and a family purchase before the
     * money for it. A transfer that stands in two statements is one item.
     */
    fun items(oldestFirst: Boolean = false): List<InboxItem> {
        val shown = HashSet<String>()
        val all = waiting.mapNotNull { l ->
            if (l.id in shown) return@mapNotNull null
            val g = guess(l)
            shown += l.id
            g.other()?.let { shown += it.id }
            InboxItem(l, day(l), g.on(l))
        }
        return if (oldestFirst) all.asReversed().sortedBy { it.line.at } else afterPurchases(all)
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

    private fun Guess.other(): BankLine? = when (this) {
        is Guess.Recorded -> other
        is Guess.Transfer -> other
        else -> null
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
        val m = matches.of(l) ?: return matches.among(l).ifEmpty { null }?.let { all -> Guess.Similar(all.map(::row)) }
        val other = waiting.find { it.id != l.id && it.account != l.account && matches.of(it)?.tx?.id == m.tx.id }
        return Guess.Recorded(row(m.tx), m.sure && other?.let { matches.of(it)!!.sure } != false, other)
    }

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

    private fun row(t: Tx) = Operations.row(books, books.operation(t.id), Scope.ALL)

    // --- Between one's own accounts --------------------------------------

    private fun transfer(l: BankLine): Guess? {
        val base = Entry(date = day(l), mode = Mode.TRANSFER, amount = sum(l), note = "")
        val here = books.account(l.account) ?: return null
        val other = transfers[l.id]
        if (other != null) {
            val (from, to) = if (l.amount < 0) l to other else other to l
            return Guess.Transfer(base.copy(source = Source.From(from.account), target = to.account), other)
        }
        jars.account(l)?.let { jar ->
            val (from, to) = if (l.amount < 0) here to jar else jar to here
            return Guess.Transfer(base.copy(source = Source.From(from.id), target = to.id), null)
        }
        if (l.mcc !in CASH_MACHINES || l.amount > 0) return null
        val cash = Catalog.accounts(books).filter { it.type == AccountType.CASH && it.currency == here.currency }
        val near = cash.filter { it.book == here.book }
        val target = near.firstOrNull() ?: cash.firstOrNull() ?: return null
        return Guess.Transfer(base.copy(source = Source.From(l.account), target = target.id), null, sure = near.size == 1)
    }

    /** Two waiting lines that are the sides of one transfer, each way. The closest in time go together, and each line once. */
    private fun transfers(): Map<String, BankLine> {
        val free = waiting.filter {
            jars.account(it) == null && operation(it) == null && matches.of(it) == null && matches.among(it).isEmpty()
        }
        val came = free.filter { it.amount > 0 }.groupBy { it.amount }
        val out = HashMap<String, BankLine>()
        free.filter { it.amount < 0 }.flatMap { a -> came[-a.amount].orEmpty().map { a to it } }
            .filter { (a, b) -> a.account != b.account && Matches.sameTime(a, b) { LocalDate.parse(day(it)) } }
            .filter { (a, b) -> books.account(a.account)?.currency == books.account(b.account)?.currency }
            .sortedBy { (a, b) -> abs(a.at - b.at) }
            .forEach { (a, b) ->
                if (a.id !in out && b.id !in out) {
                    out[a.id] = b
                    out[b.id] = a
                }
            }
        return out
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
                -(Matches.moved(t, l.account) ?: 0) >= l.amount
        }
        return there.find { Matches.moved(it, l.account) == -l.amount } ?: there.firstOrNull()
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
            val always = !income && before.second != Whose.SPLIT && lasting(l.description, before)
            return Guess.New(base.copy(category = before.first, whose = whose), known = true, always)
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

    /** The last few purchases there were all the same. */
    private fun lasting(description: String, like: Pair<String, Whose?>): Boolean {
        val place = place(description)
        return books.operations.asSequence().filter { it.type == TxType.EXPENSE && place(it.party) == place }.distinctBy { it.id }.take(FEW)
            .all { category(it) == like.first && row(it).whose == like.second }
    }

    private fun category(t: Tx): String? = books.operation(t.id).flatMap { it.lines }.find { it.acc.isCategory }?.acc?.id

    private fun sum(l: BankLine) = Entry.typed(abs(l.amount), books.account(l.account)?.currency ?: Currency.BASE)

    companion object {
        // The same shop has a number behind its name in every branch.
        internal fun place(s: String) =
            s.lowercase().filter { it.isLetter() || it == ' ' }.split(' ').filter { it.isNotEmpty() }.joinToString(" ")

        private const val PARTY = 200
        private const val FEW = 3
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
