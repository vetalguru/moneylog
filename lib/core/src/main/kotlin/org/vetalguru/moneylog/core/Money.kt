package org.vetalguru.moneylog.core

import java.math.BigDecimal
import java.math.RoundingMode

/**
 * A currency the books can hold. Amounts are whole numbers of the smallest
 * unit: kopecks, cents, satoshi. Never floating point. Every coin has eight
 * decimals here, as exchanges show it, whatever its own network divides it by.
 */
enum class Currency(val digits: Int, val sign: String) {
    UAH(digits = 2, sign = "₴"),
    USD(digits = 2, sign = "$"),
    EUR(digits = 2, sign = "€"),
    BTC(digits = 8, sign = "₿"),
    ETH(digits = 8, sign = "ETH"),
    USDT(digits = 8, sign = "USDT"),
    USDC(digits = 8, sign = "USDC"),
    BNB(digits = 8, sign = "BNB"),
    SOL(digits = 8, sign = "SOL"),
    XRP(digits = 8, sign = "XRP"),
    TON(digits = 8, sign = "TON"),
    ;

    /** Not a state's money: its price comes from a market, not from the National Bank. */
    val isCoin: Boolean get() = this >= BTC

    companion object {
        /** Every line also carries its value in this currency; reports and debts use it. */
        val BASE = UAH

        fun of(code: String): Currency? = entries.find { it.name == code }
    }
}

/** Hryvnias for one unit of a foreign currency, such as 44.05 for a dollar. */
data class Rate(val currency: Currency, val hryvnias: BigDecimal) {
    init {
        require(hryvnias.signum() > 0) { "a rate must be positive" }
        require(currency != Currency.BASE || hryvnias.compareTo(BigDecimal.ONE) == 0) { "a hryvnia is one hryvnia" }
    }

    /** What [minor] units of [currency] are worth, in kopecks. */
    fun valueOf(minor: Long): Long = BigDecimal(minor)
        .movePointLeft(currency.digits)
        .multiply(hryvnias)
        .movePointRight(Currency.BASE.digits)
        .setScale(0, RoundingMode.HALF_UP)
        .longValueExact()

    companion object {
        val BASE = Rate(Currency.BASE, BigDecimal.ONE)
    }
}

/** Reads and writes sums the way people type them. */
object Amounts {
    /** The largest sum one line may hold: ten trillion hryvnias. */
    const val MAX = 1_000_000_000_000_000L

    private const val GROUP = 3
    private const val NBSP = '\u00A0'
    private const val MINUS = '\u2212'
    private const val MAX_INPUT = 64

    /**
     * A sum as typed: `450`, `1 240,50`, or a small sum such as `120+35,5*2`.
     * Null when it is not a sum, is not above zero, or is too large. The
     * result is rounded to the smallest unit.
     */
    fun parse(text: String, currency: Currency = Currency.BASE): Long? {
        val s = text.filterNot { it.isWhitespace() || it == NBSP }.replace(',', '.').replace('×', '*').replace(MINUS, '-')
        if (s.isEmpty() || s.length > MAX_INPUT) return null
        val total = sum(s) ?: return null
        val minor = total.movePointRight(currency.digits).setScale(0, RoundingMode.HALF_UP)
        return minor.takeIf { it.signum() > 0 && it <= BigDecimal(MAX) }?.longValueExact()
    }

    private val number = Regex("""\d+(\.\d*)?|\.\d+""")

    /** Terms joined by + and -, each a product of numbers. */
    private fun sum(s: String): BigDecimal? {
        var total = BigDecimal.ZERO
        var start = 0
        var sign = 1
        for (i in 0..s.length) {
            if (i < s.length && s[i] != '+' && s[i] != '-') continue
            val term = product(s.substring(start, i)) ?: return null
            total += if (sign > 0) term else term.negate()
            if (i < s.length) sign = if (s[i] == '+') 1 else -1
            start = i + 1
        }
        return total
    }

    private fun product(s: String): BigDecimal? {
        var p = BigDecimal.ONE
        for (f in s.split('*')) {
            if (!number.matches(f)) return null
            p *= BigDecimal(f)
        }
        return p
    }

    /** `1 240,50 ₴`, `−95 ₴`: no decimals when they are zero, thousands apart, the sign after. */
    fun format(minor: Long, currency: Currency = Currency.BASE): String = "${plain(minor, currency)}$NBSP${currency.sign}"

    /** [format] without the currency sign. */
    fun plain(minor: Long, currency: Currency = Currency.BASE): String {
        val abs = BigDecimal(minor).abs().movePointLeft(currency.digits)
        val cents = abs.stripTrailingZeros().scale() > 0
        // A coin shows as many decimals as it has; money shows both or none.
        val shown = if (!cents) {
            abs.setScale(0)
        } else if (currency.isCoin) {
            abs.stripTrailingZeros()
        } else {
            abs
        }
        val (whole, frac) = shown.toPlainString().split('.').let { it[0] to it.getOrNull(1) }
        val grouped = whole.reversed().chunked(GROUP).joinToString(NBSP.toString()).reversed()
        return (if (minor < 0) MINUS.toString() else "") + grouped + (frac?.let { ",$it" } ?: "")
    }
}
