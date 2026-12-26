package org.vetalguru.moneylog.screens

import java.math.BigDecimal
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.client.Every
import org.vetalguru.moneylog.client.Goal
import org.vetalguru.moneylog.client.GoalBody
import org.vetalguru.moneylog.client.LoanBody
import org.vetalguru.moneylog.client.LoanPlan
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.Extra
import org.vetalguru.moneylog.core.Facts
import org.vetalguru.moneylog.core.Rate
import org.vetalguru.moneylog.core.TxType

/** Today is 15 January 2027. A made-up loan of 100 000 for a year at 12%: 8 884,88 a month. */
class LoansTest {
    private val desk = Desk("phone")
    private val app get() = desk.app
    private fun view() = Loans.all(desk.books, DAY).single()

    private fun owe(shared: Boolean = false, body: LoanBody? = LoanBody("12", "annuity", "2027-01-20", months = 12, total = 200_000_00)) {
        val a = Account("loan", if (shared) desk.books.family!! else desk.books.mine!!, "Loan", AccountType.LOAN)
        desk.store.save(a)
        desk.store.save(Accounts.count(desk.books, desk.store.rules(), Facts("owed", "2027-01-01"), a, -100_000_00, Rate.BASE)!!)
        if (body != null) desk.store.save(LoanPlan("loan", body))
    }

    private fun remind(from: String = "my-card") {
        val e = desk.type("8884,88", app.newEntry().inMode(Mode.TRANSFER)).copy(source = Source.From(from), target = "loan", date = "2027-01-20", every = Every.MONTH)
        checkNotNull(app.record(e)) { "${app.plan(e)}" }
    }

    @Test
    fun `when it ends and what it costs`() {
        owe()
        val v = view()
        assertEquals(100_000_00L, v.owed)
        assertEquals(0.5f, v.paid)
        assertEquals(LocalDate.of(2027, 12, 20), v.end)
        assertEquals(6_618.0, v.interest / 100.0, 1.0)
        assertFalse(v.endless)
        assertEquals("a debt makes what is owned smaller", -100_000_00L, app.coming.outlook(shared = false).now)
    }

    @Test
    fun `a payment makes the debt smaller, and only the interest is spending`() {
        owe()
        remind()
        val x = app.coming.payments.next.single()
        val e = app.coming.entry(x)
        assertEquals("8884,88" to "1000", e.amount to e.interest)
        val undo = app.coming.pay(x)!!
        assertEquals(-100_000_00L + 7_884_88, desk.balance("loan"))
        assertEquals(-8_884_88L, desk.balance("my-card"))
        assertEquals(1000_00L, Operations.spent(desk.books, Scope.MINE, "2027-01"))
        assertEquals("the interest of a smaller debt", "921,15", app.coming.entry(app.coming.payments.next.single()).interest)
        assertEquals(11, view().payments.size)
        assertEquals("the same day it was to end", LocalDate.of(2027, 12, 20), view().end)
        undo()
        assertEquals(-100_000_00L, desk.balance("loan"))
        assertEquals(0L, desk.balance("my-card"))
    }

    @Test
    fun `the plan of a month shows the whole payment, before and after it is made`() {
        owe()
        remind()
        fun plan(month: String) = Budget(desk.books, false, month, DAY).obligations
        assertEquals(listOf(Obligation("Loan", 8_884_88)), plan("2027-01"))
        app.coming.pay(app.coming.payments.next.single())!!
        assertEquals(listOf(Obligation("Loan", 8_884_88)), plan("2027-01"))
        assertEquals("Loan", plan("2027-02").single().name)
        assertEquals(8_884.88, plan("2027-02").single().sum / 100.0, 0.02)
        assertEquals("paid off by then", emptyList<Obligation>(), plan("2028-02"))
        Goals.put(desk.store, Goal("g", desk.books.mine!!, GoalBody("Bike", 500_00, monthly = 200_00)).also(desk.store::save), 400_00, DAY)
        assertEquals("only what is left", Obligation("Bike", 100_00), plan("2027-02").last())
    }

    @Test
    fun `a sheet of a loan keeps its sum, its terms and one planned payment`() {
        val a = Account("loan", desk.books.mine!!, "Loan", AccountType.LOAN)
        val terms = LoanBody("12", "annuity", "2027-01-20", months = 12)
        app.saveLoan(a, 100_000_00, terms, Source.From("my-card"))
        assertEquals(-100_000_00L, desk.balance("loan"))
        assertEquals(8_884_88L, desk.books.planned.single().body.amount)
        val id = desk.books.planned.single().id
        app.saveLoan(a, 90_000_00, terms.copy(next = "2027-02-20"), Source.From("my-card"))
        assertEquals("corrected by a statement", -90_000_00L, desk.balance("loan"))
        assertEquals("the same reminder", id to "2027-02-20", desk.books.planned.single().let { it.id to it.body.first })
        app.closeLoan(desk.books.account("loan")!!)
        assertTrue(desk.books.planned.isEmpty() && Loans.all(desk.books, DAY).isEmpty())
        app.saveLoan(Account("card", desk.books.mine!!, "Credit card", AccountType.LOAN), 5_000_00, null, null)
        assertTrue("only a sum", desk.books.planned.isEmpty() && desk.books.loan("card") == null)
    }

    @Test
    fun `more is paid than planned, and it ends sooner`() {
        owe(body = LoanBody("12", "annuity", "2027-01-20", payment = 8_884_88))
        remind()
        val x = app.coming.payments.next.single()
        val before = view().end!!
        app.coming.pay(x, desk.type("28884,88", app.coming.entry(x)))
        assertEquals("the interest stays, all the rest pays off", -100_000_00L + 27_884_88, desk.balance("loan"))
        assertTrue(view().end!! < before)
        assertEquals(8_884_88L, desk.books.planned.single().body.amount)
    }

    @Test
    fun `the payments end with the loan`() {
        owe(body = LoanBody("0", "annuity", "2027-01-20", months = 3))
        remind()
        assertEquals(listOf(33_333_34L, 33_333_34L, 33_333_32L), app.coming.payments.until(DAY.plusYears(3)).map { it.loan!!.sum })
        repeat(3) { app.coming.pay(app.coming.payments.next.single())!! }
        assertEquals(0L, desk.balance("loan"))
        assertTrue(app.coming.payments.next.isEmpty())
        assertEquals(1f, view().paid)
        assertNull(view().end)
        assertEquals("nothing was spent on it", 0L, Operations.spent(desk.books, Scope.MINE, "2027-01"))
    }

    @Test
    fun `the family's loan paid from my card is owed to me`() {
        owe(shared = true)
        remind()
        val x = app.coming.payments.next.single()
        app.coming.pay(x)!!
        assertEquals(-100_000_00L + 7_884_88, desk.balance("loan"))
        assertEquals("all of it, the interest too", 8_884_88L, desk.books.claim(Claim.BACK, desk.books.me))
        assertEquals(1000_00L, Operations.spent(desk.books, Scope.SHARED, "2027-01"))
        assertEquals(0L, Operations.spent(desk.books, Scope.MINE, "2027-01"))
        val part = desk.books.operation(x.operation)
        assertEquals(TxType.TRANSFER, part.first().type)
        val open = Entry.of(part, desk.books)!!
        assertEquals("7884,88" to "loan", open.amount to open.target)
        assertEquals("my own loan is not for common money", Missing.OTHER_LOAN, other())
    }

    private fun other(): Missing? {
        desk.store.save(Account("mine", desk.books.mine!!, "Mine", AccountType.LOAN))
        return desk.missing(desk.type("5", app.newEntry().inMode(Mode.TRANSFER)).copy(source = Source.From("common-card"), target = "mine"))
    }

    @Test
    fun `what if more`() {
        owe()
        val v = view()
        val monthly = v.whatIf(1_000_00, 0, Extra.SOONER)!!
        assertTrue(monthly.monthsLess > 0 && monthly.saved > 0)
        val smaller = v.whatIf(0, 30_000_00, Extra.SMALLER)!!
        assertEquals(0, smaller.monthsLess)
        assertTrue(smaller.nextSum < 8_884_88)
        assertTrue(v.whatIf(0, 30_000_00, Extra.SOONER)!!.saved > smaller.saved)
    }

    @Test
    fun `a payment that never ends it, and a card with no terms`() {
        owe(body = LoanBody("12", "annuity", "2027-01-20", payment = 1000_00))
        assertTrue(view().endless)
        assertNull(view().end)
        desk.store.save(LoanPlan("loan", LoanBody("12", "annuity", "2026-11-30", payment = 9000_00)))
        assertEquals("the next one from today", LocalDate.of(2027, 1, 30), view().next)
        val card = Desk("other")
        card.store.save(Account("card", card.books.mine!!, "Card", AccountType.LOAN))
        val plain = Loans.all(card.books, DAY).single()
        assertFalse(plain.hasTerms)
        assertFalse(plain.endless)
        assertEquals(BigDecimal("12"), view().percent)
    }
}
