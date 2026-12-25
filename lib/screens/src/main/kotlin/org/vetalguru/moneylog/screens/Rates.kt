package org.vetalguru.moneylog.screens

import java.io.IOException
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executor
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.client.RefusedException
import org.vetalguru.moneylog.client.Store
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Rate

/** Hryvnias for one unit, and the day they were true. */
data class RateOn(val rate: BigDecimal, val date: String)

/**
 * What currencies are worth: the National Bank's rates, a market's prices of
 * coins, those typed by hand and those of recorded operations, whichever is
 * newer. A synced setting of the family book keeps the last rate of each
 * month.
 */
class Rates(private val books: Books) {
    private val known = HashMap<Currency, List<RateOn>>()

    /** Oldest first. */
    private fun all(c: Currency): List<RateOn> = known.getOrPut(c) {
        val recorded = books.operations.flatMap { t ->
            t.lines.filter { it.currency == c && it.amount != 0L }.mapNotNull { l ->
                Keypad.rateOf(kotlin.math.abs(l.value), kotlin.math.abs(l.amount), c)?.takeIf {
                    it.signum() > 0
                }?.let { RateOn(it, t.date) }
            }
        }
        // Of one day the newest operation comes last, and after it what was typed or came from the bank.
        (recorded.reversed() + kept(books, c)).sortedBy { it.date }
    }

    /** The last one known, or the last one by the end of [month]. */
    fun of(c: Currency, month: String? = null): RateOn? = all(c).lastOrNull { month == null || it.date.take(MONTH) <= month }

    /** In kopecks; null where no rate is known. */
    fun worth(c: Currency, sum: Long, month: String? = null): Long? = when {
        c == Currency.BASE || sum == 0L -> sum
        else -> of(c, month)?.let { Rate(c, it.rate).valueOf(sum) }
    }

    /** All that [accounts] hold, in kopecks, and the currencies left out because their rate is not known. */
    fun total(accounts: List<Account>): Pair<Long, List<Currency>> {
        val sums = accounts.map { it.currency to worth(it.currency, books.balance(it)) }
        return sums.sumOf { it.second ?: 0 } to sums.filter { it.second == null }.map { it.first }.distinct()
    }

    companion object {
        private const val KEY = "rate-"
        private const val MONTH = 7
        private const val KEPT = 60

        /** Keeps a rate; within a month the newest replaces the others. */
        fun set(store: Store, c: Currency, rate: RateOn) {
            val book = store.books.family ?: return
            val before = kept(store.books, c)
            if (before.any { it.date.take(MONTH) == rate.date.take(MONTH) && it.date > rate.date }) return
            val next = (before.filter { it.date.take(MONTH) != rate.date.take(MONTH) } + rate).sortedBy { it.date }.takeLast(KEPT)
            if (next == before) return
            store.setSetting(book, KEY + c.name, next.joinToString(";") { "${it.date}:${it.rate.toPlainString()}" })
        }

        // `2026-11-30:41.5;2026-12-25:41.87`: one for each month.
        private fun kept(books: Books, c: Currency): List<RateOn> =
            books.setting(books.family, KEY + c.name).orEmpty().split(';').mapNotNull { x ->
                val (date, rate) = x.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
                RateOn(rate.toBigDecimalOrNull()?.takeIf { it.signum() > 0 } ?: return@mapNotNull null, date)
            }
    }
}

/** Who is asked for rates. */
enum class RateSource { BANK, MARKET }

/** Why there is no newer rate from [source]: its answer's HTTP [status], or null with no answer at all. */
data class RateProblem(val source: RateSource, val status: Int?)

/**
 * Asks for rates, if the person wants it: the National Bank once a day, the
 * market every hour for the coins that are held. Each device decides for
 * itself. With no network the last known rates stay, each with its day.
 */
class RatesModel(
    private val store: Store,
    private val prefs: Prefs,
    private val background: Executor,
    private val changed: () -> Unit,
    private val today: () -> LocalDate,
    private val outside: Outside,
) {
    /** What went wrong the last time. */
    @Volatile
    var problems: List<RateProblem> = emptyList()
        private set

    /** Coins the market does not trade: their rate is typed by hand. */
    @Volatile
    var notTraded: List<Currency> = emptyList()
        private set

    /** When rates last came, in seconds. */
    val last: Long? get() = prefs[LAST]?.toLongOrNull()

    @Volatile
    private var asked: Long? = null

    // A coin of an account that is only being made.
    private val wanted = CopyOnWriteArraySet<Currency>()

    var on: Boolean
        get() = prefs[ON] != null
        set(value) {
            prefs[ON] = if (value) "1" else null
            problems = emptyList()
            changed()
            if (value) refresh()
        }

    /** Asks now, whatever is known. */
    fun refresh() {
        prefs[DAY] = null
        prefs[HOUR] = null
        asked = null
        tick()
    }

    /** The rate of [c] is needed now. Does nothing when it is known or the person does not want to ask. */
    fun want(c: Currency) {
        if (!on || !c.isCoin || !wanted.add(c) || Rates(store.books).of(c) != null) return
        prefs[HOUR] = null
        asked = null
        tick()
    }

    /** Call it every minute while the app is open. */
    fun tick() {
        if (!on || store.isEmpty) return
        val now = outside.clock()
        val day = today().toString()
        val byBank = prefs[DAY] != day
        val coins = coins().takeIf { prefs[HOUR]?.toLongOrNull()?.let { now - it in 0 until HOUR_SECONDS } != true }.orEmpty()
        val soon = asked?.let { now - it in 0 until PAUSE } == true
        if (soon || (!byBank && coins.isEmpty())) return
        asked = now
        background.execute {
            // One that does not answer is no reason to do without the other.
            problems = listOfNotNull(
                if (byBank) attempt(RateSource.BANK) { askBank(day) } else null,
                if (coins.isNotEmpty()) attempt(RateSource.MARKET) { askMarket(coins, day, now) } else null,
            )
            if (problems.isEmpty()) prefs[LAST] = now.toString()
            changed()
        }
    }

    private fun coins() = (store.books.accounts.filterNot { it.closed }.map { it.currency } + wanted).filter { it.isCoin }.distinct()

    private fun askBank(day: String) {
        for (r in outside.nbu().rates()) Rates.set(store, r.currency, RateOn(r.rate, minOf(r.date.toString(), day)))
        prefs[DAY] = day
    }

    private fun askMarket(coins: List<Currency>, day: String, now: Long) {
        // Without the bank there is nothing to turn dollars into hryvnias with, and its own problem says so.
        val dollar = Rates(store.books).of(Currency.USD)?.rate ?: return
        val market = outside.market()
        val prices = coins.associateWith(market::price)
        for ((c, price) in prices) {
            if (price !=
                null
            ) {
                Rates.set(store, c, RateOn((price * dollar).setScale(PRICE_DIGITS, RoundingMode.HALF_UP).stripTrailingZeros(), day))
            }
        }
        notTraded = prices.filterValues { it == null }.keys.toList()
        prefs[HOUR] = now.toString()
    }

    private fun attempt(source: RateSource, ask: () -> Unit): RateProblem? = try {
        ask()
        null
    } catch (e: RefusedException) {
        RateProblem(source, e.status)
    } catch (_: IOException) {
        RateProblem(source, null)
    }

    private companion object {
        const val ON = "nbu"
        const val DAY = "nbu_day"
        const val LAST = "rates_time"
        const val HOUR = "market_time"
        const val HOUR_SECONDS = 3600L
        const val PAUSE = 600L
        const val PRICE_DIGITS = 4
    }
}
