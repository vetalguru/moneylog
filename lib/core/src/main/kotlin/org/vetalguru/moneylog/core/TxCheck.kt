package org.vetalguru.moneylog.core

import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * What must hold for any operation, however it was made. The server checks
 * the same (server/internal/records), against the same examples in
 * api/vectors.
 */
object TxCheck {
    const val MAX_LINES = 200
    const val MAX_PARTY = 200
    const val MAX_NOTE = 2000
    private val id = Regex("[A-Za-z0-9_-]{1,64}")

    /** The first thing wrong with [t], as a field name and a reason, or null. */
    fun problem(t: Tx): String? = when {
        !id.matches(t.id) -> "id: is not an id"
        !id.matches(t.book) -> "book: is not an id"
        !isDate(t.date) -> "date: is not a date"
        t.party.codePoints().count() > MAX_PARTY -> "party: is too long"
        t.note.codePoints().count() > MAX_NOTE -> "note: is too long"
        t.payer.isNotEmpty() && !id.matches(t.payer) -> "payer: is not an id"
        t.pair != null && (!id.matches(t.pair) || t.pair == t.book) -> "pair: is not another book"
        t.settles != null && !id.matches(t.settles) -> "settles: is not an id"
        t.lines.size !in 2..MAX_LINES -> "lines: must have 2 to $MAX_LINES items"
        else -> t.lines.indices.firstNotNullOfOrNull { i -> problem(t.lines[i])?.let { "lines[$i].$it" } }
            ?: "lines: do not add up to zero".takeIf { t.lines.sumOf { it.value } != 0L }
    }

    private fun problem(l: Line): String? = when {
        l.amount == 0L || !bounded(l.amount) -> "amount: is out of range"
        !bounded(l.value) || (l.value != 0L && (l.value > 0) != (l.amount > 0)) -> "value: is out of range"
        l.currency == Currency.BASE && l.value != l.amount -> "value: differs from the amount"
        l.currency != Currency.BASE && !l.acc.isAccount -> "currency: only an account holds a foreign currency"
        else -> null
    }

    private fun bounded(v: Long) = v in -Amounts.MAX..Amounts.MAX

    private val datePattern = Regex("""\d{4}-\d{2}-\d{2}""")

    fun isDate(s: String): Boolean {
        if (!datePattern.matches(s)) return false
        return try {
            LocalDate.parse(s)
            true
        } catch (_: DateTimeParseException) {
            false
        }
    }
}
