package org.vetalguru.moneylog.screens

import java.math.BigDecimal
import java.math.RoundingMode
import org.vetalguru.moneylog.core.Amounts
import org.vetalguru.moneylog.core.Currency

/** The text of a number as the keys make it, such as `120+35,5`. */
object Keypad {
    private const val LONGEST = 40
    private const val WHOLE_DIGITS = 12
    private const val GROUP = 3

    fun press(text: String, key: String, digits: Int): String {
        val last = text.takeLastWhile { it.isDigit() || it == ',' }
        val next = when (key) {
            Entry.CLEAR -> ""
            Entry.BACK -> text.dropLast(1)
            "=" -> Amounts.parse(text)?.takeIf { '+' in text }?.let { Entry.typed(it, Currency.BASE) } ?: text
            "+" -> if (text.isEmpty() || text.endsWith("+")) text else text.trimEnd(',') + "+"
            "," -> if (',' in last) text else text + (if (last.isEmpty()) "0," else ",")
            else -> number(text, last, key, digits)
        }
        return next.take(LONGEST)
    }

    private fun number(text: String, last: String, key: String, digits: Int): String {
        if (!key.all { it.isDigit() }) return text
        if (last.isEmpty() || last == "0") {
            // No numbers like 007.
            val clean = key.trimStart('0').ifEmpty { "0" }
            return text.dropLast(last.length) + clean
        }
        val fraction = last.substringAfter(',', "")
        val fits = if (',' in last) digits - fraction.length else WHOLE_DIGITS - last.length
        return text + key.take(maxOf(fits, 0))
    }

    /** With thousands apart, as on a price tag: `1 240,5+30`. */
    fun pretty(text: String): String = text.split('+').joinToString(" + ") { n ->
        val whole = n.substringBefore(',')
        whole.reversed().chunked(GROUP).joinToString("\u00A0").reversed() + (if (',' in n) "," + n.substringAfter(',') else "")
    }.trimEnd()

    /** A plain number such as a rate. */
    fun number(text: String): BigDecimal? = text.trim().replace(',', '.').toBigDecimalOrNull()

    /** Hryvnias for one unit, worked out from both sides of an exchange. */
    fun rateOf(hryvnias: Long, foreign: Long, currency: Currency): BigDecimal? {
        if (foreign <= 0) return null
        val units = BigDecimal(foreign).movePointLeft(currency.digits)
        return BigDecimal(hryvnias).movePointLeft(Currency.BASE.digits).divide(units, 2, RoundingMode.HALF_UP)
    }
}
