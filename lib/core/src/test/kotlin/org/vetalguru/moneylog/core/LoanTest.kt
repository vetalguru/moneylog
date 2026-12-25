package org.vetalguru.moneylog.core

import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LoanTest {
    private val day = LocalDate.of(2027, 1, 31)
    private fun terms(left: Long, percent: String, months: Int? = null, payment: Long? = null, kind: LoanKind = LoanKind.ANNUITY) = LoanTerms(left, BigDecimal(percent), kind, day, months, payment)

    private fun List<LoanPayment>.interest() = sumOf { it.interest }

    @Test
    fun `an annuity as the textbooks count it`() {
        // 100 000 for a year at 12%: 8 884,88 a month, 6 618,53 of interest.
        val a = Loan.schedule(terms(100_000_00, "12", months = 12))!!
        assertEquals(8_884_88L, a.first().sum)
        assertEquals(1_000_00L to 7_884_88L, a.first().interest to a.first().principal)
        assertEquals(12, a.size)
        assertEquals(6_618_53L.toDouble(), a.interest().toDouble(), 5.0)
        assertEquals("not a kopeck of the debt is lost", 100_000_00L, a.sumOf { it.principal })
        assertEquals(0L, a.last().left)
        assertTrue("the last one evens out the rounding", kotlin.math.abs(a.last().sum - 8_884_88L) < 20)
        // 200 000 for 30 years at 6,5%: the well-known 1 264,14.
        assertEquals(1_264_14L, Loan.part(200_000_00, BigDecimal("6.5"), 360, LoanKind.ANNUITY))
    }

    @Test
    fun `equal parts of the debt`() {
        // 120 000 for a year at 12%: 10 000 of the debt each month, interest 1 200, 1 100 … 100.
        val a = Loan.schedule(terms(120_000_00, "12", months = 12, kind = LoanKind.EQUAL_PARTS))!!
        assertEquals((12 downTo 1).map { it * 100_00L }, a.map { it.interest })
        assertEquals(List(12) { 10_000_00L }, a.map { it.principal })
        assertEquals(7_800_00L, a.interest())
    }

    @Test
    fun `instalments without interest, and kopecks that do not divide`() {
        val a = Loan.schedule(terms(100_00, "0", months = 3))!!
        assertEquals(listOf(33_34L, 33_34L, 33_32L), a.map { it.sum })
        assertEquals(0L, a.interest())
    }

    @Test
    fun `days at the end of a month`() {
        val a = Loan.schedule(terms(100_00, "0", months = 3))!!
        assertEquals(listOf("2027-01-31", "2027-02-28", "2027-03-31"), a.map { it.date.toString() })
    }

    @Test
    fun `the payment is known and the term follows`() {
        val a = Loan.schedule(terms(100_000_00, "12", payment = 8_884_88))!!
        assertEquals("rounding may leave some kopecks for one more", 12, a.takeWhile { it.sum > 100 }.size)
        val b = Loan.schedule(terms(100_000_00, "12", payment = 10_000_00))!!
        assertEquals(11, b.size)
        assertTrue(b.last().sum < 10_000_00)
    }

    @Test
    fun `a payment below the interest never ends it, and it says so`() {
        assertNull(Loan.schedule(terms(100_000_00, "12", payment = 1_000_00)))
        assertNull(Loan.schedule(terms(100_000_00, "12", payment = 900_00)))
        assertNull("more than fifty years", Loan.schedule(terms(100_000_00, "12", payment = 1_000_10)))
    }

    @Test
    fun `more each month ends it sooner and costs less`() {
        val t = terms(100_000_00, "24", months = 24)
        val plain = Loan.schedule(t)!!
        val more = Loan.schedule(t, monthly = 1_000_00)!!
        assertTrue(more.size < plain.size)
        assertTrue(more.interest() < plain.interest())
        assertEquals(plain.first().sum + 1_000_00, more.first().sum)
        assertEquals(100_000_00L, more.sumOf { it.principal })
    }

    @Test
    fun `once more, either sooner or with smaller payments`() {
        val t = terms(100_000_00, "24", months = 24)
        val plain = Loan.schedule(t)!!
        val sooner = Loan.schedule(t, once = 30_000_00)!!
        val smaller = Loan.schedule(t, once = 30_000_00, extra = Extra.SMALLER)!!
        assertTrue(sooner.size < 24)
        assertEquals(plain[1].sum, sooner[1].sum)
        assertEquals(24, smaller.size)
        assertTrue(smaller[1].sum < plain[1].sum)
        assertTrue("sooner saves more", sooner.interest() < smaller.interest())
        assertTrue(smaller.interest() < plain.interest())
        for (a in listOf(sooner, smaller)) assertEquals(100_000_00L, a.sumOf { it.principal })
        assertEquals("all of it at once", 1, Loan.schedule(t, once = 200_000_00)!!.size)
    }
}
