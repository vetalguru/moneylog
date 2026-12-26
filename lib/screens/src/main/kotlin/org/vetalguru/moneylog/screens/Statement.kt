package org.vetalguru.moneylog.screens

import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.BankLine
import org.vetalguru.moneylog.client.NoTable
import org.vetalguru.moneylog.client.NoTableException
import org.vetalguru.moneylog.client.Store
import org.vetalguru.moneylog.client.Table
import org.vetalguru.moneylog.client.Tables
import org.vetalguru.moneylog.core.Currency

/** What a column of a statement holds. */
enum class Column { DATE, TIME, AMOUNT, PAID, CAME, TEXT, CURRENCY, CARD, MCC }

/** One line of a statement as the file has it. */
data class StatementLine(
    val date: LocalDate,
    /** Null when the bank tells the day alone. */
    val time: LocalTime?,
    /** Below zero when paid. */
    val amount: BigDecimal,
    val text: String,
    /** Null when the file says nothing of it. */
    val currency: Currency?,
    /** As the file writes it, `5168 **** **** 1111`; empty when there is no such column. */
    val card: String,
    val mcc: Int,
)

/**
 * A table from a bank's file and which of its columns is what. Banks change
 * their files, so the columns are found by their names, and the person sees
 * the first lines and can point at other columns.
 */
data class Statement(
    val rows: Table,
    /** The row with the names. */
    val header: Int,
    val columns: Map<Column, Int>,
    /** The bank writes every sum without a sign: whether they came in. */
    val allCame: Boolean = false,
) {
    val names: List<Pair<Int, String>> get() = rows[header].withIndex().filter { it.value.isNotBlank() }.map { it.index to it.value }

    /** A day and a sum are enough. */
    val isClear: Boolean get() = Column.DATE in columns && (Column.AMOUNT in columns || Column.PAID in columns || Column.CAME in columns)

    /** Nothing says which of the sums were paid and which came in. */
    val noSigns: Boolean by lazy { Column.AMOUNT in columns && read.isNotEmpty() && read.none { it.amount.signum() < 0 } }

    val lines: List<StatementLine> by lazy { if (noSigns && !allCame) read.map { it.copy(amount = it.amount.negate()) } else read }

    /** Rows with a day but no sum that could be read. */
    val unread: Int by lazy { if (!isClear) 0 else body.count { day(it) != null && amount(it) == null } }

    val cards: List<String> by lazy { lines.map { it.card }.distinct() }

    private val body get() = rows.drop(header + 1)

    private val read: List<StatementLine> by lazy {
        if (!isClear) return@lazy emptyList()
        body.mapNotNull { row ->
            val (date, time) = day(row) ?: return@mapNotNull null
            val sum = amount(row)?.takeIf { it.signum() != 0 } ?: return@mapNotNull null
            StatementLine(
                date,
                time,
                sum,
                cell(row, Column.TEXT).replace(Regex("\\s+"), " "),
                Cells.currency(cell(row, Column.CURRENCY)),
                cell(row, Column.CARD),
                cell(row, Column.MCC).toIntOrNull() ?: 0,
            )
        }
    }

    private fun cell(row: List<String>, c: Column) = columns[c]?.let(row::getOrNull).orEmpty()

    private fun day(row: List<String>): Pair<LocalDate, LocalTime?>? {
        val (date, time) = Cells.day(cell(row, Column.DATE)) ?: return null
        return date to (time ?: Cells.time(cell(row, Column.TIME)))
    }

    private fun amount(row: List<String>): BigDecimal? {
        if (Column.AMOUNT in columns) return Cells.number(cell(row, Column.AMOUNT))
        val paid = Cells.number(cell(row, Column.PAID))?.abs()?.takeIf { it.signum() != 0 }
        return paid?.negate() ?: Cells.number(cell(row, Column.CAME))?.abs()
    }

    /** The person says what a column is; null: there is none of it. */
    fun with(c: Column, column: Int?): Statement {
        val other = when (c) {
            Column.AMOUNT -> setOf(Column.PAID, Column.CAME)
            Column.PAID, Column.CAME -> setOf(Column.AMOUNT)
            else -> emptySet()
        }
        return copy(columns = columns.filterKeys { it != c && it !in other } + listOfNotNull(column?.let { c to it }))
    }

    companion object {
        /** Reads a file. Throws [NoTableException] when there is no table in it. */
        fun of(file: ByteArray): Statement {
            val found = Tables.read(file).flatMap { t -> t.indices.take(MOST_ABOVE).map { Statement(t, it, Names.find(t[it])) } }
            // The clearest row of names; without one, the first that is as wide as the table.
            return found.filter { it.isClear }.maxByOrNull { s -> s.columns.size * MOST_ABOVE - s.header }
                ?: found.filter { it.names.size > 2 }.maxByOrNull { it.names.size * MOST_ABOVE - it.header }?.copy(columns = emptyMap())
                ?: throw NoTableException(NoTable.UNKNOWN)
        }

        /** How far down the names of the columns may be: a bank writes its address and the card over them. */
        private const val MOST_ABOVE = 40
    }
}

/** The names that banks give their columns, the best first. */
private object Names {
    private val known: List<Pair<Column, List<String>>> = listOf(
        Column.DATE to listOf(
            "дата і час операції", "дата та час операції", "дата й час операції", "дата і час", "дата та час",
            "дата операції", "дата транзакції", "дата операции", "дата и время",
            "date and time", "transaction date", "operation date", "дата", "date", "дата *",
        ),
        Column.TIME to listOf("час операції", "час", "время", "time"),
        // The sum on the card, not the one in the shop's currency.
        Column.AMOUNT to listOf(
            "сума в валюті картки", "сума у валюті картки", "сума в валюті рахунку", "сума у валюті рахунку", "сума в валюті карти",
            "сумма в валюте карты", "сумма в валюте счета", "card currency amount *", "amount in card currency",
            "amount in account currency", "сума в валюті картки *", "сума, грн", "сума (грн)", "сума операції", "сума транзакції", "сума",
            "сумма операции", "сумма", "amount", "сума *",
        ),
        Column.PAID to listOf("дебет", "витрати", "витрата", "списання", "списано", "видатки", "расход", "списание", "debit", "дебет *"),
        Column.CAME to listOf("кредит", "надходження", "зарахування", "зараховано", "приход", "поступление", "credit", "кредит *"),
        Column.TEXT to listOf(
            "опис операції", "деталі операції", "опис транзакції", "призначення платежу", "опис", "деталі", "призначення", "місце операції",
            "описание операции", "описание", "детали", "description", "details", "контрагент", "кореспондент",
        ),
        Column.CARD to listOf("картка", "номер картки", "карта", "card", "номер карти"),
        Column.MCC to listOf("mcc", "мсс"),
    )

    // Only one that goes with the sum on the card: beside it stands the shop's.
    private val currencies = listOf("валюта картки", "валюта рахунку", "валюта карты", "валюта счета", "card currency", "account currency")
    private val anyCurrency = listOf("валюта", "валюта операції", "currency")

    fun find(row: List<String>): Map<Column, Int> {
        val cells = row.map { it.lowercase().replace(Regex("[\\s\\u00A0]+"), " ").trim(' ', ':', '.', '*') }
        fun at(names: List<String>) = names.firstNotNullOfOrNull { n ->
            val start = n.removeSuffix(" *")
            cells.indexOfFirst { if (start != n) it.startsWith(start) else it == n }.takeIf { it >= 0 }
        }
        val out = known.mapNotNull { (c, names) -> at(names)?.let { c to it } }.toMap()
        val sum = out[Column.AMOUNT]?.let { cells[it] }.orEmpty()
        val onCard = listOf("карт", "рахунку", "счета", "card", "account").any { it in sum }
        return out + listOfNotNull(at(if (onCard) currencies else currencies + anyCurrency)?.let { Column.CURRENCY to it })
    }
}

/** What is written in a cell. */
internal object Cells {
    private val dayFirst = Regex("""(\d{1,2})[./-](\d{1,2})[./-](\d{4}|\d{2})\b(.*)""", RegexOption.DOT_MATCHES_ALL)
    private val yearFirst = Regex("""(\d{4})[./-](\d{1,2})[./-](\d{1,2})(.*)""", RegexOption.DOT_MATCHES_ALL)
    private val clock = Regex("""(\d{1,2}):(\d{2})(?::(\d{2}))?""")

    // Excel counts days from here; the numbers are the years 1990 to 2064.
    @Suppress("MagicNumber")
    private val zero = LocalDate.of(1899, 12, 30)

    @Suppress("MagicNumber")
    private val excelDays = BigDecimal(32_874)..BigDecimal(60_000)
    private const val SECONDS_A_DAY = 86_400
    private const val CENTURY = 2000
    private const val CENTURY_YEARS = 100
    private const val DATE_PARTS = 3

    fun day(text: String): Pair<LocalDate, LocalTime?>? {
        val t = text.trim()
        t.toBigDecimalOrNull()?.takeIf { it in excelDays }?.let { n ->
            val seconds = (n.remainder(BigDecimal.ONE) * BigDecimal(SECONDS_A_DAY)).setScale(0, RoundingMode.HALF_UP).toLong()
            val at = zero.plusDays(n.toLong()).atStartOfDay().plusSeconds(seconds)
            return at.toLocalDate() to at.toLocalTime().takeIf { seconds > 0 }
        }
        yearFirst.matchEntire(t)?.groupValues?.drop(1)?.let { return day(it.take(DATE_PARTS), it.last()) }
        return dayFirst.matchEntire(t)?.groupValues?.drop(1)?.let { day(it.take(DATE_PARTS).reversed(), it.last()) }
    }

    /** [date] is the year, the month and the day. */
    private fun day(date: List<String>, rest: String): Pair<LocalDate, LocalTime?>? = try {
        val (y, m, d) = date.map { it.toIntOrNull() ?: 0 }
        LocalDate.of(if (y < CENTURY_YEARS) CENTURY + y else y, m, d) to time(rest)
    } catch (_: DateTimeException) {
        null
    }

    fun time(text: String): LocalTime? {
        val (h, m, s) = clock.find(text)?.destructured ?: return null
        return try {
            LocalTime.of(h.toInt(), m.toInt(), s.ifEmpty { "0" }.toInt())
        } catch (_: DateTimeException) {
            null
        }
    }

    /** `-1 234,56 ₴`, `1,234.56` or `1234.5`. */
    fun number(text: String): BigDecimal? {
        val t = text.replace('−', '-').replace('–', '-').filter { it.isDigit() || it in ".,-" }.trimEnd('.', ',')
        if (t.none { it.isDigit() }) return null
        val point = maxOf(t.lastIndexOf('.'), t.lastIndexOf(','))
        // Several of one kind are between the thousands.
        val whole = point < 0 || t.count { it == t[point] } > 1
        val digits = if (whole) t.filter { it !in ".," } else t.take(point).filter { it !in ".," } + "." + t.drop(point + 1)
        return digits.toBigDecimalOrNull()
    }

    fun currency(text: String): Currency? = when (val t = text.trim().uppercase().trimEnd('.')) {
        "" -> null
        "ГРН", "₴", "980" -> Currency.UAH
        "$", "840", "ДОЛ" -> Currency.USD
        "€", "978", "ЄВРО", "ЕВРО" -> Currency.EUR
        else -> Currency.of(t)
    }
}

/** What came of taking a statement in. */
data class Taken(
    val fresh: Int,
    /** Were here already, from a statement of an overlapping time. */
    val known: Int,
    /** In another currency than the account: they have to be typed by hand. */
    val foreign: List<StatementLine>,
    /** Takes the fresh ones back. */
    val undo: () -> Unit,
)

/** Purchases from a bank's file. They wait for a tap beside those of monobank. */
class StatementModel(private val store: Store, private val prefs: Prefs, private val zone: ZoneId = ZoneId.systemDefault()) {
    /** Which account a card of a file went to the last time. */
    fun account(card: String): Account? = prefs[CARD + card]?.let(store.books::account)?.takeIf { !it.closed }

    /** [accounts] by the cards of the file; a card without one is left out. */
    fun take(s: Statement, accounts: Map<String, Account>): Taken {
        accounts.forEach { (card, a) -> prefs[CARD + card] = a.id }
        val here = s.lines.mapNotNull { l -> accounts[l.card]?.let { l to it } }
        val (same, foreign) = here.partition { (l, a) -> l.currency == null || l.currency == a.currency }
        val lines = same.groupBy({ it.second }, { it.first }).flatMap { (a, all) -> lines(a, all) }
        val before = store.books.bank.map { it.id }.toSet()
        store.addBank(lines)
        val fresh = store.books.bank.filter { it.id !in before }
        return Taken(fresh.size, lines.size - fresh.size, foreign.map { it.first }) { store.forgetBank(fresh.map { it.id }) }
    }

    /**
     * The same purchase gets the same id from every file: its account, time
     * and sum, and its number among those that have all three the same. The
     * words are left out, because a bank changes them when the money goes.
     */
    private fun lines(a: Account, all: List<StatementLine>): List<BankLine> {
        val monobank = store.books.bank.filter { it.account == a.id && !it.id.startsWith(FILE) }
        return all.map { l -> Triple(at(l), l.amount.movePointRight(a.currency.digits).setScale(0, RoundingMode.HALF_UP).toLong(), l) }
            .groupBy { it.first to it.second }
            .flatMap { (key, same) ->
                same.sortedBy { it.third.text }.mapIndexed { n, (at, sum, l) ->
                    BankLine(id("${a.id}\t${key.first}\t${key.second}\t$n"), a.book, a.id, at, sum, l.text, l.mcc)
                }
            }
            // The bank itself has told of it already.
            .filter { l -> monobank.none { it.amount == l.amount && kotlin.math.abs(it.at - l.at) < MINUTE } }
    }

    private fun at(l: StatementLine): Long =
        LocalDateTime.of(l.date, l.time ?: LocalTime.NOON).truncatedTo(ChronoUnit.SECONDS).atZone(zone).toInstant().toEpochMilli() +
            if (l.time == null) BankLine.DAY_ALONE else 0

    @Suppress("MagicNumber")
    private fun id(text: String) =
        FILE + MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).take(16).joinToString("") { "%02x".format(it) }

    private companion object {
        const val CARD = "statement_card "
        const val FILE = "file-"
        const val MINUTE = 60_000L
    }
}
