package org.vetalguru.moneylog.core

import java.math.BigDecimal
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OffersTest {
    private val day = LocalDate.of(2027, 3, 1)
    private fun n(text: String) = BigDecimal(text)

    private fun loan(fee: String = "0", monthly: String = "0", insurance: Long = 0, percent: String = "36", months: Int = 12, kind: LoanKind = LoanKind.ANNUITY) = LoanOffer(100_000_00, n(percent), months, kind, day, n(fee), n(monthly), insurance)

    private fun deposit(payout: Payout = Payout.AT_END, months: Int = 12, tax: String = "23", topUp: Long = 0, percent: String = "14.6") = DepositOffer(100_000_00, n(percent), day, months, payout, n(tax), topUp)

    @Test
    fun `one yearly rate of money that goes and comes`() {
        val year = listOf(Flow(day, -100_00), Flow(day.plusDays(365), 115_00))
        assertEquals(n("15.00"), Flows.yearly(year))
        // Half a year at 10% is more than 20% a year.
        assertEquals(21.0, Flows.yearly(listOf(Flow(day, -100_00), Flow(day.plusDays(182), 110_00)))!!.toDouble(), 0.2)
        assertEquals("borrowing is the same the other way round", n("15.00"), Flows.yearly(year.map { it.copy(sum = -it.sum) }))
        assertEquals("a loss", n("-10.00"), Flows.yearly(listOf(Flow(day, -100_00), Flow(day.plusDays(365), 90_00))))
        assertEquals("nothing gained", n("0.00"), Flows.yearly(listOf(Flow(day, -100_00), Flow(day.plusDays(40), 100_00))))
        assertNull(Flows.yearly(listOf(Flow(day, 100_00))))
        assertNull(Flows.yearly(emptyList()))
    }

    @Test
    fun `a loan without fees costs its interest, and the real rate is compounded`() {
        val a = loan()
        // 100 000 for a year at 36%: 10 046,21 a month.
        assertEquals(10_046_21L, a.toPay(1))
        assertEquals(a.interest, a.cost)
        assertEquals(100_000_00 + a.interest, a.total)
        // (1 + 0,03)^12 − 1 is 42,58% with equal months; by days, with a leap year, a little less.
        assertEquals(n("42.29"), a.yearly)
    }

    @Test
    fun `fees and insurance make the real rate higher`() {
        val a = loan(fee = "2", monthly = "1.5", insurance = 900_00, months = 24)
        assertEquals(2_900_00L, a.atOnce)
        assertEquals(1_500_00L, a.eachMonth)
        assertEquals("the second year is insured with the twelfth payment", 900_00L, a.toPay(12) - a.toPay(11))
        assertEquals("and there is no third", a.payments.last().sum + 1_500_00, a.toPay(24))
        assertEquals(a.interest + 2_000_00 + 24 * 1_500_00 + 2 * 900_00, a.cost)
        assertTrue(a.yearly!! > loan(months = 24).yearly)
        // "Zero per cent" with a monthly fee is far from free.
        val free = loan(percent = "0", monthly = "2.9", months = 10)
        assertEquals(29_000_00L, free.cost)
        assertTrue("${free.yearly}", free.yearly!! > n("70"))
        assertEquals(n("0.00"), loan(percent = "0", months = 10).yearly)
    }

    @Test
    fun `equal parts cost less than equal payments`() {
        val parts = loan(kind = LoanKind.EQUAL_PARTS)
        assertTrue(parts.cost < loan().cost)
        assertTrue(parts.toPay(1) > parts.toPay(12))
        assertEquals(loan().yearly!!.toDouble(), parts.yearly!!.toDouble(), 0.3)
    }

    @Test
    fun `a deposit brings interest between the day it is put and the day it is taken`() {
        // 14,6% of 100 000 is 40 a day; the first day and the last one bring nothing.
        val a = deposit()
        val days = ChronoUnit.DAYS.between(day, a.end) - 1
        assertEquals(365L, days)
        assertEquals(days * 40_00, a.interest)
        assertEquals(a.interest * 23 / 100, a.taxed)
        assertEquals(100_000_00 + a.interest - a.taxed, a.total)
        assertEquals(1, a.payments.size)
        assertEquals(LocalDate.of(2028, 3, 1), a.payments.single().date)
    }

    @Test
    fun `monthly interest is the same money sooner, and added interest grows`() {
        val end = deposit()
        val monthly = deposit(Payout.MONTHLY)
        val added = deposit(Payout.ADDED)
        assertEquals(end.interest, monthly.interest)
        assertEquals("March has 31 days, and the first is not counted", 30 * 40_00L, monthly.payments.first().interest)
        assertEquals(30 * 40_00L, monthly.payments[1].interest)
        assertTrue(monthly.yearly!! > end.yearly)
        assertTrue(added.net > monthly.net)
        assertEquals(added.total, added.payments.last().balance)
        // With no tax and no rounding it is the textbook's (1 + 14,6% / 12)^12.
        assertEquals(15.6, deposit(Payout.ADDED, tax = "0").yearly!!.toDouble(), 0.15)
    }

    @Test
    fun `money added every month brings interest from the next day`() {
        val a = deposit(months = 3, topUp = 10_000_00, tax = "0")
        assertEquals(120_000_00L, a.put)
        // 1 March to 1 June: 91 days of the first sum, 60 of the second, 30 of the third.
        assertEquals(91 * 40_00L + 60 * 4_00 + 30 * 4_00, a.interest)
        assertEquals(a.put + a.interest, a.total)
        assertEquals(deposit(months = 3, tax = "0").yearly!!.toDouble(), a.yearly!!.toDouble(), 0.1)
    }

    private fun bond(price: Long, percent: String, coupon: Coupon, bought: String, end: String, state: Boolean = true, tax: String = "0") = BondOffer(1000_00, price, 1, n(percent), coupon, LocalDate.parse(bought), LocalDate.parse(end), state, n(tax))

    @Test
    fun `a government bond as it was counted in print`() {
        // UA4000237416, bought on 11 November 2025 for 1 079,02: minfin.com.ua gives 16,95% to the end and 15,12% plain.
        val a = bond(1079_02, "16.35", Coupon.HALF_YEAR, "2025-11-11", "2026-11-18")
        assertEquals(81_75L, a.couponSum)
        assertEquals(listOf("2025-11-19", "2026-05-20", "2026-11-18"), a.dates.map { it.toString() })
        assertEquals(1245_25L, a.total)
        assertEquals(n("16.95"), a.yearly)
        assertEquals(n("15.12"), a.simple)
        // 174 of the 182 days have passed.
        assertEquals(78_16L, a.accrued)
        assertEquals(listOf(81_75L, 81_75L, 1081_75L), a.flows.map { it.sum })
    }

    @Test
    fun `a bond with no coupon earns its discount`() {
        val a = bond(869_57, "0", Coupon.NONE, "2027-01-01", "2028-01-01").copy(count = 10)
        assertEquals(8695_70L to 10_000_00L, a.paid to a.total)
        assertEquals(n("15.00"), a.yearly)
        assertEquals(n("15.00"), a.simple)
        assertEquals(0L, a.accrued)
        assertEquals("a fee takes a part of it", 1204_30L, bond(869_57, "0", Coupon.NONE, "2027-01-01", "2028-01-01").copy(count = 10, fee = 100_00).gain)
    }

    @Test
    fun `other bonds pay by months and are taxed`() {
        val a = bond(980_00, "20", Coupon.QUARTER, "2027-01-31", "2028-01-31", state = false, tax = "23")
        assertEquals(listOf("2027-04-30", "2027-07-31", "2027-10-31", "2028-01-31"), a.dates.map { it.toString() })
        // 50 of each coupon and 20 of the discount, less 23%.
        assertEquals(4 * 38_50L + 1000_00 - 4_60, a.total)
        assertEquals("dearer than the face there is no discount to tax", 1000_00L + 38_50, bond(1010_00, "20", Coupon.QUARTER, "2027-12-01", "2028-01-31", state = false, tax = "23").flows.last().sum)
    }

    @Test
    fun `a bond that costs more than it returns`() {
        val a = bond(1100_00, "0", Coupon.NONE, "2027-01-01", "2027-07-01")
        assertEquals(-100_00L, a.gain)
        assertTrue(a.yearly!!.signum() < 0 && a.simple.signum() < 0)
    }

    @Test
    fun `odd offers are refused`() {
        for (bad in listOf<() -> Any>(
            { deposit(tax = "100") },
            { deposit(months = 0) },
            { deposit(percent = "-1") },
            { loan(fee = "-1") },
            { bond(0, "10", Coupon.YEAR, "2027-01-01", "2028-01-01") },
            { bond(1, "10", Coupon.YEAR, "2027-01-01", "2027-01-01") },
        )) {
            assertTrue(runCatching { bad() }.exceptionOrNull() is IllegalArgumentException)
        }
    }
}
