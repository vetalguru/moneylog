package org.vetalguru.moneylog.screens

import java.time.LocalDate
import java.time.YearMonth
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.client.Category

/** Where the sum of a cell comes from. */
enum class CellKind { FACT, LIMIT, GUESS }

data class YearCell(val sum: Long, val kind: CellKind, val limit: Long? = null)

data class YearRow(val category: Category, val cells: List<YearCell>) {
    val total: Long get() = cells.sumOf { it.sum }
}

data class YearMonthPlan(val month: String, val income: Long, val spending: Long, val over: Boolean) {
    val left: Long get() = income - spending
}

/** What to put aside each month so that [month] can be paid for. */
data class SetAside(val month: String, val perMonth: Long)

/**
 * A year by months for one book. Months that are over show what was spent;
 * the others show the limit, and with no limit the planned payments or what
 * is usual, whichever is more. What was already spent this month counts too.
 */
class YearPlan(
    private val books: Books,
    private val shared: Boolean,
    val year: Int,
    private val today: LocalDate,
    private val plan: (Entry) -> Plan,
) {
    private val now = YearMonth.from(today).toString()
    val months: List<String> = (1..MONTHS).map { YearMonth.of(year, it).toString() }
    private val budget = Budget(books, shared, now, today)
    private val usual = budget.plan.associate { it.category.id to it.usual }

    /** Planned payments of this book, by month and category; incomes under null. */
    private val planned: Map<Pair<String, String?>, Long> by lazy {
        val scope = if (shared) books.family else books.mine
        Payments(books).until(LocalDate.of(year, MONTHS, LAST_DAY)).flatMap { x ->
            val month = maxOf(x.date.toString(), today.toString()).take(MONTH)
            val txs = (plan(Payments(books).entry(x)) as? Plan.Ready)?.operations.orEmpty().flatten().filter { it.book == scope }
            val income = x.planned.body.mode == INCOME
            txs.flatMap { it.lines }.filter { it.acc.isCategory }.map { l ->
                if (income) (month to null) to -l.value else (month to l.acc.id) to l.value
            }
        }.groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }
    }

    /** The first month with a record: there is nothing to say of those before it. */
    val first: String = books.operations.lastOrNull()?.date?.take(MONTH) ?: now

    /** Every category in use, the largest first. */
    val rows: List<YearRow> by lazy {
        Catalog.categories(books, income = false, hidden = true).map { c -> YearRow(c, months.map { cell(c.id, it) }) }
            .filter { it.total != 0L || !it.category.hidden }.sortedByDescending { it.total }
    }

    private fun cell(category: String, month: String): YearCell {
        if (month < now) return YearCell(budget.spent(month)[category] ?: 0, CellKind.FACT)
        val spent = if (month == now) budget.spent(month)[category] ?: 0 else 0
        budget.limit(category, month)?.let { return YearCell(maxOf(it, spent), CellKind.LIMIT, it) }
        return YearCell(maxOf(usual[category] ?: 0, spent + (planned[month to category] ?: 0)), CellKind.GUESS)
    }

    val totals: List<YearMonthPlan> by lazy {
        months.mapIndexed { i, m ->
            val came = if (m <= now) budget.income(m) else 0
            val income = if (m < now) came else maxOf(budget.usualIncome, came + kept(planned[m to null] ?: 0))
            val spending = rows.sumOf { it.cells[i].sum }
            YearMonthPlan(m, income, spending, over = m >= now && spending > income)
        }
    }

    // Of a planned income the promised share goes to the family.
    private fun kept(income: Long) = if (shared) income else income - income * books.sharePercent / PERCENT

    /**
     * For the first month ahead that costs more than it brings: how much to
     * keep in each month before it. Null when nothing like that is ahead,
     * or it is this very month.
     */
    val setAside: SetAside? by lazy {
        val ahead = totals.filter { it.month >= now }
        val i = ahead.indexOfFirst { it.over }
        if (i <= 0) null else SetAside(ahead[i].month, -ahead[i].left / i)
    }

    private companion object {
        const val MONTHS = 12
        const val LAST_DAY = 31
        const val MONTH = 7
        const val PERCENT = 100
        const val INCOME = "income"
    }
}
