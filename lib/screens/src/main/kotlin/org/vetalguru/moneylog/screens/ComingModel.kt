package org.vetalguru.moneylog.screens

import java.time.LocalDate
import kotlin.math.abs
import org.vetalguru.moneylog.client.Every
import org.vetalguru.moneylog.client.Planned
import org.vetalguru.moneylog.client.Store
import org.vetalguru.moneylog.core.Currency

/** What is to come: planned payments, whether the money lasts, and a year ahead. */
class ComingModel(
    private val store: Store,
    private val prefs: Prefs,
    private val today: () -> LocalDate,
    private val plan: (Entry) -> Plan,
    /** The same, for looking ahead only. */
    private val ahead: (Entry) -> Plan = plan,
) {
    val payments: Payments get() = Payments(store.books)

    /** Payments that wait for a word. */
    val due: List<Payment> get() = payments.due(today())

    /** Payments to remind of today: those whose day to remind has come and that were not put off. */
    val reminders: List<Payment>
        get() {
            val day = today()
            return payments.next.filter { it.remindOn <= day && (putOff[it.operation] ?: "") <= day.toString() }
        }

    /** Reminds of it tomorrow and not before. Only here: another device asks for itself. */
    fun later(x: Payment) {
        val waiting = payments.next.map { it.operation }.toSet()
        val next = putOff.filterKeys { it in waiting } + (x.operation to today().plusDays(1).toString())
        prefs[LATER] = next.entries.joinToString(";") { "${it.key}:${it.value}" }
    }

    private val putOff: Map<String, String>
        get() = prefs[LATER].orEmpty().split(';').mapNotNull { x -> x.split(':').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()

    /** A reminder shows the sum. A locked phone can be seen by others, so not unless asked for. */
    var sumInReminder: Boolean
        get() = prefs[SUM] != null
        set(value) {
            prefs[SUM] = if (value) "1" else null
        }

    fun title(x: Payment, w: Words): String {
        val b = x.planned.body
        return b.party.ifEmpty {
            b.category?.let { Catalog.name(store.books, it) } ?: b.target?.let(store.books::account)?.name ?: w.transfer
        }
    }

    /** The payment on the entry screen: its planned sum, day and account, each to be changed before it is recorded. */
    fun entry(x: Payment): Entry = payments.entry(x).copy(date = minOf(x.date, today()).toString(), fresh = true)

    /**
     * Records what was really paid; the plan stays as it was. Returns how
     * to take it back, or null when something has to be typed first, such
     * as the rate of a currency.
     */
    fun pay(x: Payment, e: Entry = entry(x)): (() -> Unit)? {
        val ready = plan(e) as? Plan.Ready ?: return null
        store.saveAll(ready.operations)
        return { ready.operations.map { it.first().id }.forEach(store::delete) }
    }

    /** The sum of [e] when it is not the planned one and could become it. */
    fun otherSum(x: Payment, e: Entry): Long? {
        val b = x.planned.body
        if (b.every == Every.ONCE || e.mode.name.lowercase() != b.mode || e.whose == Whose.SPLIT) return null
        val currency = b.source?.let(store.books::account)?.currency ?: Currency.BASE
        return e.total(store.books)?.takeIf { it != b.amount && e.currency(store.books) == currency }
    }

    /** From now on it costs [sum]. Returns how to take it back. */
    fun plan(x: Payment, sum: Long): () -> Unit {
        store.save(x.planned.copy(body = x.planned.body.copy(amount = sum)))
        return { store.save(x.planned) }
    }

    /**
     * Operations that may be this payment, recorded already, such as from a
     * bank's statement, even for another sum. The likeliest first.
     */
    fun recorded(x: Payment): List<OperationRow> {
        val books = store.books
        val b = x.planned.body
        val account = b.source ?: return emptyList()
        return Operations.rows(books).filter { r ->
            val e = Entry.of(books.operation(r.id), books)
            !r.id.startsWith(PLANNED) && e != null && e.mode.name.lowercase() == b.mode && (e.source as? Source.From)?.account == account &&
                abs(LocalDate.parse(r.date).toEpochDay() - x.date.toEpochDay()) <= DAYS &&
                (
                    near(r.amount, b.amount) || (b.target != null && e.target == b.target) ||
                        (b.party.isNotEmpty() && r.title.equals(b.party, ignoreCase = true))
                    )
        }.sortedBy { abs(it.amount - b.amount) }.take(MOST)
    }

    /** It does not happen this time. Returns how to take it back. */
    fun skip(x: Payment): () -> Unit {
        val p = x.planned
        store.save(p.copy(body = p.body.copy(done = x.date.toString())))
        return { store.save(p) }
    }

    /** Changes what is to come; what was recorded stays. False when something is missing. */
    fun replan(p: Planned, e: Entry): Boolean {
        if (plan(e) !is Plan.Ready) return false
        store.save(p.copy(body = payments.body(e, last = p.body.last?.takeIf { it >= e.date }, remind = p.body.remind)))
        return true
    }

    /** Nothing comes after [day]; null for no end. */
    fun until(p: Planned, day: String?) = store.save(p.copy(body = p.body.copy(last = day)))

    /** Reminds so many days before it. */
    fun remind(p: Planned, days: Int) = store.save(p.copy(body = p.body.copy(remind = days)))

    /** Plans what a deposit or bonds bring, and the money's way back. Returns how to take it back. */
    fun plan(i: Interest): () -> Unit {
        val made = i.plans(store.books, today()).map { Planned(store.newOperationId(), it) }
        made.forEach(store::save)
        return { made.forEach(store::delete) }
    }

    fun forecast(shared: Boolean) = Forecast(store.books, shared, today(), ahead)

    /** A year ahead. [less]: what if so much less went to a category each month. */
    fun outlook(shared: Boolean, less: Map<String, Long> = emptyMap()) = Outlook(store.books, shared, today(), ahead, less)

    /** What was, for the charts. */
    fun charts(shared: Boolean, yearsBack: Int = 0) = Charts(store.books, shared, today(), yearsBack)

    fun year(shared: Boolean, year: Int) = YearPlan(store.books, shared, year, today(), ahead)

    companion object {
        private const val LATER = "reminders_later"
        private const val SUM = "reminders_sum"
        private const val MOST = 3

        /** How far from its day a payment is still looked for. */
        internal const val DAYS = 5L

        /** What the operation of a planned payment is called. */
        internal const val PLANNED = "p-"

        /** Bills differ from month to month, but not by half. */
        internal fun near(a: Long, b: Long) = abs(a - b) * 100 <= abs(b) * PER_CENT

        private const val PER_CENT = 35
    }
}
