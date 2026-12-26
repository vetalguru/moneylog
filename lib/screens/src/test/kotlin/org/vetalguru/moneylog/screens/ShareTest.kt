package org.vetalguru.moneylog.screens

import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.moneylog.client.BankLine
import org.vetalguru.moneylog.client.Every
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.TxType

/** What comes in and is no income: with no share for the family, or money back for a purchase. */
class ShareTest {
    private val desk = Desk()
    private val books get() = desk.books
    private fun promised() = books.claim(Claim.PLEDGE, books.me)
    private fun owed() = books.claim(Claim.BACK, books.me)
    private fun income(sum: String, category: String? = "salary") = desk.type(sum, desk.app.newEntry().inMode(Mode.INCOME)).copy(category = category)
    private fun back(sum: String, category: String = "groceries", whose: Whose = Whose.SHARED) = desk.type(sum, desk.app.newEntry().inMode(Mode.INCOME).asCame(Came.REFUND)).copy(category = category, whose = whose)
    private fun open(id: String) = Entry.of(books.operation(id), books)!!
    private fun spent(scope: Scope) = Operations.spent(books, scope, "2027-01")

    private var n = 0
    private fun line(sum: Long, text: String, mcc: Int = 0, daysAgo: Long = 0, account: String = "my-card"): BankLine {
        val at = DAY.minusDays(daysAgo).atTime(12, n++).toInstant(ZoneOffset.UTC).toEpochMilli()
        return BankLine("line-$n", books.account(account)!!.book, account, at, sum, text, mcc = mcc).also { desk.store.addBank(listOf(it)) }
    }
    private fun items() = Inbox(books, ZoneOffset.UTC).items()
    private fun guess() = (items().first().guess as Guess.New).entry

    @Test
    fun `the share is taken from the start and left out on request`() {
        assertTrue(income("1000").sharing)
        desk.put(income("1000"))
        assertEquals(400_00L, promised())
        val id = desk.put(income("500").copy(sharing = false))
        assertEquals("nothing more is promised", 400_00L, promised())
        assertEquals(1500_00L, desk.balance("my-card"))
        assertEquals(1, books.operation(id).size)
        assertTrue("the next one shares again", desk.app.record(income("1").copy(sharing = false))!!.sharing)
    }

    @Test
    fun `the tick is changed later, both ways`() {
        val id = desk.put(income("1000"))
        desk.app.record(open(id).copy(sharing = false))
        assertEquals(0L, promised())
        assertEquals(1, books.operation(id).size)
        assertFalse(open(id).sharing)
        desk.app.sharePercent = 50
        desk.app.record(open(id).copy(note = "still mine"))
        assertEquals(0L, promised())
        desk.app.record(open(id).copy(sharing = true))
        assertEquals(500_00L, promised())
    }

    @Test
    fun `an old income keeps its per cent`() {
        val id = desk.put(income("1000"))
        desk.app.sharePercent = 50
        assertEquals(40, open(id).share(books))
        desk.app.record(open(id).copy(party = "Work"))
        assertEquals(400_00L, promised())
    }

    @Test
    fun `a share that the family has got is not taken away silently`() {
        val id = desk.put(income("1000"))
        val to = Entry(DAY.toString(), Mode.TRANSFER, "400", source = Source.From("my-card"), target = "common-card")
        val transfer = desk.put(to)
        assertEquals(Missing.SHARE_PASSED, desk.missing(open(id).copy(sharing = false)))
        assertEquals(Missing.SHARE_PASSED, desk.missing(open(id).asCame(Came.REFUND).copy(category = "car", whose = Whose.MINE)))
        desk.app.record(open(id).copy(note = "a word"))
        desk.store.delete(transfer)
        desk.app.record(open(id).copy(sharing = false))
        assertEquals(0L, promised())
    }

    @Test
    fun `there is nothing to tick where nothing is shared`() {
        assertEquals(40, income("1").share(books))
        assertEquals(0, income("1").copy(source = Source.From("common-card")).share(books))
        assertEquals(0, income("1").copy(source = Source.Someone(desk.maria.id)).share(books))
        assertEquals(0, back("1").share(books))
        desk.app.sharePercent = 0
        assertEquals(0, income("1").share(books))
    }

    @Test
    fun `a planned income remembers that it is not shared`() {
        val e = income("1000").copy(date = DAY.plusDays(5).toString(), every = Every.MONTH)
        desk.app.record(e.copy(sharing = false))
        val x = desk.app.coming.payments.next.single()
        assertFalse(desk.app.coming.entry(x).sharing)
        assertEquals(1000_00L, Forecast(books, false, DAY, desk.app::plan).lines.first().change)
        assertEquals(1000_00L, YearPlan(books, false, 2027, DAY, desk.app::plan).totals[1].income)
        desk.store.delete(x.planned)
        desk.app.record(e)
        assertTrue(desk.app.coming.entry(desk.app.coming.payments.next.single()).sharing)
        assertEquals(600_00L, YearPlan(books, false, 2027, DAY, desk.app::plan).totals[1].income)
    }

    @Test
    fun `money back for my purchase makes it cheaper and is no income`() {
        desk.buy("500", Whose.MINE, "car")
        val id = desk.put(back("100", "car", Whose.MINE))
        assertEquals(TxType.REFUND, books.operation(id).single().type)
        assertEquals(400_00L, spent(Scope.MINE))
        assertEquals(-400_00L, desk.balance("my-card"))
        assertEquals(0L, promised())
        assertEquals(0L, Budget(books, false, "2027-01", DAY).income("2027-01"))
        val e = open(id)
        assertTrue(e.refund)
        desk.app.record(e.copy(amount = "150"))
        assertEquals(350_00L, spent(Scope.MINE))
    }

    @Test
    fun `money back for a family purchase lowers what the family owes`() {
        desk.buy("500")
        val id = desk.put(back("100"))
        assertEquals(400_00L, owed())
        assertEquals(400_00L, spent(Scope.SHARED))
        // Changing it does not count it twice.
        desk.app.record(open(id).copy(amount = "500"))
        assertEquals(0L, owed())
        assertEquals(0L, books.claim(Claim.BORROW, books.me))
        desk.app.record(open(id).copy(amount = "100"))
        assertEquals(400_00L, owed())
        // To my own purchase and back.
        desk.app.record(open(id).copy(whose = Whose.MINE))
        assertEquals(500_00L, owed())
        assertEquals(-100_00L, spent(Scope.MINE))
    }

    @Test
    fun `money back into a common account and in dollars`() {
        val common = desk.app.pickSource(back("100"), Source.From("common-card"))
        val id = desk.put(common)
        assertEquals("groceries", books.operation(id).single().lines.last().acc.id)
        assertEquals(100_00L, desk.balance("common-card"))
        val usd = desk.app.pickSource(back("10"), desk.dollars()).copy(rate = "40")
        assertEquals(Missing.HRYVNIAS_ONLY, desk.missing(usd))
        desk.put(usd.copy(whose = Whose.MINE))
        assertEquals(-400_00L, spent(Scope.MINE))
    }

    @Test
    fun `an income that was a cancellation is made right`() {
        desk.buy("500", Whose.MINE, "car")
        val id = desk.put(income("100", "other-income"))
        desk.app.record(open(id).asCame(Came.REFUND).copy(category = "car", whose = Whose.MINE))
        assertEquals(0L, promised())
        assertEquals(400_00L, spent(Scope.MINE))
        assertEquals(1, books.operation(id).size)
    }

    @Test
    fun `a refund does not wait for another day and does not repeat`() {
        val e = income("100").copy(every = Every.MONTH).asCame(Came.REFUND).copy(category = "car", date = DAY.plusDays(1).toString())
        assertFalse(desk.app.isLater(e))
        desk.app.record(e)
        assertTrue(books.planned.isEmpty())
        assertEquals(null, e.inMode(Mode.EXPENSE).purchase)
        assertFalse(e.inMode(Mode.EXPENSE).refund)
    }

    @Test
    fun `a cancellation from the bank belongs to its purchase`() {
        val id = desk.buy("5034", Whose.SHARED, "car", party = "FUEL 12")
        line(1_023_58, "Скасування. FUEL 7", 5541)
        val e = guess()
        assertTrue(e.refund)
        assertEquals(listOf("car", Whose.SHARED, id, "FUEL 7"), listOf(e.category, e.whose, e.purchase, e.party))
        desk.put(e)
        assertTrue(items().isEmpty())
        assertEquals(4_010_42L, owed())
        assertEquals(0L, promised())
        val row = Operations.rows(books, Scope.MINE).single { it.id == id }
        assertEquals(4_010_42L to false, row.back to row.returned)
        // The rest comes back too: there is nothing for the family to return.
        line(4_010_42, "Повернення: FUEL", 5541)
        desk.put(guess())
        assertEquals(0L, owed())
        assertEquals(0L, Operations.rows(books, Scope.MINE).single { it.id == id }.back)
    }

    @Test
    fun `a cancellation waits under its purchase`() {
        val spent = line(-5_034_00, "FUEL", 5541)
        val other = line(-95_00, "Coffee", 5814)
        val back = line(1_023_58, "Скасування. FUEL", 5541)
        assertEquals(listOf(other.id, spent.id, back.id), items().map { it.line.id })
        val e = (items().last().guess as Guess.New).entry
        assertEquals("by the kind of shop", "car", e.category)
        assertEquals(Whose.MINE, e.whose)
        desk.app.record((items()[1].guess as Guess.New).entry.copy(whose = Whose.SHARED))
        assertEquals("as the purchase was", Whose.SHARED, (items().single { it.line.id == back.id }.guess as Guess.New).entry.whose)
    }

    @Test
    fun `what is not a refund stays an income`() {
        line(1_000_00, "Employer")
        assertFalse(guess().refund)
        line(200_00, "Повернення боргу", 4829, account = "my-cash")
        assertFalse("a person returns a debt", guess().refund)
        desk.buy("300", Whose.MINE, "home", party = "Paint shop")
        line(50_00, "Paint shop", 5200)
        assertTrue("a shop sends money only back", items().map { (it.guess as Guess.New).entry }.single { it.party == "Paint shop" }.refund)
    }

    @Test
    fun `of a split receipt the person says which part came back`() {
        val e = desk.type("500").copy(category = "groceries", whose = Whose.SPLIT, own = "100", party = "Market")
        desk.put(e)
        line(50_00, "Refund: Market", 5411)
        assertTrue(guess().refund)
        assertEquals(Missing.CATEGORY, desk.missing(guess()))
    }

    @Test
    fun `the words of banks`() {
        for (s in listOf("Скасування. FUEL", "Повернення FUEL", "Возврат: FUEL", "Refund FUEL", "Cancellation of FUEL", "Повернення коштів. FUEL")) assertEquals(s, "FUEL", Refunds.shop(s))
        for (s in listOf("FUEL", "Returnables Ltd", "Employer")) assertEquals(s, Refunds.shop(s))
        assertEquals("", Refunds.shop("Скасування"))
    }
}
