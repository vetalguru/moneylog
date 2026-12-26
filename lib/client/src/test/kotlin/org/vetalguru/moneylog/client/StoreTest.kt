package org.vetalguru.moneylog.client

import java.io.File
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.Facts
import org.vetalguru.moneylog.core.Line
import org.vetalguru.offlinesync.Db
import org.vetalguru.offlinesync.jdbc.JdbcDb

class StoreTest {
    @get:Rule
    val dir = TemporaryFolder()

    private val d = Device("phone")
    private val s = d.store

    @Test
    fun `starts with two books and what the starter says`() {
        val b = s.books
        assertEquals(listOf("Card", "Cash"), b.accounts.filter { it.book == b.mine }.map { it.name })
        assertEquals(listOf("Common card"), b.accounts.filter { it.book == b.family }.map { it.name })
        assertEquals("Alex", b.person(b.me)?.name)
        assertEquals(40, b.sharePercent)
        assertTrue(b.category(b.me, "salary")!!.income)
        assertFalse(s.isEmpty)
        assertThrows(IllegalStateException::class.java) { s.start(STARTER) }
    }

    @Test
    fun `a new database is empty`() {
        val e = Device("new", start = false).store
        assertTrue(e.isEmpty)
        assertEquals(null, e.books.family)
        assertEquals(emptyList<String>(), e.books.operations.map { it.id })
    }

    @Test
    fun `a purchase shows in both books at once`() {
        val id = d.buy(shared = 860, own = 380, party = "Shop")
        val b = d.books
        assertEquals(2, b.operation(id).size)
        assertEquals(-1240_00L, b.balance(b.account("my-card")!!))
        assertEquals(860_00L, b.claim(Claim.BACK, b.me))
        assertEquals("Shop", b.operations(b.family!!).single().party)
    }

    @Test
    fun `everything is there after a restart`() {
        val file = File(dir.root, "deep/er/moneylog.db")
        val first = Device("phone", JdbcDb.open(file))
        val id = first.buy(shared = 100)
        val device = first.store.deviceId
        first.db.close()

        val again = Store(JdbcDb.open(file))
        assertEquals(2, again.books.operation(id).size)
        assertEquals(device, again.deviceId)
        assertEquals(first.store.books.accounts, again.books.accounts)
    }

    @Test
    fun `a purchase that turns out to be all mine leaves the family book`() {
        val id = d.buy(shared = 100)
        d.buy(shared = 0, own = 100, id = id)
        assertEquals(listOf(d.books.me), d.books.operation(id).map { it.book })
        assertEquals(0L, d.books.claim(Claim.BACK, d.books.me))
        // And back again.
        d.buy(shared = 70, id = id)
        assertEquals(70_00L, d.books.claim(Claim.BACK, d.books.me))
    }

    @Test
    fun `a deleted operation goes from both books and comes back whole`() {
        val id = d.buy(shared = 100, own = 5)
        s.delete(id)
        assertEquals(0, d.books.operations.size)
        assertEquals(0L, d.books.balance(d.books.account("my-card")!!))
        s.restore(id)
        assertEquals(-105_00L, d.books.balance(d.books.account("my-card")!!))
        assertEquals(100_00L, d.books.claim(Claim.BACK, d.books.me))
    }

    @Test
    fun `undo does not bring back a half given up earlier`() {
        val id = d.buy(shared = 100)
        d.buy(shared = 0, own = 100, id = id)
        s.delete(id)
        s.restore(id)
        assertEquals(listOf(d.books.me), d.books.operation(id).map { it.book })
    }

    @Test
    fun `newest day first, and the last entered first within a day`() {
        val a = d.buy(shared = 1, date = "2027-01-10")
        val b = d.buy(shared = 1, date = "2027-01-12")
        val c = d.buy(shared = 1, date = "2027-01-10")
        assertEquals(listOf(b, c, a), d.books.operations(d.books.family!!).map { it.id })
    }

    @Test
    fun `a broken operation is refused and nothing changes`() {
        val good = s.rules().gift(Facts("x", "2027-01-15"), d.ref("my-card"), d.ref("common-card"), 100)
        val bad = good.map { t -> t.copy(lines = t.lines + Line(t.lines[0].acc, 1)) }
        assertThrows(IllegalArgumentException::class.java) { s.save(bad) }
        assertEquals(0, d.books.operations.size)
    }

    @Test
    fun `the time of a change never goes back`() {
        val id = d.buy(shared = 100)
        d.clock = 1
        s.save(s.books.operation(id).map { it.copy(note = "later") })
        val times = s.backup().records.filter { it.id == id }.map { it.updatedAt }.distinct()
        assertEquals(listOf(1_798_000_001_001L), times)
    }

    @Test
    fun `tells when something changed`() {
        var n = 0
        s.onChange { n++ }
        d.buy(shared = 1)
        s.save(Person("sam", "Sam"))
        assertEquals(2, n)
        assertEquals("Sam", s.books.person("sam")?.name)
    }

    @Test
    fun `keeps what a newer version of the app wrote`() {
        val b = s.books
        val body = buildJsonObject { put("x", JsonPrimitive(1)) }
        val unknown = listOf(
            Record(b.me, "plan", "p1", body, 1_798_000_000_000, "other"),
            Record(b.me, Kinds.TX, "t9", body, 1_798_000_000_000, "other"),
            Record(b.me, Kinds.ACCOUNT, "a9", body, 1_798_000_000_000, "other"),
        )
        s.load(s.backup().copy(records = unknown))
        assertEquals(b.accounts, s.books.accounts)
        assertTrue(s.backup().records.containsAll(unknown))
    }

    @Test
    fun `takes over the books that the server has`() {
        val id = d.buy(shared = 100)
        s.adopt(listOf(Book("mine-there", BookKind.PERSONAL), Book("family-there", BookKind.FAMILY)))
        val b = s.books
        assertEquals("mine-there" to "family-there", b.mine to b.family)
        assertEquals("Alex", b.person("mine-there")?.name)
        assertEquals(100_00L, b.claim(Claim.BACK, "mine-there"))
        assertEquals(setOf("mine-there", "family-there"), b.operation(id).map { it.pair }.toSet())
        assertEquals(2, b.operation(id).size)
    }

    @Test
    fun `a database from a newer app is left alone`() {
        val db = JdbcDb.inMemory()
        db.exec("PRAGMA user_version = 99")
        assertThrows(IllegalStateException::class.java) { Store(db) }
    }

    /** The file was made by 0.2.0 itself, with a copy taken at the same moment. */
    @Test
    fun `a database of 0_2_0 opens with everything in it`() {
        fun resource(name: String) = javaClass.getResource("/$name")!!.readBytes()
        val file = dir.newFile("moneylog.db").apply { writeBytes(resource("moneylog-0.2.0.sqlite")) }
        val copy = Backup.parse(resource("moneylog-0.2.0.json").decodeToString())!!
        val now = Store(JdbcDb.open(file))
        assertEquals(copy.records.toSet(), now.backup().records.toSet())
        assertEquals(copy.books.toSet(), now.ownBooks().toSet())
        assertEquals(2, now.books.operations.map { it.id }.distinct().size)
        assertEquals(-1335_00L, now.books.balance(now.books.account("my-card")!!))
        assertEquals(860_00L, now.books.claim(Claim.BACK, now.books.me))
        assertEquals("SHOP 12", now.books.bank.single().description)
        assertEquals("2027-01:100000", now.books.setting(now.books.me, "limit-food"))
        // What was deleted there can still be brought back here.
        now.restore(copy.records.first { it.kind == Kinds.TX && it.deleted }.id)
        assertEquals(3, now.books.operations.map { it.id }.distinct().size)
        assertEquals("the second start changes nothing", now.backup().records, Store(JdbcDb.open(file)).backup().records)
    }

    /** Fails instead of its write number [at], as when the phone goes off. */
    private class Failing(private val db: Db, private val at: Int) : Db by db {
        private var n = 0
        override fun exec(sql: String, vararg args: Any?) {
            check(++n != at) { "cut short" }
            db.exec(sql, *args)
        }
    }

    @Test
    fun `a move of a database of 0_2_0 that is cut short anywhere loses nothing`() {
        fun resource(name: String) = javaClass.getResource("/$name")!!.readBytes()
        val file = dir.newFile("cut.db").apply { writeBytes(resource("moneylog-0.2.0.sqlite")) }
        val copy = Backup.parse(resource("moneylog-0.2.0.json").decodeToString())!!
        var cuts = 0
        while (JdbcDb.open(file).use { db -> runCatching { Store(Failing(db, cuts + 1)) }.isFailure }) {
            cuts++
            JdbcDb.open(file).use { db ->
                assertEquals(copy.records.size.toLong(), db.query("SELECT count(*) FROM records") { it.long(0) }.single())
            }
        }
        assertTrue("$cuts", cuts > copy.records.size)
        JdbcDb.open(file).use { assertEquals(copy.records.toSet(), Store(it).backup().records.toSet()) }
    }

    @Test
    fun `the tables of 0_1 are taken over`() {
        val id = d.buy(shared = 860, own = 380)
        val gone = d.buy(shared = 5)
        s.delete(gone)
        val db = JdbcDb.inMemory()
        listOf(
            "CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)",
            "CREATE TABLE books (id TEXT PRIMARY KEY, kind TEXT NOT NULL UNIQUE)",
            """CREATE TABLE records (
                    book TEXT NOT NULL, kind TEXT NOT NULL, id TEXT NOT NULL, body TEXT NOT NULL,
                    updated_at INTEGER NOT NULL, device_id TEXT NOT NULL,
                    deleted INTEGER NOT NULL, pending INTEGER NOT NULL,
                    PRIMARY KEY (book, kind, id)) WITHOUT ROWID""",
            "INSERT INTO meta VALUES ('device_id', 'old')",
            "PRAGMA user_version = 1",
        ).forEach { db.exec(it) }
        s.ownBooks().forEach { db.exec("INSERT INTO books VALUES (?, ?)", it.id, it.kind.name) }
        val all = s.backup().records
        for (r in all) {
            val gone = if (r.deleted) 1L else 0L
            db.exec("INSERT INTO records VALUES (?, ?, ?, ?, ?, ?, ?, 0)", r.book, r.kind, r.id, r.body.toString(), r.updatedAt, r.deviceId, gone)
        }
        val now = Store(db)
        assertEquals(all, now.backup().records)
        assertEquals(d.books.operations, now.books.operations)
        assertEquals(2, now.books.operation(id).size)
        now.restore(gone)
        assertEquals(2, now.books.operation(gone).size)
        assertEquals(now.backup().records, Store(db).backup().records)
    }
}
