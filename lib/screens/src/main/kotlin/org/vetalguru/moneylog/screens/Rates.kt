package org.vetalguru.moneylog.screens

import java.io.IOException
import java.math.BigDecimal
import java.time.LocalDate
import java.util.concurrent.Executor
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.client.Nbu
import org.vetalguru.moneylog.client.Store
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Rate

/** Hryvnias for one unit, and the day they were true. */
data class RateOn(val rate: BigDecimal, val date: String)

/**
 * What currencies are worth: the National Bank's rates, those typed by hand
 * and those of recorded operations, whichever is newer. A synced setting of
 * the family book keeps the last rate of each month.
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

/** Asks the National Bank once a day, if the person wants it. Each device decides for itself. */
class RatesModel(
    private val store: Store,
    private val prefs: Prefs,
    private val background: Executor,
    private val changed: () -> Unit,
    private val today: () -> LocalDate,
    private val now: () -> Long,
    private val bank: () -> Nbu,
) {
    /** The last try failed. */
    @Volatile
    var failed = false
        private set

    @Volatile
    private var asked: Long? = null

    var on: Boolean
        get() = prefs[ON] != null
        set(value) {
            prefs[ON] = if (value) "1" else null
            failed = false
            asked = null
            changed()
            tick()
        }

    /** Call it every minute while the app is open. */
    fun tick() {
        val day = today().toString()
        if (!on || store.isEmpty || prefs[DAY] == day || asked?.let { now() - it in 0 until PAUSE } == true) return
        asked = now()
        background.execute {
            failed = try {
                for (r in bank().rates()) Rates.set(store, r.currency, RateOn(r.rate, minOf(r.date.toString(), day)))
                prefs[DAY] = day
                false
            } catch (_: IOException) {
                true
            }
            changed()
        }
    }

    private companion object {
        const val ON = "nbu"
        const val DAY = "nbu_day"
        const val PAUSE = 600L
    }
}
