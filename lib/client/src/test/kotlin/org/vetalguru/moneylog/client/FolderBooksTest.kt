package org.vetalguru.moneylog.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.Facts
import org.vetalguru.moneylog.core.Part
import org.vetalguru.moneylog.core.Payer
import org.vetalguru.offlinesync.LocalFolder
import org.vetalguru.offlinesync.SpaceSecret

/** Devices that meet in a folder, with no server. */
class FolderBooksTest {
    @get:Rule
    val dir = TemporaryFolder()

    @get:Rule
    val server = TestServer()

    private val folder by lazy { LocalFolder(dir.root.toPath()) }
    private fun Device.seen() = books.operations.map { it.book to it.id }.toSet()

    @Test
    fun `two devices of one person and the other person's phone`() {
        val phone = Device("phone")
        val computer = Device("computer")
        val sam = Device("sam")
        val a = phone.buy(shared = 100, own = 40)
        val b = computer.buy(shared = 30, own = 5)
        sam.clock += 5000
        sam.store.save(
            sam.store.rules().expense(
                Facts("sams", "2027-01-16"),
                Payer.Me(sam.ref("my-card")),
                listOf(Part("food", 20_00, shared = true), Part("food", 7_00, shared = false)),
            ),
        )

        val code = FolderBooks.newCode()
        val first = FolderBooks.start(phone.store, folder, code)
        first.sync()
        val second = FolderBooks.join(computer.store, folder, code)
        second.sync()
        val third = FolderBooks.start(sam.store, folder, FolderBooks.newCode(), phone.books.setting(phone.books.me, "folder-family"))
        third.sync()
        first.sync()
        second.sync()

        assertEquals(phone.books.me, computer.books.me)
        assertEquals(setOf(a, b, "sams"), phone.books.operations.map { it.id }.toSet())
        assertEquals(phone.seen(), computer.seen())
        for (d in listOf(phone, computer, sam)) {
            assertEquals(130_00L, d.books.claim(Claim.BACK, phone.books.me))
            assertEquals(20_00L, d.books.claim(Claim.BACK, sam.books.me))
            assertEquals("one set of starting accounts", 3, d.books.accounts.size)
            assertEquals(0, d.store.records.waiting)
        }
        assertEquals("only the family's part", 2, sam.books.operations.count { it.id != "sams" })

        // An edit on the computer of what the phone made.
        computer.clock = phone.clock + 60_000
        computer.buy(shared = 0, own = 9, id = a)
        second.sync()
        first.sync()
        third.sync()
        assertEquals(phone.seen(), computer.seen())
        for (d in listOf(phone, computer, sam)) assertEquals(30_00L, d.books.claim(Claim.BACK, phone.books.me))

        // Later the same records go to a server, and nothing doubles.
        for ((d, login) in listOf(phone to "alex", computer to "alex", sam to "sam", phone to "alex")) {
            val token = ApiClient(server.url).login(login, TestServer.PASSWORD, "test").token
            SyncEngine(d.store, ApiClient(server.url, token), "${server.url} $login").run()
        }
        assertEquals(phone.seen(), computer.seen())
        assertEquals(setOf(a, b, "sams"), phone.books.operations.map { it.id }.toSet())
        for (d in listOf(phone, sam)) assertEquals(30_00L, d.books.claim(Claim.BACK, phone.books.me))
        assertEquals(3, phone.books.accounts.size)
    }

    @Test
    fun `a wrong code opens nothing and changes nothing`() {
        FolderBooks.start(Device("phone").store, folder, FolderBooks.newCode())
        val other = Device("other")
        val before = other.store.backup().records
        assertThrows(IllegalArgumentException::class.java) { FolderBooks.join(other.store, folder, SpaceSecret.random().code) }
        assertEquals(before, other.store.backup().records)
    }

    @Test
    fun `starting again goes on, and another person's folder is not taken`() {
        val phone = Device("phone")
        val code = FolderBooks.newCode()
        FolderBooks.start(phone.store, folder, code)
        phone.buy(shared = 100)
        val again = FolderBooks.start(phone.store, folder, code)
        again.sync()
        assertEquals(0, again.unsent)
        assertThrows(FolderBooks.Companion.FolderTakenException::class.java) { FolderBooks.start(phone.store, folder, FolderBooks.newCode()) }
        assertThrows(FolderBooks.Companion.FolderTakenException::class.java) { FolderBooks.start(Device("x").store, folder, FolderBooks.newCode()) }
        // An empty device joins and has everything.
        val new = Device("new", start = false)
        FolderBooks.join(new.store, folder, code.lowercase()).sync()
        assertEquals(phone.seen(), new.seen())
    }
}
