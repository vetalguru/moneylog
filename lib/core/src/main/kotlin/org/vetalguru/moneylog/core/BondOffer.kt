package org.vetalguru.moneylog.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** How often a bond pays its coupon. */
enum class Coupon(val perYear: Int, val days: Long, val months: Long) {
    /** Sold cheaper than its face and paid back in full. */
    NONE(perYear = 0, days = 0, months = 0),
    QUARTER(perYear = 4, days = 91, months = 3),
    HALF_YEAR(perYear = 2, days = 182, months = 6),
    YEAR(perYear = 1, days = 364, months = 12),
}

/** A bond that is not bought yet. Sums are for one piece unless they say otherwise. */
data class BondOffer(
    /** What is paid back at the end. */
    val face: Long,
    /** What it costs today, with the part of the coupon that has already run up. */
    val price: Long,
    val count: Int,
    /** Of the coupon, per cent of the face a year. */
    val percent: BigDecimal,
    val coupon: Coupon,
    val bought: LocalDate,
    val end: LocalDate,
    /** Bonds of the state pay by whole weeks, 182 days for half a year; others by months. */
    val byWeeks: Boolean,
    /** Per cent of what is earned; nothing for bonds of the state. */
    val tax: BigDecimal = BigDecimal.ZERO,
    /** The broker's, for the whole purchase. */
    val fee: Long = 0,
) {
    init {
        require(face > 0 && price > 0 && count > 0 && fee >= 0) { "sums are above zero" }
        require(percent.signum() >= 0) { "a rate is not below zero" }
        require(tax.signum() >= 0 && tax < BigDecimal(100)) { "tax is a part" }
        require(end > bought && end < bought.plusYears(MOST_YEARS)) { "it ends after it is bought" }
    }

    /** One coupon of one piece. */
    val couponSum: Long =
        if (coupon == Coupon.NONE) {
            0
        } else {
            BigDecimal(face).multiply(percent).divide(BigDecimal(coupon.perYear * PERCENT), 0, RoundingMode.HALF_UP).toLong()
        }

    /** The days of the coupons to come, the last one with the face itself. */
    val dates: List<LocalDate> = if (couponSum == 0L) {
        emptyList()
    } else {
        generateSequence(0L) { it + 1 }.map(::back).takeWhile { it > bought }.toList().reversed()
    }

    /** What of the coupon has run up by the day of the purchase; the price holds it already. */
    val accrued: Long = if (dates.isEmpty()) {
        0
    } else {
        val before = back(dates.size.toLong())
        val whole = ChronoUnit.DAYS.between(before, dates.first())
        BigDecimal(couponSum).multiply(BigDecimal(ChronoUnit.DAYS.between(before, bought)))
            .divide(BigDecimal(whole), 0, RoundingMode.HALF_UP).toLong()
    }

    /** All the money that goes away today. */
    val paid: Long = price * count + fee

    /** What comes, after tax, for all the pieces. */
    val flows: List<Flow> = run {
        val coupons = dates.map { it to afterTax(couponSum * count) }
        val back = face * count - part(maxOf(0, face * count - paid))
        (coupons + (end to back)).groupBy({ it.first }, { it.second }).map { (day, sums) -> Flow(day, sums.sum()) }
    }

    val total: Long = flows.sumOf { it.sum }
    val gain: Long = total - paid

    /** To the end, with every coupon put to work at the same rate. */
    val yearly: BigDecimal? = Flows.yearly(listOf(Flow(bought, -paid)) + flows)

    /** The plain one that banks and brokers show: the gain by days, with no coupon put to work. */
    val simple: BigDecimal =
        BigDecimal(gain).multiply(BigDecimal(DAYS * PERCENT))
            .divide(BigDecimal(paid).multiply(BigDecimal(ChronoUnit.DAYS.between(bought, end))), 2, RoundingMode.HALF_UP)

    private fun back(n: Long) = if (byWeeks) end.minusDays(coupon.days * n) else end.minusMonths(coupon.months * n)

    private fun part(sum: Long): Long = BigDecimal(sum).multiply(tax).movePointLeft(2).setScale(0, RoundingMode.HALF_UP).toLong()

    private fun afterTax(sum: Long) = sum - part(sum)

    companion object {
        /** Longer than any bond here. */
        const val MOST_YEARS = 50L
        private const val PERCENT = 100
        private const val DAYS = 365
    }
}
