package org.vetalguru.moneylog.screens

import java.time.LocalDate
import java.time.YearMonth
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.client.Category
import org.vetalguru.moneylog.core.TxType

/** What a widget says without the app being opened. */
data class Glance(
    /** The main number with its word, such as `Можно 150 ₴ в день`. */
    val main: String,
    val below: String,
    /** The most frequent categories lately: a tap on one opens the entry with it. */
    val categories: List<Category>,
) {
    companion object {
        private const val SHOWN = 3
        private const val LATELY = 60L
        private const val WHOLE = 100L

        fun of(books: Books, w: Words, today: LocalDate): Glance {
            val month = YearMonth.from(today).toString()
            val b = Budget(books, false, month, today)
            val spent = w.spentIn(w.month(month, today), w.money(Operations.spent(books, Scope.MINE, month) / WHOLE * WHOLE))
            val perDay = b.perDay
            val main = when {
                b.lines.isEmpty() -> spent
                perDay != null -> w.canSpend(w.money(perDay / WHOLE * WHOLE))
                b.left >= 0 -> w.leftOver(w.money(b.left / WHOLE * WHOLE))
                else -> w.overspent(w.money(-b.left / WHOLE * WHOLE))
            }
            val due = Payments(books).due(today).size
            val below = listOf(
                if (due >
                    0
                ) {
                    w.due(due)
                } else {
                    ""
                },
                if (b.lines.isEmpty()) "" else spent,
            ).firstOrNull { it.isNotEmpty() }.orEmpty()
            return Glance(main, below, frequent(books, today))
        }

        private fun frequent(books: Books, today: LocalDate): List<Category> {
            val since = today.minusDays(LATELY).toString()
            val counts = books.operations.takeWhile { it.date >= since }.filter { it.type == TxType.EXPENSE }.distinctBy { it.id }
                .flatMap { t -> books.operation(t.id).flatMap { it.lines }.filter { it.acc.isCategory }.map { it.acc.id }.distinct() }
                .groupingBy { it }.eachCount()
            // With no habits yet, those that stand first on the entry screen.
            return Catalog.categories(books, income = false).sortedByDescending { counts[it.id] ?: 0 }.take(SHOWN)
        }
    }
}
