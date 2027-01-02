package org.vetalguru.moneylog.screens

import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.vetalguru.moneylog.client.FakeMono
import org.vetalguru.moneylog.client.Mono
import org.vetalguru.moneylog.core.Rate
import org.vetalguru.moneylog.core.TxType

private const val DAY_S = 86_400L

// The app's day is later, or what is bought on the days after it would only be planned.
private val START_DAY = DAY.minusDays(8)
private val NOON = START_DAY.atTime(12, 0).toEpochSecond(ZoneOffset.UTC)

/** What the books say beside what the bank says, and why they differ. The bank is made up. */
class BankCheckTest {
    @get:Rule
    val mono = FakeMono()

    private var time = NOON
    private val desk = Desk("phone", outside = Outside(mono = { Mono(it, mono.url) }, clock = { time }))
    private val bank get() = desk.app.bank
    private fun items() = Inbox(desk.books, ZoneOffset.UTC).items()

    private fun check() =
        BankCheck.of(desk.books, desk.books.account("my-card")!!, bank.state.accounts.first(), bank.state.links.first(), desk.store.bankBalances(), ZoneOffset.UTC)

    private fun minutes(n: Int) = repeat(n) {
        time += 60
        bank.tick()
    }

    private fun connect(days: Long = 10) {
        bank.connect(FakeMono.TOKEN)
        bank.link("uah", "my-card", NOON - days * DAY_S)
        minutes(2)
    }

    private fun say(sum: Long) {
        desk.clock = time * 1000
        Accounts.count(desk.store, desk.books.account("my-card")!!, sum, Rate.BASE, START_DAY.toString())
    }

    private fun record(i: InboxItem) = checkNotNull(desk.app.record((i.guess as Guess.New).entry.let { it.copy(category = it.category ?: "other") }))
    private fun InboxItem.named(id: String) = line.id == "mono-$id"
    private fun BankCheck.why() = differences.map { it.why to it.sum }

    private fun purchases() {
        for (d in 1L..5L) mono.line("uah", "d$d", NOON - d * DAY_S, -d * 100_00, "Shop $d", 5411)
    }

    @Test
    fun `typed as the bank shows it, both agree and go on agreeing`() {
        mono.opening["uah"] = 5000_00
        purchases()
        connect()
        say(3500_00)
        assertEquals(0L, check()!!.by)
        assertNull(check()!!.since)
        // The older are in that sum: sorting them or not changes nothing.
        record(items().first())
        assertEquals(0L, check()!!.by)
        mono.line("uah", "new", time + 60, -40_00, "Shop", 5411)
        minutes(7)
        assertEquals(listOf(Why.WAITING to 40_00L), check()!!.why())
        record(items().single { it.named("new") })
        assertEquals(3460_00L to 3460_00L, check()!!.let { it.books to it.bank })
        assertTrue(check()!!.differences.isEmpty())
    }

    @Test
    fun `what waits, was skipped, has another sum or is not in the bank`() {
        mono.opening["uah"] = 5000_00
        connect()
        say(5000_00)
        time += DAY_S
        for (n in 1..4) mono.line("uah", "n$n", time + n, -n * 100_00L, "Shop $n", 5411)
        minutes(6)
        record(items().single { it.named("n1") })
        desk.app.skip(items().single { it.named("n2") }.line)
        val other = items().single { it.named("n3") }
        record(other)
        // Changed by hand afterwards: 290 in place of 300.
        val id = desk.books.bank.single { it.id == "mono-n3" }.tx!!
        val e = Entry.of(desk.books.operation(id), desk.books)!!
        desk.app.record(e.copy(amount = "290"))
        desk.put(desk.type("77").copy(category = "cafe", whose = Whose.MINE, date = START_DAY.plusDays(1).toString()))
        val c = check()!!
        assertEquals(
            mapOf(Why.SKIPPED to 200_00L, Why.SUM to 10_00L, Why.WAITING to 400_00L, Why.NOT_IN_BANK to -77_00L),
            c.why().toMap(),
        )
        assertEquals(c.by, c.differences.sumOf { it.sum })
        assertEquals(START_DAY.plusDays(1), c.since)
        assertEquals(4000_00L, c.bank)
    }

    @Test
    fun `a wrong sum at the start is told apart from the rest`() {
        mono.opening["uah"] = 5000_00
        purchases()
        connect()
        say(3600_00)
        assertEquals(listOf(Why.START to 100_00L), check()!!.why())
        assertEquals(START_DAY, check()!!.since)
    }

    @Test
    fun `what the bank lends is not one's own`() = lent()

    @Test
    fun `nor when the bank leaves it out of the lines`() {
        mono.limitInLines = false
        lent()
    }

    private fun lent() {
        mono.opening["uah"] = 1000_00
        mono.limits["uah"] = 20_000_00
        purchases()
        connect()
        say(-500_00)
        val c = check()!!
        assertEquals(Triple(-500_00L, 20_000_00L, 0L), Triple(c.bank, c.limit, c.by))
    }

    @Test
    fun `a line that never came and a changed limit`() {
        mono.opening["uah"] = 5000_00
        purchases()
        connect()
        say(3500_00)
        time += DAY_S
        mono.line("uah", "a", time, -10_00, "Shop", 5411)
        minutes(7)
        time += DAY_S
        // A cancelled payment is gone from the statement, and its money is back.
        mono.lines["uah"]!!.removeIf { it.id == "a" }
        mono.line("uah", "b", time, -20_00, "Shop", 5411)
        minutes(7)
        items().filter { it.named("a") || it.named("b") }.forEach(::record)
        val c = check()!!
        assertEquals(listOf(Why.GAP to -10_00L), c.why())
        assertEquals(START_DAY.plusDays(2), c.since)
        desk.store.delete(desk.books.bank.single { it.id == "mono-a" }.tx!!)
        assertEquals("said to be needless, it is explained", 0L, check()!!.by)
    }

    @Test
    fun `the limit grew, and nobody's money did`() {
        mono.opening["uah"] = 5000_00
        purchases()
        connect()
        say(3500_00)
        time += DAY_S
        mono.line("uah", "a", time, -10_00, "Shop", 5411)
        minutes(7)
        mono.limits["uah"] = 9000_00
        time += 5 * DAY_S
        mono.line("uah", "b", time, -20_00, "Shop", 5411)
        minutes(9)
        items().filter { it.named("a") || it.named("b") }.forEach(::record)
        assertEquals(9000_00L, check()!!.limit)
        assertEquals(emptyList<Any>(), check()!!.why())
        assertEquals(0L, check()!!.by)
    }

    @Test
    fun `lines of an older version have no balance, and the bank's sum will do`() {
        mono.opening["uah"] = 5000_00
        purchases()
        connect()
        items().forEach(::record)
        val a = desk.books.account("my-card")!!
        val c = BankCheck.of(desk.books, a, bank.state.accounts.first(), bank.state.links.first(), emptyMap(), ZoneOffset.UTC)!!
        assertEquals(3500_00L, c.bank)
        assertEquals(listOf(Why.START to -5000_00L), c.why())
        // Only the last has one, as after an update: that is enough too.
        val last = desk.store.bankBalances().filterKeys { it == "mono-d1" }
        assertEquals(c.why(), BankCheck.of(desk.books, a, bank.state.accounts.first(), bank.state.links.first(), last, ZoneOffset.UTC)!!.why())
    }

    @Test
    fun `nothing is known before the bank has answered, and looking changes nothing`() {
        connect()
        val before = desk.books
        val a = desk.books.account("my-card")!!
        assertNull(BankCheck.of(desk.books, a, bank.state.accounts.first().copy(balance = null), bank.state.links.first(), emptyMap()))
        check()
        assertEquals(before, desk.books)
    }

    @Test
    fun `a family purchase from my card lowers it here as at the bank`() {
        mono.opening["uah"] = 5000_00
        connect()
        say(5000_00)
        time += DAY_S
        mono.line("uah", "a", time, -300_00, "Shop", 5411)
        minutes(7)
        val i = items().single()
        desk.app.record((i.guess as Guess.New).entry.copy(category = "groceries", whose = Whose.SHARED))
        assertEquals(4700_00L to 4700_00L, check()!!.let { it.books to it.bank })
    }

    @Test
    fun `two of one second are in the order of their balances`() {
        mono.opening["uah"] = 1000_00
        connect()
        say(1000_00)
        time += DAY_S
        // The bank made z before a.
        mono.line("uah", "z", time, -100_00, "Shop", 5411)
        mono.line("uah", "a", time, -50_00, "Shop", 5411)
        minutes(7)
        assertEquals(850_00L, check()!!.bank)
        assertTrue(check()!!.of(Why.GAP).isEmpty())
        assertEquals(START_DAY.plusDays(1), check()!!.day)
    }

    @Test
    fun `one transfer that passes on two shares agrees with its line`() {
        mono.opening["uah"] = 0
        connect()
        say(20_000_00)
        mono.opening["uah"] = 20_000_00
        desk.earn("6000", to = "my-cash")
        desk.earn("4000", to = "my-cash")
        mono.line("uah", "pass", time + 60, -5000_00, "Transfer", 4829)
        minutes(7)
        val line = items().single { it.named("pass") }.line
        val e = Entry(START_DAY.toString(), Mode.TRANSFER, "5000", source = Source.From("my-card"), target = "common-card", lines = listOf(line.id))
        assertNotNull(desk.app.record(e))
        // 2400 and 1600 are the shares, and 1000 are beyond them.
        assertEquals(3, desk.books.operations.filter { it.type in setOf(TxType.PLEDGE, TxType.GIFT) }.distinctBy { it.id }.size)
        assertEquals(0L to emptyList<Difference>(), check()!!.let { it.by to it.differences })
    }
}
