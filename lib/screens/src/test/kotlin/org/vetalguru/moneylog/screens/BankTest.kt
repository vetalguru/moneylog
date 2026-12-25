package org.vetalguru.moneylog.screens

import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.vetalguru.moneylog.client.FakeMono
import org.vetalguru.moneylog.client.Mono
import org.vetalguru.moneylog.core.TxType

private const val DAY_S = 86_400L
private val NOON = DAY.atTime(12, 0).toEpochSecond(ZoneOffset.UTC)

class BankTest {
    @get:Rule
    val mono = FakeMono()

    private var time = NOON
    private val desk = Desk("phone", outside = Outside(mono = { Mono(it, mono.url) }, clock = { time }))
    private val bank get() = desk.app.bank
    private fun items() = Inbox(desk.books, ZoneOffset.UTC).items()
    private fun one() = items().single()

    private fun connect(since: Long = NOON - 10 * DAY_S) {
        bank.connect(FakeMono.TOKEN)
        bank.link("uah", "my-card", since)
    }

    // The next minute, as many times as it takes.
    private fun minutes(n: Int = 1) = repeat(n) {
        time += 60
        bank.tick()
    }

    @Test
    fun `a token shows the accounts, and a wrong one says so`() {
        bank.connect("wrong")
        assertEquals(BankProblem.BAD_TOKEN, bank.state.problem)
        assertFalse(bank.state.connected)
        bank.connect(" ${FakeMono.TOKEN} ")
        assertNull(bank.state.problem)
        assertTrue(bank.state.connected)
        // Zlotys are not a currency of the books.
        assertEquals(listOf("uah" to "1234", "usd" to ""), bank.state.accounts.map { it.id to it.card })
        assertFalse("the token stays out of the copy", FakeMono.TOKEN in desk.app.copyText())
        bank.disconnect()
        assertEquals(BankState(), bank.state)
    }

    @Test
    fun `a year with more than a page a month comes whole, a request a minute`() {
        repeat(1300) { mono.line("uah", "m$it", NOON - 300 * DAY_S + it * 60, -100L - it) }
        repeat(20) { mono.line("uah", "n$it", NOON - it * DAY_S, -5L - it) }
        connect(NOON - 330 * DAY_S)
        bank.tick()
        val first = mono.asked.count { "statement" in it }
        bank.tick()
        assertEquals("not twice in a minute", first, mono.asked.count { "statement" in it })
        minutes(30)
        assertFalse(bank.state.behind)
        assertEquals(1320, desk.books.bank.size)
        val asked = mono.asked.size
        minutes(10)
        assertTrue("once in five minutes is enough", mono.asked.size - asked in 1..2)
        // What was bought today comes later, and nothing twice.
        mono.line("uah", "late", time, -777)
        minutes(5)
        assertEquals(1321, desk.books.bank.size)
    }

    @Test
    fun `no network and a busy bank only mean later`() {
        mono.line("uah", "a", NOON - 60, -450_00, "Market")
        mono.status = 429
        bank.connect(FakeMono.TOKEN)
        assertFalse(bank.state.connected)
        mono.status = 200
        bank.connect(FakeMono.TOKEN)
        mono.status = 500
        bank.link("uah", "my-card", NOON - DAY_S)
        assertEquals(BankProblem.UNREACHABLE, bank.state.problem)
        val asked = mono.asked.size
        minutes(4)
        assertEquals("a bank in trouble is not pressed", asked, mono.asked.size)
        mono.status = 403
        mono.page = "<html>403 Forbidden</html>"
        minutes()
        assertEquals("a blocked address is not a wrong token", BankProblem.UNREACHABLE, bank.state.problem)
        mono.status = 200
        mono.page = null
        minutes(5)
        assertNull(bank.state.problem)
        assertEquals(1, items().size)
    }

    @Test
    fun `what was typed by hand is found, not doubled`() {
        val id = desk.buy("450")
        mono.line("uah", "a", NOON - DAY_S, -450_00, "Market 12", 5411)
        connect()
        val item = one()
        assertEquals(id, (item.guess as Guess.Recorded).operation.id)
        val undo = desk.app.join(item.line, id)
        assertTrue(items().isEmpty())
        assertEquals("the place comes from the bank", "Market 12", desk.books.operation(id).first().party)
        assertEquals(-450_00L, desk.balance("my-card"))
        undo()
        assertEquals("", desk.books.operation(id).first().party)
        assertEquals(1, items().size)
    }

    @Test
    fun `a rounded sum is asked about and then made exact`() {
        val id = desk.buy("450")
        mono.line("uah", "a", NOON, -449_80, "Market")
        connect()
        val item = one()
        assertEquals(listOf(id), (item.guess as Guess.Similar).operations.map { it.id })
        desk.app.join(item.line, id)
        assertEquals(-449_80L, desk.balance("my-card"))
        assertEquals(449_80L, desk.books.claim(org.vetalguru.moneylog.core.Claim.BACK, desk.books.me))
    }

    @Test
    fun `two equal purchases are not guessed between`() {
        val a = desk.buy("95")
        val b = desk.buy("95")
        mono.line("uah", "a", NOON - 100, -95_00, "Coffee")
        mono.line("uah", "b", NOON, -95_00, "Coffee")
        connect()
        val (second, first) = items()
        assertEquals(setOf(a, b), (first.guess as Guess.Similar).operations.map { it.id }.toSet())
        desk.app.join(first.line, a)
        assertEquals("one is taken, so the other is it", b, (one().guess as Guess.Recorded).operation.id)
        desk.app.join(second.line, b)
        assertTrue(items().isEmpty())
    }

    @Test
    fun `a known shop needs one tap, a new one a category`() {
        desk.buy("100", Whose.SHARED, "home", party = "Paint shop 7")
        mono.line("uah", "a", NOON - 5 * DAY_S, -320_00, "PAINT SHOP 12", 5411)
        connect()
        val g = one().guess as Guess.New
        assertTrue(g.known)
        assertEquals("home", g.entry.category)
        assertEquals(Whose.SHARED, g.entry.whose)
        desk.app.record(g.entry)
        assertTrue(items().isEmpty())
        assertEquals(-420_00L, desk.balance("my-card"))
        assertEquals("2027-01-10", desk.books.operations.last().date)

        // Deleted by mistake: the bank still knows about it.
        desk.store.delete(desk.books.bank.single().tx!!)
        assertEquals(1, items().size)

        mono.line("uah", "b", time, -60_00, "Somewhere", 5812)
        mono.line("uah", "c", time, -61_00, "Elsewhere", 1234)
        minutes(6)
        val fresh = items().map { it.guess }.filterIsInstance<Guess.New>().filterNot { it.known }
        assertEquals(setOf("cafe", null), fresh.map { it.entry.category }.toSet())
        assertEquals(Missing.CATEGORY, desk.missing(fresh.single { it.entry.category == null }.entry))
    }

    @Test
    fun `money to oneself and from a cash machine is a transfer`() {
        desk.store.save(desk.books.account("my-card")!!.copy(id = "second", name = "Second"))
        mono.line("uah", "a", NOON, -1000_00, "To my other card", 4829)
        mono.line("usd", "b", NOON + 5, 1000_00, "From my card", 4829)
        mono.line("uah", "c", NOON - DAY_S, -2000_00, "ATM", 6011)
        connect()
        minutes()
        bank.link("usd", "second", NOON - 10 * DAY_S)
        minutes(6)
        val (self, machine) = items()
        for (x in listOf(self, machine)) desk.app.record((x.guess as Guess.Transfer).entry)
        assertTrue(items().isEmpty())
        assertEquals(1000_00L, desk.balance("second"))
        assertEquals(2000_00L, desk.balance("my-cash"))
        assertEquals(-3000_00L, desk.balance("my-card"))
        assertEquals(setOf(TxType.TRANSFER), desk.books.operations.map { it.type }.toSet())
        assertEquals("one transfer, two statements", 2, desk.books.bank.count { it.tx == desk.books.operations.first().id })
    }

    @Test
    fun `what needs no record is set aside, an income asks what it is`() {
        mono.line("uah", "a", NOON, 1, "Card check")
        mono.line("uah", "b", NOON - 60, 32_000_00, "Employer")
        connect()
        val (check, pay) = items()
        val undo = desk.app.skip(check.line)
        assertEquals(1, items().size)
        undo()
        assertEquals(2, items().size)
        val e = (pay.guess as Guess.New).entry
        assertEquals(Mode.INCOME, e.mode)
        desk.app.record(e.copy(category = "salary"))
        assertEquals(12_800_00L, desk.books.claim(org.vetalguru.moneylog.core.Claim.PLEDGE, desk.books.me))
    }

    @Test
    fun `a held sum that settles for another one is asked about again`() {
        mono.line("uah", "a", NOON, -500_00, "Fuel", 5541, hold = true)
        connect()
        desk.app.record((one().guess as Guess.New).entry)
        mono.line("uah", "a", NOON, -480_00, "Fuel", 5541)
        minutes(6)
        val line = desk.books.bank.single()
        assertEquals(-480_00L, line.amount)
        assertFalse(line.hold)
        val again = one()
        assertEquals(500_00L, (again.guess as Guess.Recorded).operation.amount)
        desk.app.join(again.line, line.tx!!)
        assertTrue(items().isEmpty())
        assertEquals(-480_00L, desk.balance("my-card"))
    }

    @Test
    fun `a planned payment in the statement is paid by it, once`() {
        val rent = desk.type("450").copy(category = "home", whose = Whose.MINE, source = Source.From("my-card"), date = DAY.plusDays(1).toString(), every = org.vetalguru.moneylog.client.Every.MONTH)
        desk.app.record(rent)
        mono.line("uah", "rent", NOON, -498_70, description = "KVARTPLATA")
        connect()
        minutes(2)
        val g = one().guess as Guess.New
        assertTrue(g.known)
        assertEquals("home" to "498,7", g.entry.category to g.entry.amount)
        checkNotNull(desk.app.record(g.entry))
        assertTrue(items().isEmpty())
        assertEquals("the next one is in a month", DAY.plusDays(1).plusMonths(1), desk.app.coming.payments.next.single().date)
        assertEquals(1, Operations.rows(desk.books).size)
    }

    @Test
    fun `confirmed first for another sum, then the bank brings it`() {
        val rent = desk.type("450").copy(category = "home", whose = Whose.MINE, source = Source.From("my-card"), date = DAY.plusDays(1).toString(), every = org.vetalguru.moneylog.client.Every.MONTH)
        desk.app.record(rent)
        val x = desk.app.coming.payments.next.single()
        desk.app.coming.pay(x, desk.type("500", desk.app.coming.entry(x)))
        mono.line("uah", "rent", NOON, -512_30, description = "KVARTPLATA")
        connect()
        minutes(2)
        val g = one().guess as Guess.Similar
        desk.app.join(one().line, g.operations.single().id)
        assertEquals("the bank knows the exact sum", 512_30L, Operations.rows(desk.books).single().amount)
        assertTrue(items().isEmpty())
    }
}
