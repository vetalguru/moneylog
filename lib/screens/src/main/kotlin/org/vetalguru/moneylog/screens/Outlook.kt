package org.vetalguru.moneylog.screens

import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.Currency

/** How much the forecast can be trusted, by how much there is to go by. */
enum class Trust {
    /** Less than two weeks of records and nothing planned: there is no forecast. */
    NONE,

    /** Not a whole month yet: the pace of its days. */
    ROUGH,

    /** One or two whole months. */
    FAIR,

    /** Three or more. */
    GOOD,
}

/** What there will be on [day], in kopecks; most likely between [low] and [high]. */
data class OutlookPoint(val day: LocalDate, val sum: Long, val low: Long, val high: Long)

/** What a category usually takes in a month; [planned] is the part that planned payments make. */
data class Mover(val category: String, val perMonth: Long, val planned: Long, val limit: Long?)

/**
 * All the money of one book a year ahead, if everything goes on as it has:
 * the income and spending of an ordinary month, and the planned payments. An
 * ordinary month is the middle one of the last six, so that one large
 * purchase does not bend the line. Rates of currencies stay as they are now.
 *
 * [less] is what a person would spend less in a month, by category.
 */
class Outlook(
    private val books: Books,
    private val shared: Boolean,
    private val today: LocalDate,
    private val plan: (Entry) -> Plan,
    private val less: Map<String, Long> = emptyMap(),
) {
    private val month = YearMonth.from(today)
    private val budget = Budget(books, shared, month.toString(), today)
    private val first: LocalDate? = books.operations(book() ?: "").minOfOrNull { it.date }?.let(LocalDate::parse)

    private fun book() = if (shared) books.family else books.mine

    /** The last months that are over and have records in them from the start. */
    private val whole: List<String> = generateSequence(month.minusMonths(1)) { it.minusMonths(1) }.take(HABIT)
        .takeWhile { first != null && it >= YearMonth.from(first) }
        // The first one may have begun in its middle.
        .filter { it > YearMonth.from(first) || first!!.dayOfMonth <= EARLY }.map { it.toString() }.toList()

    private val daysKnown: Int = first?.let { (today.toEpochDay() - it.toEpochDay()).toInt() + 1 } ?: 0

    val trust: Trust = when {
        whole.size >= SURE -> Trust.GOOD
        whole.isNotEmpty() -> Trust.FAIR
        daysKnown >= DAYS_ENOUGH -> Trust.ROUGH
        else -> Trust.NONE
    }

    /** Hryvnias of everything the book holds, at today's rates; currencies with no known rate are left out. */
    private val held = Rates(books).total(books.accounts.filter { it.book == book() && !it.closed })
    val now: Long = held.first
    val withoutRate: List<Currency> = held.second

    /** What of it is owed on loans, in hryvnias. */
    val loans: Long = -Rates(books).total(books.accounts.filter { it.book == book() && !it.closed && it.type == AccountType.LOAN }).first

    /** What the other book will give to this one, or below zero take from it, once people settle up. Taken as settled within a month. */
    val settling: Long = books.people.sumOf { p ->
        // My own claims for my book, everyone's for the family's.
        val fromFamily = books.claim(Claim.BACK, p.id) - books.claim(Claim.PLEDGE, p.id) - books.claim(Claim.BORROW, p.id)
        if (shared) -fromFamily else fromFamily.takeIf { p.id == books.me } ?: 0
    }

    // --- An ordinary month -----------------------------------------------

    private fun ordinary(sum: (String) -> Long): Long = when {
        whole.isNotEmpty() -> maxOf(0, middle(whole.map(sum)))
        trust == Trust.ROUGH -> maxOf(0, recent().sumOf(sum) * MONTH_DAYS / daysKnown)
        else -> 0
    }

    // The days of the first month, and of the one it began in.
    private fun recent() = listOf(month.minusMonths(1), month).map { it.toString() }

    private val usual: Map<String, Long> by lazy {
        Catalog.categories(books, income = false, hidden = true).associate { c -> c.id to ordinary { m -> budget.spent(m)[c.id] ?: 0 } }
            .filterValues { it > 0 }
    }

    /** What an ordinary month brings, less the share that goes to the family. */
    val income: Long by lazy { ordinary(budget::income) }

    /** What an ordinary month takes. Small things of a rare kind are in it, though no category has them every month. */
    val spending: Long by lazy { maxOf(ordinary { m -> budget.spent(m).values.sum() }, usual.values.sum()) }

    // --- Planned payments ------------------------------------------------

    private val steps = (0L..MONTHS).map { today.plusMonths(it) }

    /** By the step they fall into and by category; incomes under null. */
    private val planned: Map<Pair<Int, String?>, Long> by lazy {
        val payments = Payments(books)
        payments.until(steps.last()).flatMap { x ->
            val step = steps.indexOfFirst { x.date <= it }.coerceAtLeast(1)
            val txs = (plan(payments.entry(x)) as? Plan.Ready)?.operations.orEmpty().flatten().filter { it.book == book() }
            val income = x.planned.body.mode == Mode.INCOME.name.lowercase()
            txs.flatMap { it.lines }.filter { it.acc.isCategory }.map { l ->
                if (income) (step to null) to -l.value else (step to l.acc.id) to l.value
            }
        }.groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }
    }

    private fun kept(income: Long) = if (shared) income else income - income * books.sharePercent / PERCENT

    // What was paid as planned is in the ordinary month already, so the larger of the two counts and not both.
    private fun came(step: Int): Long = maxOf(income, kept(planned[step to null] ?: 0))

    private fun spent(step: Int, limited: Boolean): Long {
        val categories = usual.keys + planned.keys.filter { it.first == step }.mapNotNull { it.second }
        val rest = spending - usual.values.sum()
        return rest + categories.sumOf { c ->
            val planned = planned[step to c] ?: 0
            val most = maxOf(usual[c] ?: 0, planned)
            val limit = if (limited) limits[c] else null
            // A limit does not call off a payment that has to be made.
            val kept = if (limit == null) most else maxOf(planned, minOf(most, limit))
            maxOf(planned, kept - (less[c] ?: 0))
        }
    }

    private val limits: Map<String, Long> by lazy {
        Catalog.categories(books, income = false, hidden = true).mapNotNull { c ->
            budget.limit(c.id, month.toString())?.let { c.id to it }
        }.toMap()
    }

    /** Purchases that are saved for and will be made by then: the step and what each costs, in kopecks. */
    val purchases: List<Pair<Int, GoalView>> by lazy {
        Goals(books, shared, today).open.mapNotNull { v ->
            val wanted = v.goal.body.by?.let(LocalDate::parse)
            val day = v.ready?.let { if (wanted == null) it else maxOf(it, wanted) } ?: return@mapNotNull null
            val step = steps.indexOfFirst { day <= it }.takeIf { it >= 0 } ?: return@mapNotNull null
            maxOf(1, step) to v
        }
    }

    private val bought: Map<Int, Long> by lazy {
        val rates = Rates(books)
        purchases.groupBy({
            it.first
        }, { rates.worth(it.second.goal.body.currency, it.second.goal.body.price) ?: 0 }).mapValues { it.value.sum() }
    }

    // --- The lines -------------------------------------------------------

    /** How much an ordinary month differs from another one. */
    private val spread: Long by lazy {
        val left = whole.map { budget.income(it) - budget.spent(it).values.sum() }
        when {
            left.size >= SURE -> middle(left.map { kotlin.math.abs(it - middle(left)) })
            // Too little is known to be sure of more than this.
            else -> maxOf(income, spending) / if (left.isEmpty()) ROUGHLY else FAIRLY
        }
    }

    /** Today and each month after it, if everything goes on as it has. */
    val line: List<OutlookPoint> by lazy { points(limited = false) }

    /** The same if the limits are kept to; null when that changes nothing. */
    val byLimits: List<OutlookPoint>? by lazy { points(limited = true).takeIf { it.last().sum != line.last().sum } }

    private fun points(limited: Boolean): List<OutlookPoint> {
        var sum = now
        return steps.mapIndexed { i, day ->
            if (i == 1) sum += settling
            if (i > 0) sum += came(i) - spent(i, limited) - (bought[i] ?: 0)
            // Good and bad months even out: the doubt grows as a square root does.
            val doubt = root(i) * spread / ROOT_UNIT
            OutlookPoint(day, sum, sum - doubt, sum + doubt)
        }
    }

    fun after(months: Int): OutlookPoint = line[months]

    /** The first month by whose end nothing is left, if there is one. */
    val runsOut: OutlookPoint? get() = line.drop(1).firstOrNull { it.sum < 0 }

    // --- What moves it ---------------------------------------------------

    /** Categories that take the most, the largest first. A payment of once a year counts by its twelfth. */
    val movers: List<Mover> by lazy {
        val all = usual.keys + planned.keys.mapNotNull { it.second }
        all.map { c ->
            val planned = (1..MONTHS.toInt()).sumOf { planned[it to c] ?: 0 }
            val year = (1..MONTHS.toInt()).sumOf { maxOf(usual[c] ?: 0, this.planned[it to c] ?: 0) }
            Mover(c, year / MONTHS, planned / MONTHS, limits[c])
        }.filter { it.perMonth > 0 }.sortedByDescending { it.perMonth }
    }

    companion object {
        /** How far it looks. */
        const val MONTHS = 12L
        private const val HABIT = 6
        private const val SURE = 3
        private const val EARLY = 5
        private const val DAYS_ENOUGH = 14
        private const val MONTH_DAYS = 30
        private const val PERCENT = 100
        private const val ROUGHLY = 3
        private const val FAIRLY = 5
        private const val ROOT_UNIT = 1000L

        /** The middle one, or halfway between the two in the middle. */
        internal fun middle(all: List<Long>): Long {
            val s = all.sorted()
            return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
        }

        // A thousand square roots of n, whole.
        private fun root(n: Int): Long = BigInteger.valueOf(n * ROOT_UNIT * ROOT_UNIT).sqrt().toLong()
    }
}
