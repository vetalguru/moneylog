package org.vetalguru.moneylog.screens

import java.time.LocalDate
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.client.Every
import org.vetalguru.moneylog.client.Planned
import org.vetalguru.moneylog.client.PlannedBody
import org.vetalguru.moneylog.core.Currency

/** One day on which a planned payment comes. */
data class Payment(val planned: Planned, val date: LocalDate) {
    /** The operation it becomes: the same on every device, so two that pay it make one. */
    val operation: String get() = "p-${planned.id}-${date.toString().replace("-", "")}"

    fun isDue(today: LocalDate) = date <= today

    /** The day its reminder comes. */
    val remindOn: LocalDate get() = date.minusDays(planned.body.remind.toLong())
}

/** Operations to come: rent, a subscription, a salary. */
class Payments(private val books: Books) {
    /** The nearest day of each that is neither paid nor skipped, soonest first. */
    val next: List<Payment> by lazy { books.planned.mapNotNull { p -> days(p).firstOrNull() }.sortedBy { it.date } }

    fun due(today: LocalDate): List<Payment> = next.filter { it.isDue(today) }

    /** All that come up to and including [until], soonest first. */
    fun until(until: LocalDate): List<Payment> = books.planned.flatMap { p -> days(p).takeWhile { it.date <= until } }.sortedBy { it.date }

    private fun days(p: Planned): Sequence<Payment> {
        val first = LocalDate.parse(p.body.first)
        val done = p.body.done?.let(LocalDate::parse)
        val all = generateSequence(0L) { if (p.body.every == Every.ONCE) null else it + 1 }.map { n ->
            // Counted from the first one: the 31st comes back after a short month.
            Payment(p, first.plusMonths(n * p.body.every.months).plusDays(n * p.body.every.days))
        }
        val last = p.body.last?.let(LocalDate::parse)
        return all.takeWhile {
            last == null || it.date <= last
        }.dropWhile { done != null && it.date <= done }.filter { books.operation(it.operation).isEmpty() }
    }

    /** The payment as the entry screen would have it typed. */
    fun entry(x: Payment): Entry = entry(x.planned.body).copy(date = x.date.toString(), id = x.operation)

    /** The template itself, to be changed. */
    fun template(p: Planned): Entry = entry(p.body).copy(date = (days(p).firstOrNull()?.date ?: p.body.first).toString())

    private fun entry(b: PlannedBody): Entry {
        val source = b.person?.let { Source.Someone(it) } ?: b.source?.let { Source.From(it) }
        val currency = (source as? Source.From)?.let { books.account(it.account) }?.currency ?: Currency.BASE
        return Entry(
            date = b.first,
            mode = Mode.entries.find { it.word == b.mode } ?: Mode.EXPENSE,
            amount = Entry.typed(b.amount, currency),
            own = if (b.own > 0) Entry.typed(b.own, currency) else "",
            category = b.category,
            whose = Whose.entries.find { it.word == b.whose } ?: Whose.MINE,
            source = source,
            target = b.target,
            party = b.party,
            note = b.note,
            rate = Accounts.lastRate(books, currency),
            every = b.every,
        )
    }

    /** What is kept of an entry that has all it needs. */
    fun body(e: Entry, done: String? = null, last: String? = null, remind: Int = 0) = PlannedBody(
        first = e.date,
        every = e.every,
        done = done,
        last = last,
        remind = remind,
        mode = e.mode.word,
        amount = e.total(books)!!,
        own = if (e.whose == Whose.SPLIT) org.vetalguru.moneylog.core.Amounts.parse(e.own, e.currency(books)) ?: 0 else 0,
        source = (e.source as? Source.From)?.account,
        person = (e.source as? Source.Someone)?.person,
        target = e.target,
        category = e.category,
        whose = e.whose.word.takeIf { e.mode == Mode.EXPENSE },
        party = e.party,
        note = e.note,
    )
}

private val Enum<*>.word get() = name.lowercase()
