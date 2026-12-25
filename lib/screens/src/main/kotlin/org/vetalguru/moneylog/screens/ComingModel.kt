package org.vetalguru.moneylog.screens

import java.time.LocalDate
import org.vetalguru.moneylog.client.Planned
import org.vetalguru.moneylog.client.Store

/** What is to come: planned payments, whether the money lasts, and a year ahead. */
class ComingModel(private val store: Store, private val today: () -> LocalDate, private val plan: (Entry) -> Plan) {
    val payments: Payments get() = Payments(store.books)

    /** Payments that wait for a word. */
    val due: List<Payment> get() = payments.due(today())

    fun title(x: Payment, w: Words): String {
        val b = x.planned.body
        return b.party.ifEmpty {
            b.category?.let { Catalog.name(store.books, it) } ?: b.target?.let(store.books::account)?.name ?: w.transfer
        }
    }

    /** The payment on the entry screen, to be changed before it is recorded. */
    fun entry(x: Payment): Entry = payments.entry(x).copy(date = minOf(x.date, today()).toString())

    /**
     * Records the payment as it was planned, on its own day or today if
     * that is sooner. Returns how to take it back, or null when something
     * has to be typed first, such as the rate of a currency.
     */
    fun pay(x: Payment): (() -> Unit)? {
        val ready = plan(entry(x)) as? Plan.Ready ?: return null
        store.saveAll(ready.operations)
        return { store.delete(x.operation) }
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
        store.save(p.copy(body = payments.body(e, last = p.body.last?.takeIf { it >= e.date })))
        return true
    }

    /** Nothing comes after [day]; null for no end. */
    fun until(p: Planned, day: String?) = store.save(p.copy(body = p.body.copy(last = day)))

    /** Plans what a deposit or bonds bring, and the money's way back. Returns how to take it back. */
    fun plan(i: Interest): () -> Unit {
        val made = i.plans(store.books, today()).map { Planned(store.newOperationId(), it) }
        made.forEach(store::save)
        return { made.forEach(store::delete) }
    }

    fun forecast(shared: Boolean) = Forecast(store.books, shared, today(), plan)

    /** What was, for the charts. */
    fun charts(shared: Boolean) = Charts(store.books, shared, today())

    fun year(shared: Boolean, year: Int) = YearPlan(store.books, shared, year, today(), plan)
}
