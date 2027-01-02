package org.vetalguru.moneylog.screens

import java.math.BigDecimal
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.client.Every
import org.vetalguru.moneylog.client.FakeMono
import org.vetalguru.moneylog.client.Mono
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Facts
import org.vetalguru.moneylog.core.Rate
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
        assertEquals(449_80L, desk.books.claim(Claim.BACK, desk.books.me))
    }

    @Test
    fun `two equal purchases that differ are not guessed between`() {
        val a = desk.buy("95")
        val b = desk.buy("95", category = "cafe")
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
    fun `those with nothing to tell them apart go to the lines one to one`() {
        val all = setOf(desk.buy("95"), desk.buy("95"))
        mono.line("uah", "a", NOON - 100, -95_00, "Coffee")
        mono.line("uah", "b", NOON, -95_00, "Coffee")
        mono.line("uah", "c", NOON + 100, -95_00, "Coffee")
        time += 200
        connect()
        val (third, second, first) = items()
        assertEquals(all, listOf(first, second).map { (it.guess as Guess.Recorded).operation.id }.toSet())
        assertTrue("one more than was recorded", third.guess is Guess.New)
        assertTrue("so it is for the person to see which", desk.app.clear(items()).isEmpty())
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
        assertEquals(12_800_00L, desk.books.claim(Claim.PLEDGE, desk.books.me))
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
        val rent = desk.type("450").copy(category = "home", whose = Whose.MINE, source = Source.From("my-card"), date = DAY.plusDays(1).toString(), every = Every.MONTH)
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
        val rent = desk.type("450").copy(category = "home", whose = Whose.MINE, source = Source.From("my-card"), date = DAY.plusDays(1).toString(), every = Every.MONTH)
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

    private fun statements() = mono.asked.filter { "statement" in it }.map { p -> p.split('/').takeLast(3).let { Triple(it[0], it[1].toLong(), it[2].toLong()) } }
    private fun link() = bank.state.links.single()
    private fun sortAll() = items().forEach { i -> (i.guess as Guess.New).let { checkNotNull(desk.app.record(it.entry.copy(category = it.entry.category ?: "other"))) } }

    @Test
    fun `the newest come first, and it goes back to the chosen day and no further`() {
        for (d in 0..200) mono.line("uah", "d$d", NOON - d * DAY_S, -100L - d)
        connect(NOON - 100 * DAY_S)
        assertEquals(NOON, desk.books.bank.maxOf { it.at } / 1000)
        assertTrue(bank.state.behind)
        assertEquals("four months of 31 days", 3, link().requests)
        minutes(8)
        assertFalse(link().isLoading)
        assertEquals(0, link().requests)
        assertEquals("nothing of before the day", 101, desk.books.bank.size)
        assertTrue(statements().all { it.second >= NOON - 100 * DAY_S })
    }

    @Test
    fun `an earlier day brings what is missing, and what was dealt with stays`() {
        for (d in 0..59) mono.line("uah", "d$d", NOON - d * DAY_S, -100L - d, "Shop $d", 5411)
        connect(NOON - 10 * DAY_S)
        minutes(6)
        val (kept, skipped) = items().let { it[2] to it[3] }
        desk.app.record((kept.guess as Guess.New).entry)
        desk.app.skip(skipped.line)
        val before = desk.books.bank.filter { it.id in setOf(kept.line.id, skipped.line.id) }.toSet()
        val asked = statements().size
        bank.link("uah", "my-card", NOON - 50 * DAY_S)
        minutes(8)
        assertEquals(51, desk.books.bank.size)
        assertEquals("not read again", true, statements().drop(asked).none { it.second < NOON - 10 * DAY_S && it.third > NOON - 9 * DAY_S })
        assertEquals(before, desk.books.bank.filter { it.tx != null || it.skip }.toSet())
        assertEquals(49, items().size)
        assertEquals(1, Operations.rows(desk.books).size)

        // A later day takes nothing away, and the way back to the earlier one is short.
        bank.link("uah", "my-card", NOON - 5 * DAY_S)
        minutes(6)
        assertEquals(51, desk.books.bank.size)
        assertFalse(link().isLoading)
        bank.link("uah", "my-card", NOON - 50 * DAY_S)
        assertFalse("it is all here", link().isLoading)
    }

    @Test
    fun `an app that was closed goes on from where it was`() {
        for (d in 0..299) mono.line("uah", "d$d", NOON - d * DAY_S, -100L - d)
        connect(NOON - 299 * DAY_S)
        minutes(3)
        val have = link().have
        assertTrue(link().isLoading)
        val asked = mono.asked.size
        time += 90 * 60
        mono.line("uah", "late", time - 60, -777)
        val again = Desk("phone", start = false, outside = Outside(mono = { Mono(it, mono.url) }, clock = { time }), before = desk)
        assertEquals(have, again.app.bank.state.links.single().have)
        repeat(20) {
            time += 60
            again.app.bank.tick()
            if (it == 0) assertTrue("what is new does not wait for what is old", again.books.bank.any { l -> l.amount == -777L })
        }
        assertFalse(again.app.bank.state.links.single().isLoading)
        assertEquals(301, again.books.bank.size)
        assertTrue("not from the beginning", mono.asked.size - asked < 14)
    }

    @Test
    fun `a connection of an older version goes on, and may start earlier`() {
        for (d in 0..59) mono.line("uah", "d$d", NOON - d * DAY_S, -100L - d)
        bank.connect(FakeMono.TOKEN)
        val since = NOON - 20 * DAY_S
        // As 0.7 kept it, in the middle of its way from the first day on.
        desk.prefs["mono_links"] = listOf("uah", "my-card", since, NOON - 15 * DAY_S, "", 0).joinToString("\t")
        val again = Desk("phone", start = false, outside = Outside(mono = { Mono(it, mono.url) }, clock = { time }), before = desk).app.bank
        assertFalse(again.state.links.single().isLoading)
        fun minutes(n: Int) = repeat(n) {
            time += 60
            again.tick()
        }
        minutes(3)
        assertEquals("from three days before it", 19, desk.books.bank.size)
        again.link("uah", "my-card", NOON - 59 * DAY_S)
        minutes(8)
        assertEquals("the one that 0.7 had read is not asked for", 59, desk.books.bank.size)
    }

    @Test
    fun `older purchases do not lower a balance that was typed`() {
        for (d in 0..59) mono.line("uah", "d$d", NOON - d * DAY_S, -100_00L, "Shop $d", 5411)
        desk.clock = NOON * 1000 + 1
        Accounts.count(desk.store, desk.books.account("my-card")!!, 5000_00, Rate.BASE, DAY.toString())
        connect(NOON - 10 * DAY_S)
        minutes(3)
        sortAll()
        assertEquals(5000_00L, desk.balance("my-card"))
        assertTrue(Accounts.holds(desk.books, "my-card", link().have * 1000))
        bank.link("uah", "my-card", NOON - 50 * DAY_S)
        minutes(8)
        sortAll()
        assertEquals(51, Operations.rows(desk.books).count { it.type == TxType.EXPENSE })
        assertEquals(5000_00L, desk.balance("my-card"))
    }

    @Test
    fun `nor one that an older version wrote`() {
        for (d in 0..59) mono.line("uah", "d$d", NOON - d * DAY_S, -100_00L, "Shop $d", 5411)
        connect(NOON - 10 * DAY_S)
        minutes(3)
        sortAll()
        // 0.5 kept no more than the sum, here typed when all of that was recorded.
        val card = desk.books.account("my-card")!!
        desk.store.save(desk.store.rules().opening(Facts("start", DAY.toString()), card.ref, 6100_00))
        assertEquals(5000_00L, desk.balance("my-card"))
        bank.link("uah", "my-card", NOON - 50 * DAY_S)
        assertEquals("nothing changes by itself", 5000_00L, desk.balance("my-card"))
        assertTrue("it may still be wrong", Accounts.startsWrong(desk.books, "my-card"))
        minutes(8)
        assertEquals(40, items().size)
        sortAll()
        assertEquals(5000_00L, desk.balance("my-card"))
        assertEquals("the older were there before the start", 10_100_00L, desk.books.operations.single { it.type == TxType.OPENING }.lines.first().amount)
        // What is bought now lowers it as ever.
        mono.line("uah", "new", time, -50_00, "Shop", 5411)
        minutes(6)
        sortAll()
        assertEquals(4950_00L, desk.balance("my-card"))
    }

    @Test
    fun `nor one in dollars`() {
        mono.line("usd", "a", NOON - 30 * DAY_S, -20_00, "Shop", 5411)
        desk.store.save(Account("my-usd", desk.books.mine!!, "Dollars", AccountType.CARD, Currency.USD))
        val rate = Rate(Currency.USD, BigDecimal("44.05"))
        desk.store.save(desk.store.rules().opening(Facts("start", DAY.toString()), desk.books.account("my-usd")!!.ref, 100_00, rate))
        bank.connect(FakeMono.TOKEN)
        bank.link("usd", "my-usd", NOON - 40 * DAY_S)
        minutes(8)
        val e = (one().guess as Guess.New).entry
        desk.app.record(e.copy(rate = "44,05"))
        assertEquals(100_00L, desk.balance("my-usd"))
        assertEquals(120_00L to 5286_00L, desk.books.operations.single { it.type == TxType.OPENING }.lines.first().let { it.amount to it.value })
    }

    @Test
    fun `what came from a file is not brought once more`() {
        val text = "Дата;Опис;Сума\n05.12.2026 10:00:00;Кава;-95,00\n05.12.2026 10:00:00;Кава;-95,00\n06.12.2026 10:00:00;Хліб;-40,00\n"
        desk.app.statements.take(Statement.of(text.toByteArray()), mapOf("" to desk.books.account("my-card")!!))
        fun at(day: Int) = LocalDate.of(2026, 12, day).atTime(10, 0).atZone(ZoneId.systemDefault()).toEpochSecond()
        mono.line("uah", "a", at(5), -95_00, "Coffee")
        mono.line("uah", "b", at(5) + 1, -95_00, "Coffee")
        mono.line("uah", "c", at(5) + 2, -95_00, "Coffee")
        mono.line("uah", "d", at(6), -40_00, "Bread")
        connect(at(1))
        minutes(8)
        assertEquals("the third coffee alone is new", 4, desk.books.bank.size)
        assertEquals(1, desk.books.bank.count { !it.isFromFile })
    }

    @Test
    fun `another account takes only what was not dealt with`() {
        for (d in 0..3) mono.line("uah", "d$d", NOON - d * DAY_S, -100L - d, "Shop $d", 5411)
        connect()
        minutes(2)
        val (a, b) = items()
        desk.app.record((a.guess as Guess.New).entry)
        desk.app.skip(b.line)
        bank.link("uah", "common-card", NOON - 10 * DAY_S)
        minutes(3)
        assertEquals(4, desk.books.bank.size)
        assertEquals(listOf("common-card", "common-card"), items().map { it.line.account })
        assertEquals(setOf("my-card"), desk.books.bank.filter { it.tx != null || it.skip }.map { it.account }.toSet())
    }

    @Test
    fun `a day chosen while the bank is answering is not lost`() {
        val jobs = ArrayList<Runnable>()
        val slow = BankModel(desk.store, desk.prefs, { jobs += it }, {}, { Mono(it, mono.url) }) { time }
        fun run() = jobs.toList().also { jobs.clear() }.forEach { it.run() }
        for (d in 0..59) mono.line("uah", "d$d", NOON - d * DAY_S, -100L - d)
        slow.connect(FakeMono.TOKEN)
        run()
        slow.link("uah", "my-card", NOON - 5 * DAY_S)
        slow.link("uah", "my-card", NOON - 40 * DAY_S)
        run()
        assertEquals(NOON - 40 * DAY_S, slow.state.links.single().since)
        repeat(9) {
            time += 60
            slow.tick()
            run()
        }
        assertEquals(41, desk.books.bank.size)
        time += 400
        slow.tick()
        slow.disconnect()
        run()
        assertTrue("nor is it connected again", slow.state.links.isEmpty())
    }
}
