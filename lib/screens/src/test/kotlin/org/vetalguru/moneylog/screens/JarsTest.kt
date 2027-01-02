package org.vetalguru.moneylog.screens

import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.client.FakeMono
import org.vetalguru.moneylog.client.Mono
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.Rate

private const val DAY_S = 86_400L
private val NOON = DAY.atTime(12, 0).toEpochSecond(ZoneOffset.UTC)

/** Jars of savings at a made-up monobank. */
class JarsTest {
    @get:Rule
    val mono = FakeMono()

    private var time = NOON
    private val desk = Desk("phone", outside = Outside(mono = { Mono(it, mono.url) }, clock = { time })).also { d ->
        d.store.save(Account("trip", d.books.mine!!, "For a trip", AccountType.DEPOSIT, order = 5))
        d.store.save(Account("house", d.books.family!!, "House", AccountType.DEPOSIT, order = 5))
    }
    private val books get() = desk.books
    private val bank get() = desk.app.bank
    private fun items() = Inbox(books, ZoneOffset.UTC, bank.state.jarLinks).items()
    private fun item(id: String) = items().single { it.line.id == "mono-$id" }
    private fun InboxItem.transfer() = (guess as Guess.Transfer).entry
    private fun check(account: String) = Jars(books, bank.state.jarLinks).check(books.account(account)!!, bank.state.jars, ZoneOffset.UTC)!!

    private fun minutes(n: Int) = repeat(n) {
        time += 60
        bank.tick()
    }

    private fun connect() {
        mono.jar("j1", "For a  trip", 1500_00)
        mono.jar("j2", "House «big»", 9000_00)
        bank.connect(FakeMono.TOKEN)
        bank.linkJar("j1", "trip")
        bank.linkJar("j2", "house")
        bank.link("uah", "my-card", NOON - 10 * DAY_S)
        minutes(3)
    }

    private fun say(account: String, sum: Long) {
        desk.clock = time * 1000
        Accounts.count(desk.store, books.account(account)!!, sum, Rate.BASE, DAY.toString())
    }

    @Test
    fun `what goes into a jar and out of it is a transfer`() {
        mono.line("uah", "in", NOON - 3 * DAY_S, -500_00, "Поповнення «For a trip»", 4829)
        mono.line("uah", "out", NOON - 2 * DAY_S, 200_00, "Часткове зняття банки «For a trip»", 4829)
        mono.line("uah", "house", NOON - DAY_S, -700_00, "Поповнення «House «big»»", 4829)
        mono.line("uah", "shop", NOON - DAY_S, -70_00, "Кафе «For a trip»", 5814)
        mono.line("uah", "other", NOON - DAY_S, -90_00, "Поповнення «Somebody else»", 4829)
        connect()
        assertEquals(listOf("For a trip" to 1500_00L, "House «big»" to 9000_00L), bank.state.jars.map { it.title to it.balance })
        assertEquals(Source.From("my-card") to "trip", item("in").transfer().let { it.source to it.target })
        assertEquals(Source.From("trip") to "my-card", item("out").transfer().let { it.source to it.target })
        assertEquals("house", item("house").transfer().target)
        for (id in listOf("shop", "other")) assertTrue(item(id).guess is Guess.New)

        say("trip", 1500_00)
        say("my-card", 1000_00)
        for (id in listOf("in", "out")) desk.put(item(id).transfer())
        // They were in both sums that were typed.
        assertEquals(1500_00L to 1000_00L, desk.balance("trip") to desk.balance("my-card"))
        assertEquals(0L, check("trip").by)
    }

    @Test
    fun `one of today, before the sum was typed and after`() {
        mono.line("uah", "early", NOON - 3600, -500_00, "Поповнення «For a trip»", 4829)
        connect()
        say("trip", 1500_00)
        desk.put(item("early").transfer())
        assertEquals(1500_00L, desk.balance("trip"))
        mono.line("uah", "late", time + 10, -100_00, "Поповнення «For a trip»", 4829)
        minutes(8)
        assertEquals("it waits", listOf(Why.WAITING to -100_00L), check("trip").differences.map { it.why to it.sum })
        desk.put(item("late").transfer())
        assertEquals(1600_00L, desk.balance("trip"))
        assertEquals(0L, check("trip").by)
    }

    @Test
    fun `interest and what others put in show as the rest`() {
        connect()
        say("trip", 1500_00)
        mono.jar("j1", "For a trip", 1530_00)
        time += 7 * 3600
        minutes(2)
        assertEquals(listOf(Why.JAR to -30_00L), check("trip").differences.map { it.why to it.sum })
        assertEquals(1500_00L, desk.balance("trip"))
    }

    @Test
    fun `a jar of the family goes by the rules of common money`() {
        connect()
        desk.buy("300")
        mono.line("uah", "out", time + 10, 1000_00, "Часткове зняття банки «House «big»»", 4829)
        mono.line("uah", "on", time + 20, -200_00, "Поповнення «House «big»»", 4829)
        minutes(8)
        val out = item("out").transfer()
        assertEquals(Effect.HandedOver(300_00, 700_00), desk.effect(out))
        desk.put(out)
        assertEquals(Effect.Returned(200_00, 0), desk.effect(item("on").transfer()))
        desk.put(item("on").transfer())
        assertEquals(500_00L, books.claim(Claim.BORROW, books.me))
        assertEquals(-800_00L, desk.balance("house"))
    }

    @Test
    fun `a renamed jar is known by both names, a stopped one by none`() {
        mono.line("uah", "old", NOON - 3 * DAY_S, -500_00, "Поповнення «For a trip»", 4829)
        connect()
        mono.jar("j1", "Sea", 1500_00)
        mono.line("uah", "new", time + 10, -50_00, "Поповнення «Sea»", 4829)
        time += 7 * 3600
        minutes(8)
        assertEquals(setOf("trip"), setOf("old", "new").map { item(it).transfer().target }.toSet())
        bank.linkJar("j1", null)
        assertTrue(item("old").guess is Guess.New)
        assertNull(Jars(books, bank.state.jarLinks).check(books.account("trip")!!, bank.state.jars))
        bank.disconnect()
        assertTrue(bank.state.jars.isEmpty() && bank.state.jarLinks.isEmpty())
    }
}
