package org.vetalguru.moneylog.screens

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.TxType

data class MonthBar(val month: String, val spending: Long, val income: Long)

/** A category in a month beside what is usual for it. */
data class CategoryBar(val category: String, val sum: Long, val usual: Long)

/** The spending of a month, summed up day by day; [plan] is all its limits, null with none. */
data class PaceLine(val month: String, val byDay: List<Long>, val days: Int, val plan: Long?)

/** What there was at the end of a month, in kopecks at the rates known by then. */
data class WealthPoint(val month: String, val sum: Long)

/** What the charts show for one book, counted from the records each time. */
class Charts(private val books: Books, private val shared: Boolean, private val today: LocalDate) {
    private val book = if (shared) books.family else books.mine
    private val now = YearMonth.from(today)
    private val budget = Budget(books, shared, now.toString(), today)
    private val first = books.operations.lastOrNull()?.let { YearMonth.parse(it.date.take(MONTH)) } ?: now

    /** The last year, or as much of it as there are records for; oldest first. */
    val months: List<String> = (0L until SHOWN).map { now.minusMonths(it) }.filter { it >= first || it == now }
        .map { it.toString() }.reversed()

    val bars: List<MonthBar> by lazy { months.map { MonthBar(it, budget.spent(it).values.sum(), budget.income(it)) } }

    fun categories(month: String): List<CategoryBar> {
        val usual = Budget(books, shared, month, today).plan.associate { it.category.id to it.usual }
        val spent = budget.spent(month)
        return (spent.keys + usual.filter { it.value > 0 }.keys).map { CategoryBar(it, maxOf(0, spent[it] ?: 0), usual[it] ?: 0) }
            .filter { it.sum > 0 || it.usual > 0 }.sortedByDescending { it.sum }
    }

    fun pace(month: String): PaceLine {
        val m = YearMonth.parse(month)
        val last = if (m == now) today.dayOfMonth else m.lengthOfMonth()
        val scope = if (shared) Scope.SHARED else Scope.MINE
        val byDay = Operations.spentByDay(books, scope, month)
        var sum = 0L
        return PaceLine(
            month,
            (1..last).map { day ->
                sum += byDay[day] ?: 0
                sum
            },
            m.lengthOfMonth(),
            Budget(books, shared, month, today).limits.takeIf { it > 0 },
        )
    }

    /** Everything the book holds. An old month keeps its own rate of a currency. */
    val wealth: List<WealthPoint> by lazy {
        val txs = books.operations(book ?: return@lazy emptyList()).sortedBy { it.date }
        val held = HashMap<Currency, Long>()
        val rate = HashMap<Currency, BigDecimal>()
        var next = 0
        months.map { m ->
            while (next < txs.size && txs[next].date.take(MONTH) <= m) {
                for (l in txs[next++].lines) {
                    if (!l.acc.isAccount) continue
                    held.merge(l.currency, l.amount, Long::plus)
                    if (l.currency != Currency.BASE && l.amount != 0L && l.value != 0L) {
                        rate[l.currency] = BigDecimal(l.value).divide(BigDecimal(l.amount), SCALE, RoundingMode.HALF_UP)
                    }
                }
            }
            WealthPoint(m, held.entries.sumOf { (c, sum) -> worth(c, sum, rate[c]) })
        }
    }

    private fun worth(c: Currency, sum: Long, rate: BigDecimal?): Long =
        if (c == Currency.BASE) sum else BigDecimal(sum).multiply(rate ?: BigDecimal.ZERO).setScale(0, RoundingMode.HALF_UP).toLong()

    companion object {
        const val SHOWN = 12L
        private const val MONTH = 7
        private const val SCALE = 12
    }
}
