package org.vetalguru.moneylog.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.client.BankLine
import org.vetalguru.moneylog.client.Every
import org.vetalguru.moneylog.client.Goal
import org.vetalguru.moneylog.client.GoalBody
import org.vetalguru.moneylog.client.LoanBody
import org.vetalguru.moneylog.client.Planned
import org.vetalguru.moneylog.client.PlannedBody
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.TxType

/** A family does not pay: someone of it does, and gets the money back. */
class PayersTest {
    private val d = Desk()
    private val common = Source.From("common-card")
    private val maria get() = Source.Someone(d.maria.id)

    @Test
    fun `a family purchase leaves my card at once and stands in my list`() {
        d.earn("5000")
        d.buy("2400", category = "children")
        assertEquals(2600_00L, d.balance("my-card"))
        val row = Operations.rows(d.books, Scope.MINE).single { it.type == TxType.EXPENSE }
        assertEquals(listOf(2400_00L, 2400_00L, Whose.SHARED, false), listOf(row.amount, row.back, row.whose, row.returned))
        assertEquals("it is no spending of mine", 0L, Operations.spent(d.books, Scope.MINE, "2027-01"))
        assertEquals(2400_00L, Operations.spent(d.books, Scope.SHARED, "2027-01"))
    }

    @Test
    fun `the family returns the oldest first`() {
        fun buy(sum: String, day: String, e: Entry = d.type(sum)) = d.put(e.copy(category = "children", date = day))
        val first = buy("300", "2027-01-02")
        val second = buy("500", "2027-01-05")
        val split = buy("", "2027-01-07", d.type("1000").copy(whose = Whose.SPLIT, own = "400"))
        d.buy("50", Whose.MINE, "cafe")
        d.buy("70", from = maria)
        fun marks() = Operations.rows(d.books, Scope.MINE).filter { it.back > 0 }.associate { it.id to it.returned }
        assertEquals(mapOf(first to false, second to false, split to false), marks())
        val back = d.type("450", d.app.newEntry().inMode(Mode.TRANSFER)).copy(source = common, target = "my-card")
        d.put(back)
        assertEquals(mapOf(first to true, second to false, split to false), marks())
        d.put(back.copy(amount = "950"))
        assertEquals(mapOf(first to true, second to true, split to true), marks())
        assertEquals(400_00L to 600_00L, Operations.rows(d.books, Scope.MINE).single { it.id == split }.let { it.amount to it.back })
        assertEquals(4, Operations.rows(d.books, Scope.MINE).count { it.type == TxType.EXPENSE })
    }

    @Test
    fun `a common account is not offered and does not pay`() {
        assertTrue(Catalog.paying(d.books).all { it.book == d.books.mine })
        val e = d.type("742").copy(category = "groceries", source = common)
        assertEquals(Missing.PAYER, d.missing(e))
        assertNull(d.app.record(e))
        assertEquals(listOf("my-card", "my-cash"), Catalog.paying(d.books, e).map { it.id })
        // After a transfer from it, or an income to it, the next purchase starts from my card.
        val transfer = d.type("5", d.app.newEntry().inMode(Mode.TRANSFER)).copy(source = common, target = "envelope-uah")
        d.app.record(transfer)
        assertEquals(Source.From("my-card"), d.app.newEntry().source)
        assertEquals(Source.From("my-card"), d.app.inMode(transfer, Mode.EXPENSE).source)
        assertEquals("an income may come to it", common, d.app.inMode(transfer, Mode.INCOME).source)
    }

    @Test
    fun `an old purchase from it opens, changes and counts as before`() {
        val id = d.fromCommon(742_00)
        val mine = d.fromCommon(95_00, Whose.MINE, "cafe")
        assertEquals(-837_00L, d.balance("common-card"))
        val e = Entry.of(d.books.operation(id), d.books)!!
        assertEquals(common, e.source)
        assertTrue("it is still offered here", Catalog.paying(d.books, e).any { it.id == "common-card" })
        d.app.record(e.copy(amount = "800"))
        assertEquals(-895_00L, d.balance("common-card"))
        assertEquals(800_00L, Operations.spent(d.books, Scope.SHARED, "2027-01"))
        assertEquals(95_00L, d.books.claim(Claim.BORROW, d.books.me))
        assertEquals("not my money, so not in my list", listOf(mine), Operations.rows(d.books, Scope.MINE).map { it.id })
        // It can be put right: I paid. It cannot be put on another common account.
        assertEquals(Missing.PAYER, d.missing(e.copy(source = Source.From("envelope-uah"))))
        d.app.record(e.copy(source = Source.From("my-card")))
        assertEquals(742_00L, d.books.claim(Claim.BACK, d.books.me))
        // A transfer does not turn into such a purchase.
        val moved = d.put(d.type("5", d.app.newEntry().inMode(Mode.TRANSFER)).copy(source = common, target = "envelope-uah"))
        assertEquals(Missing.PAYER, d.missing(Entry.of(d.books.operation(moved), d.books)!!.copy(mode = Mode.EXPENSE, category = "cafe")))
    }

    @Test
    fun `a payment planned from it counts ahead, and asks who paid`() {
        val body = PlannedBody("2027-01-20", Every.MONTH, mode = "expense", amount = 450_00, source = "common-card", category = "bills", whose = "shared")
        d.store.save(Planned("rent", body))
        assertEquals(-450_00L, d.app.coming.forecast(shared = true).lines.first().change)
        val x = d.app.coming.payments.next.single()
        val e = d.app.coming.entry(x)
        assertNull(d.app.coming.pay(x, e))
        assertEquals(Missing.PAYER, d.missing(e))
        checkNotNull(d.app.coming.pay(x, e.copy(source = maria)))
        assertEquals(450_00L, d.books.claim(Claim.BACK, d.maria.id))
    }

    @Test
    fun `what the bank says of a common account is recorded as it was`() {
        d.store.addBank(listOf(BankLine("b", d.books.family!!, "common-card", 1_798_000_000_000, -90_00, "Shop", 5411)))
        val guess = Inbox(d.books).items().single().guess as Guess.New
        d.app.record(guess.entry)
        assertEquals(-90_00L, d.balance("common-card"))
        assertTrue(Inbox(d.books).items().isEmpty())
    }

    @Test
    fun `the family's loan is paid by someone`() {
        d.store.save(Account("loan", d.books.family!!, "Fridge", AccountType.LOAN))
        val loan = d.books.account("loan")!!
        d.app.saveLoan(loan, 10_000_00, LoanBody("12", "annuity", "2027-01-20", months = 10), maria)
        val x = d.app.coming.payments.next.single()
        assertEquals("the first payment", 1_055_82L, x.loan!!.sum)
        assertEquals(Missing.PAYER, d.missing(d.app.coming.entry(x).copy(source = common)))
        checkNotNull(d.app.coming.pay(x))
        assertEquals("all of it, the interest too", 1_055_82L, d.books.claim(Claim.BACK, d.maria.id))
        assertEquals(-10_000_00L + 955_82, d.balance("loan"))
        assertEquals(100_00L, Operations.spent(d.books, Scope.SHARED, "2027-01"))
        val part = Entry.of(d.books.operation(x.operation), d.books)!!
        assertEquals(listOf(maria, "loan", "955,82"), listOf(part.source, part.target, part.amount))
        val own = Account("mine", d.books.mine!!, "Mine", AccountType.LOAN).also(d.store::save)
        assertEquals(Missing.OTHER_LOAN, d.missing(part.copy(id = null, target = own.id)))
    }

    @Test
    fun `a goal in dollars without dollars of my own is paid in hryvnias`() {
        val goal = Goal("trip", d.books.family!!, GoalBody("Trip", 100_00, Currency.USD))
        val none = Goals.entry(d.books, goal, d.app.newEntry())
        assertEquals("" to Source.From("my-card"), none.amount to none.source)
        d.app.record(d.type("44", d.app.newEntry().inMode(Mode.TRANSFER)).copy(source = Source.From("envelope-uah"), target = "envelope-usd", received = "1"))
        assertEquals("4400", Goals.entry(d.books, goal, d.app.newEntry()).amount)
        d.store.save(Account("usd", d.books.mine!!, "Dollars", AccountType.CASH, Currency.USD))
        val e = Goals.entry(d.books, goal, d.app.newEntry())
        assertEquals(listOf("100", Source.From("usd"), "44"), listOf(e.amount, e.source, e.rate))
        assertFalse(e.paidByFamily(d.books))
    }
}
