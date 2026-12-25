package org.vetalguru.moneylog.screens

import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Line
import org.vetalguru.moneylog.core.Tx
import org.vetalguru.moneylog.core.TxType

/** Whose money the list shows. */
enum class Scope { ALL, MINE, SHARED }

/** One operation as a line of the list: both halves together. */
data class OperationRow(
    val id: String,
    val date: String,
    val type: TxType,
    /** The place, or else the category. Empty when there is neither: the screen names the type. */
    val title: String,
    val category: String,
    val icon: String?,
    val whose: Whose?,
    /** The account it was paid from or came to; for a transfer the first of the two. */
    val account: String,
    val target: String,
    /** Who paid, when it is someone whose accounts are not here. */
    val someone: String,
    /** In the smallest units of [currency], above zero. */
    val amount: Long,
    val currency: Currency,
    /** Money came in. */
    val income: Boolean,
    val note: String,
)

object Operations {
    private val spending = setOf(TxType.EXPENSE, TxType.REFUND, TxType.ADJUSTMENT)

    /** Newest first. [query] looks at the place, the note, the category and the account. */
    fun rows(books: Books, scope: Scope = Scope.ALL, month: String? = null, query: String = ""): List<OperationRow> {
        val seen = HashSet<String>()
        val q = query.trim().lowercase()
        return books.operations.asSequence()
            .filter { month == null || it.date.startsWith(month) }
            .filter { inScope(books, it, scope) && seen.add(it.id) }
            .map { row(books, books.operation(it.id), scope) }
            .filter { r -> q.isEmpty() || listOf(r.title, r.note, r.category, r.account, r.target, r.someone).any { q in it.lowercase() } }
            .toList()
    }

    /** Months that have operations, newest first: `2026-12`. */
    fun months(books: Books): List<String> = books.operations.map { it.date.take(MONTH) }.distinct()

    /** What went to categories of spending, less refunds, in kopecks. */
    fun spent(books: Books, scope: Scope, month: String, category: String? = null): Long {
        val sums = spentByCategory(books, scope, month)
        return if (category == null) sums.values.sum() else sums[category] ?: 0
    }

    fun spentByCategory(books: Books, scope: Scope, month: String): Map<String, Long> =
        spendingLines(books, scope, month).groupingBy { it.second.acc.id }.fold(0L) { sum, (_, l) -> sum + l.value }

    /** The same by the day of the month. */
    fun spentByDay(books: Books, scope: Scope, month: String): Map<Int, Long> =
        spendingLines(books, scope, month).groupingBy { it.first.date.takeLast(2).toInt() }.fold(0L) { sum, (_, l) -> sum + l.value }

    private fun spendingLines(books: Books, scope: Scope, month: String): List<Pair<Tx, Line>> {
        val income = Catalog.categories(books, income = true, hidden = true).map { it.id }.toSet()
        return books.operations.filter { it.date.startsWith(month) && it.type in spending && ofBook(books, it, scope) }
            .flatMap { t -> t.lines.map { t to it } }.filter { (_, l) -> l.acc.isCategory && l.acc.id !in income }
    }

    private fun ofBook(books: Books, t: Tx, scope: Scope) = when (scope) {
        Scope.ALL -> true
        Scope.MINE -> t.book == books.mine
        Scope.SHARED -> t.book == books.family
    }

    // A family purchase paid from my card moves my card, but it is not my
    // spending: it belongs to the family's list alone.
    private fun inScope(books: Books, t: Tx, scope: Scope): Boolean {
        if (!ofBook(books, t, scope)) return false
        if (scope == Scope.ALL || t.type != TxType.EXPENSE) return true
        return t.lines.any { it.acc.isCategory }
    }

    internal fun row(books: Books, halves: List<Tx>, scope: Scope): OperationRow {
        val t = halves.first()
        val lines = halves.flatMap { h -> h.lines.map { h to it } }
        val parts = lines.filter { it.second.acc.isCategory }
        val accounts = lines.map { it.second }.filter { it.acc.isAccount }
        val from = accounts.find { it.amount < 0 }
        val to = accounts.find { it.amount > 0 }
        val main = from ?: to
        val category = parts.firstOrNull()?.second?.acc?.id
        val categoryName = category?.let { Catalog.name(books, it) }.orEmpty()
        val payer = halves.find { it.book == books.family }?.payer.orEmpty()
        val scoped = parts.filter { scope == Scope.ALL || ofBook(books, it.first, scope) }.sumOf { it.second.value }
        val split = parts.map { it.first.book }.distinct().size > 1
        // Without an account here, such as someone else's purchase, the family's side tells the sum.
        val bare = lines.maxOf { kotlin.math.abs(it.second.value) }
        return OperationRow(
            id = t.id,
            date = t.date,
            type = t.type,
            title = t.party.ifEmpty { categoryName },
            category = categoryName,
            icon = category?.let { c -> books.categories.find { it.id == c }?.icon },
            whose = when {
                split -> Whose.SPLIT
                parts.isEmpty() -> null
                parts.first().first.book == books.mine -> Whose.MINE
                else -> Whose.SHARED
            },
            account = main?.let { books.account(it.acc.id)?.name }.orEmpty(),
            target = to.takeIf { from != null }?.let { books.account(it.acc.id)?.name }.orEmpty(),
            someone = if (main == null || payer != books.mine) books.person(payer)?.name.orEmpty() else "",
            amount = if (split && scope != Scope.ALL) kotlin.math.abs(scoped) else main?.let { kotlin.math.abs(it.amount) } ?: bare,
            currency = if (split && scope != Scope.ALL) Currency.BASE else main?.currency ?: Currency.BASE,
            income = from == null && to != null,
            note = t.note,
        )
    }

    private const val MONTH = 7
}
