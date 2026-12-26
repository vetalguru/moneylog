package org.vetalguru.moneylog.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.Facts
import org.vetalguru.moneylog.core.Part
import org.vetalguru.moneylog.core.Payer
import org.vetalguru.offlinesync.ServerSync

/** Devices and the real server, over HTTP. */
class RealServerTest {
    @get:Rule
    val server = TestServer()

    private val url get() = server.url

    private fun Device.sync(login: String = "alex"): ServerSync.Report {
        val token = ApiClient(url).login(login, TestServer.PASSWORD, "test").token
        return SyncEngine(store, ApiClient(url, token), "$url $login").run()
    }

    private fun Device.seen() = books.operations.map { it.book to it.id }.toSet()

    @Test
    fun `a purchase made offline on the phone shows on the computer`() {
        val phone = Device("phone")
        val computer = Device("computer")
        val id = phone.buy(shared = 860, own = 380, party = "Shop")
        val typed = computer.buy(shared = 0, own = 95)

        phone.sync()
        computer.sync()
        phone.sync()

        assertEquals(phone.books.me, computer.books.me)
        for (d in listOf(phone, computer)) {
            assertEquals(setOf(id, typed), d.books.operations.map { it.id }.toSet())
            assertEquals(-1335_00L, d.books.balance(d.books.account("my-card")!!))
            assertEquals(860_00L, d.books.claim(Claim.BACK, d.books.me))
            assertEquals("one set of starting accounts", 3, d.books.accounts.size)
            assertEquals(0, SyncEngine(d.store, ApiClient(url), "$url alex").unsent)
        }
    }

    @Test
    fun `a renamed account keeps its name when a new device joins`() {
        val phone = Device("phone")
        phone.store.save(phone.books.account("my-card")!!.copy(name = "Blue card"))
        phone.sync()
        val computer = Device("computer")
        computer.sync()
        assertEquals("Blue card", computer.books.account("my-card")?.name)
    }

    @Test
    fun `each sees only their own book and the family's`() {
        val alex = Device("alex")
        val sam = Device("sam")
        alex.buy(shared = 100, own = 40)
        alex.buy(shared = 0, own = 7)
        alex.sync()
        sam.sync("sam")
        assertEquals(alex.books.family, sam.books.family)
        assertEquals(1, sam.books.operations.size)
        assertEquals(100_00L, sam.books.claim(Claim.BACK, alex.books.me))
        assertEquals(setOf(alex.books.me, sam.books.me), sam.books.people.map { it.id }.toSet())

        // Sam pays for the family too; the debts stay apart.
        sam.clock += 5000
        sam.store.save(
            sam.store.rules().expense(
                Facts(sam.store.newOperationId(), "2027-01-16"),
                Payer.Me(sam.ref("my-card")),
                listOf(Part("food", 30_00, shared = true)),
            ),
        )
        sam.sync("sam")
        alex.sync()
        assertEquals(100_00L, alex.books.claim(Claim.BACK, alex.books.me))
        assertEquals(30_00L, alex.books.claim(Claim.BACK, sam.books.me))
        assertTrue(alex.books.operations.none { it.book == sam.books.me })
    }

    @Test
    fun `of two changes made offline the later wins in both books`() {
        val phone = Device("phone")
        val computer = Device("computer")
        val id = phone.buy(shared = 100)
        phone.sync()
        computer.sync()

        computer.clock = phone.clock + 10_000
        phone.buy(shared = 200, id = id)
        computer.buy(shared = 300, id = id)
        computer.sync()
        phone.sync()
        for (d in listOf(phone, computer)) assertEquals(300_00L, d.books.claim(Claim.BACK, d.books.me))
        assertEquals(phone.seen(), computer.seen())
    }

    @Test
    fun `a deleted operation stays deleted everywhere`() {
        val phone = Device("phone")
        val computer = Device("computer")
        val id = phone.buy(shared = 100)
        phone.sync()
        computer.sync()
        phone.clock += 1000
        phone.store.delete(id)
        phone.sync()
        computer.sync()
        assertEquals(emptySet<Any>(), computer.seen())
        assertEquals(0L, computer.books.claim(Claim.BACK, computer.books.me))
    }

    @Test
    fun `a copy tells the server of a half that was given up long ago`() {
        val old = Device("old")
        val id = old.buy(shared = 100, own = 5)
        old.sync()
        // With no network: the family's half goes, and then the rest is changed once more.
        old.buy(shared = 0, own = 9, id = id)
        old.buy(shared = 0, own = 7, id = id)
        val copy = old.store.backup()

        val fresh = Device("fresh", start = false)
        fresh.store.load(Backup.parse(copy.toJson())!!)
        assertEquals(copy.records, fresh.store.backup().records)
        fresh.sync()
        val computer = Device("computer")
        computer.sync()
        for (d in listOf(fresh, computer)) {
            assertEquals(listOf(d.books.me), d.books.operation(id).map { it.book })
            assertEquals(0L, d.books.claim(Claim.BACK, d.books.me))
            assertEquals(-7_00L, d.books.balance(d.books.account("my-card")!!))
        }
    }

    @Test
    fun `thousands of operations arrive whole`() {
        val phone = Device("phone")
        val parts = listOf(Part("food", 1_00, shared = true))
        val rules = phone.store.rules()
        val card = Payer.Me(phone.ref("my-card"))
        val halves = (1..1300).map { rules.expense(Facts("bulk-$it", "2027-01-15"), card, parts) }
        phone.store.saveAll(halves)
        val r = phone.sync()
        assertTrue("$r", r.rounds >= 3)
        val computer = Device("computer")
        computer.sync()
        assertEquals(1300_00L, computer.books.claim(Claim.BACK, computer.books.me))
        assertEquals(phone.seen(), computer.seen())
    }

    @Test
    fun `an unknown token is refused`() {
        val e = assertThrows(ApiException::class.java) { SyncEngine(Device("x").store, ApiClient(url, "nope"), "x").run() }
        assertEquals(401, e.status)
    }
}
