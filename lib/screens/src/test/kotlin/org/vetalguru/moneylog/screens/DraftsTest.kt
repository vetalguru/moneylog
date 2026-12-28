package org.vetalguru.moneylog.screens

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.vetalguru.moneylog.core.Coupon
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Payout

class DraftsTest {
    private val day = LocalDate.of(2027, 3, 1)

    @Test
    fun `a loan counts once its sum, rate and term are typed`() {
        assertNull(LoanDraft().offer(day))
        assertNull(LoanDraft("50 000").offer(day))
        assertNull("a rate is not guessed", LoanDraft("50 000", months = "10").offer(day))
        val a = LoanDraft("50 000", percent = "0", months = "10", monthlyFee = "1,9").offer(day)!!
        assertEquals(950_00L * 10, a.cost)
        for (bad in listOf(
            LoanDraft("50 000", percent = "20", months = "0"),
            LoanDraft("50 000", percent = "20", months = "601"),
            LoanDraft("50 000", percent = "2000"),
            LoanDraft("50 000", percent = "20", fee = "100"),
            LoanDraft("50 000", percent = "20", insurance = "x"),
            LoanDraft("999 999 999 999", percent = "20"),
        )) {
            assertNull("$bad", bad.offer(day))
        }
        val most = LoanDraft("100 000 000", percent = "1000", months = "24")
        assertNotNull(most.offer(day))
        assertNull("only interest is ever paid", most.copy(months = "600").offer(day))
    }

    @Test
    fun `a deposit is taxed from the start, in any money`() {
        val a = DepositDraft("1000", Currency.USD, "2").offer(day)!!
        assertEquals(20_00L to 4_60L, a.interest to a.taxed)
        assertEquals(0L, DepositDraft("1000", percent = "2", tax = "").offer(day)!!.taxed)
        assertNull(DepositDraft("1000", percent = "2", topUp = "-5").offer(day))
        assertNull(DepositDraft("1000", percent = "101").offer(day))
        assertNotNull(DepositDraft("100000000", percent = "100", months = "120", payout = Payout.ADDED, topUp = "100000000").offer(day)?.takeIf { it.net > 0 })
    }

    @Test
    fun `bonds need a price and an end`() {
        val a = BondDraft(price = "1000", percent = "16", end = day.plusDays(364))
        assertEquals(160_00L, a.offer(day)!!.gain)
        assertEquals("others are taxed", 123_20L, a.copy(ofState = false, end = day.plusYears(1)).offer(day)!!.gain)
        assertNotNull("no rate is asked for without a coupon", a.copy(percent = "", coupon = Coupon.NONE).offer(day))
        for (bad in listOf(a.copy(price = ""), a.copy(percent = ""), a.copy(end = null), a.copy(end = day), a.copy(count = "0"), a.copy(end = day.plusYears(50)))) {
            assertNull("$bad", bad.offer(day))
        }
    }
}
