package org.vetalguru.moneylog.screens

import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.core.Acc
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Line
import org.vetalguru.moneylog.core.Tx
import org.vetalguru.moneylog.core.TxType

/**
 * All operations as a table for a spreadsheet: one row for each line of
 * each half, so nothing is left out and every column can be summed. The
 * [decimal] sign is the system's, as a spreadsheet on it expects: a comma
 * goes with semicolons between the cells, a point with commas.
 */
class Csv private constructor(private val decimal: Char) {
    private val between = if (decimal == ',') ';' else ','
    private val number = Regex("-?\\d+(\\$decimal\\d+)?")

    private fun table(books: Books, w: Words): String {
        val out = StringBuilder(BOM).append(row(w.csvHeader))
        for (t in books.operations) {
            for (l in t.lines) {
                out.append(
                    row(
                        listOf(
                            t.date,
                            if (t.book == books.mine) w.mine else w.shared,
                            w.type(t.type),
                            place(books, t, l, w),
                            sum(l.amount, l.currency),
                            l.currency.name,
                            sum(l.value, Currency.BASE),
                            t.party,
                            t.note,
                            books.person(t.payer)?.name.orEmpty(),
                            t.id,
                        ),
                    ),
                )
            }
        }
        return out.toString()
    }

    private fun sum(minor: Long, c: Currency) = Entry.typed(minor, c).replace(',', decimal)

    private fun place(books: Books, t: Tx, l: Line, w: Words): String {
        if (l.acc.isAccount) return books.account(l.acc.id)?.name ?: l.acc.id
        if (l.acc.isCategory) return Catalog.name(books, l.acc.id)
        if (t.type == TxType.TRANSFER && !l.acc.key.startsWith("s:back:")) {
            return w.handedBy(Entry.giver(t)?.let(books::person)?.name.orEmpty())
        }
        val person = books.people.find { p -> l.acc.key.endsWith(":${p.id}") }?.name.orEmpty()
        return when (l.acc.key.split(':')[1]) {
            Claim.BACK.key -> w.familyOwes(person)
            Claim.PLEDGE.key -> w.pledged(person)
            Claim.BORROW.key -> w.borrowed(person)
            Acc.OPENING.key.substringAfter(':') -> w.opening
            else -> w.given(person)
        }
    }

    private fun row(cells: List<String>) = cells.joinToString(between.toString(), postfix = "\r\n", transform = ::cell)

    private fun cell(s: String): String {
        // A spreadsheet must not take a note such as "=1+1" for a formula.
        val safe = if (s.isNotEmpty() && s[0] in "=+-@" && !number.matches(s)) "'$s" else s
        return if (safe.any { it == between || it in "\"\r\n" }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    companion object {
        private const val BOM = "\uFEFF"

        fun of(books: Books, w: Words, decimal: Char): String = Csv(if (decimal == '.') '.' else ',').table(books, w)
    }
}
