package org.vetalguru.moneylog.client

import java.io.File
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.Facts
import org.vetalguru.moneylog.core.Part
import org.vetalguru.moneylog.core.Payer

/**
 * Devices and the real server, over HTTP. Runs when MONEYLOG_SERVER_BIN
 * names the server's binary; CI always sets it.
 */
class RealServerTest {
    @get:Rule
    val dir = TemporaryFolder()

    private lateinit var url: String
    private var process: Process? = null

    private fun binary() = System.getenv("MONEYLOG_SERVER_BIN").orEmpty()

    private fun command(vararg args: String) = ProcessBuilder(binary(), *args).apply {
        environment()["MONEYLOG_DATA"] = File(dir.root, "data").path
        environment()["MONEYLOG_BACKUP_TIME"] = "off"
        environment()["MONEYLOG_ADDR"] = url.removePrefix("http://")
        redirectError(File(dir.root, "server.log"))
    }

    private fun addUser(vararg args: String) {
        val p = command("adduser", *args).start()
        p.outputStream.use { it.write("correct-horse\n".toByteArray()) }
        assertTrue(p.waitFor(20, TimeUnit.SECONDS))
        assertEquals(File(dir.root, "server.log").readText(), 0, p.exitValue())
    }

    @Before
    fun start() {
        assumeTrue("MONEYLOG_SERVER_BIN is not set", binary().isNotEmpty())
        url = "http://127.0.0.1:${ServerSocket(0).use { it.localPort }}"
        addUser("alex")
        addUser("-household-id", "1", "sam")
        process = command().start()
        repeat(100) {
            if (runCatching { ApiClient(url).version() }.isSuccess) return
            Thread.sleep(50)
        }
        error("the server did not start: " + File(dir.root, "server.log").readText())
    }

    @After
    fun stop() {
        process?.destroy()
        process?.waitFor(5, TimeUnit.SECONDS)
    }

    private fun Device.sync(login: String = "alex"): SyncEngine.Report {
        val token = ApiClient(url).login(login, "correct-horse", "test").token
        return SyncEngine(store, ApiClient(url, token)).run()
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
            assertEquals(0, d.store.pendingCount)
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
        val e = assertThrows(ApiException::class.java) { SyncEngine(Device("x").store, ApiClient(url, "nope")).run() }
        assertEquals(401, e.status)
    }
}
