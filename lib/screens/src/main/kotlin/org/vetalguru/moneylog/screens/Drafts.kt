package org.vetalguru.moneylog.screens

import java.math.BigDecimal
import java.time.LocalDate
import org.vetalguru.moneylog.core.Amounts
import org.vetalguru.moneylog.core.BondOffer
import org.vetalguru.moneylog.core.Coupon
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.DepositOffer
import org.vetalguru.moneylog.core.Loan
import org.vetalguru.moneylog.core.LoanKind
import org.vetalguru.moneylog.core.LoanOffer
import org.vetalguru.moneylog.core.Payout

/** What the calculators count. */
enum class Count { LOAN, DEPOSIT, BONDS }

/** What is typed into the calculators. It is kept nowhere: a draft lives as long as the app is open. */
data class LoanDraft(
    val sum: String = "",
    val currency: Currency = Currency.BASE,
    val percent: String = "",
    val months: String = "12",
    val kind: LoanKind = LoanKind.ANNUITY,
    val fee: String = "",
    val monthlyFee: String = "",
    val insurance: String = "",
) {
    /** Null until all that is needed is typed, or when it makes no sense. */
    fun offer(today: LocalDate): LoanOffer? {
        val offer = LoanOffer(
            sum = Drafts.sum(sum, currency) ?: return null,
            percent = Drafts.percent(percent, Drafts.MOST_FOR_LOAN) ?: return null,
            months = Drafts.months(months, Loan.MOST_MONTHS) ?: return null,
            kind = kind,
            start = today,
            fee = Drafts.optional(fee) ?: return null,
            monthlyFee = Drafts.optional(monthlyFee) ?: return null,
            insurance = if (insurance.isBlank()) 0 else Drafts.sum(insurance, currency) ?: return null,
        )
        return offer.takeIf { it.payments.isNotEmpty() }
    }
}

data class DepositDraft(
    val sum: String = "",
    val currency: Currency = Currency.BASE,
    val percent: String = "",
    val months: String = "12",
    val payout: Payout = Payout.AT_END,
    val tax: String = Interest.BANK_TAX,
    val topUp: String = "",
) {
    fun offer(today: LocalDate): DepositOffer? = DepositOffer(
        sum = Drafts.sum(sum, currency) ?: return null,
        percent = Drafts.percent(percent, Drafts.WHOLE) ?: return null,
        start = today,
        months = Drafts.months(months, Drafts.LONGEST_DEPOSIT) ?: return null,
        payout = payout,
        tax = Drafts.optional(tax) ?: return null,
        topUp = if (topUp.isBlank()) 0 else Drafts.sum(topUp, currency) ?: return null,
    )
}

data class BondDraft(
    /** Of the state: no tax, and coupons by whole weeks. */
    val ofState: Boolean = true,
    val currency: Currency = Currency.BASE,
    val face: String = "1000",
    val price: String = "",
    val count: String = "1",
    val percent: String = "",
    val coupon: Coupon = Coupon.HALF_YEAR,
    /** Null is today. */
    val bought: LocalDate? = null,
    val end: LocalDate? = null,
    val fee: String = "",
) {
    fun offer(today: LocalDate): BondOffer? {
        val from = bought ?: today
        return BondOffer(
            face = Drafts.sum(face, currency) ?: return null,
            price = Drafts.sum(price, currency) ?: return null,
            count = count.toIntOrNull()?.takeIf { it in 1..Drafts.MOST_BONDS } ?: return null,
            percent = if (coupon == Coupon.NONE) BigDecimal.ZERO else Drafts.percent(percent, Drafts.WHOLE) ?: return null,
            coupon = coupon,
            bought = from,
            end = end?.takeIf { it > from && it < from.plusYears(BondOffer.MOST_YEARS) } ?: return null,
            byWeeks = ofState,
            tax = BigDecimal(if (ofState) "0" else Interest.BANK_TAX),
            fee = if (fee.isBlank()) 0 else Drafts.sum(fee, currency) ?: return null,
        )
    }
}

/** What can be counted without running out of numbers. */
internal object Drafts {
    val WHOLE = BigDecimal(100)
    val MOST_FOR_LOAN = BigDecimal(1000)
    const val LONGEST_DEPOSIT = 120
    const val MOST_BONDS = 100_000

    // A hundred million of any money.
    private const val MOST = 10_000_000_000L

    fun sum(text: String, c: Currency): Long? = Amounts.parse(text, c)?.takeIf { it <= MOST }

    /** A rate, which has to be typed, even as a zero. */
    fun percent(text: String, most: BigDecimal): BigDecimal? = Keypad.number(text)?.takeIf { it.signum() >= 0 && it <= most }

    /** A part of a sum that may be left out; less than the whole. */
    fun optional(text: String): BigDecimal? = percent(text.ifBlank { "0" }, WHOLE)?.takeIf { it < WHOLE }

    fun months(text: String, most: Int): Int? = text.toIntOrNull()?.takeIf { it in 1..most }
}
