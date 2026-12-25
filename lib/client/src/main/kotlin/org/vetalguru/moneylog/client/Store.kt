package org.vetalguru.moneylog.client

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonObject
import org.vetalguru.moneylog.core.Rules
import org.vetalguru.moneylog.core.Tx
import org.vetalguru.moneylog.core.TxCheck

/**
 * Everything on this device: the records of both books, which of them the
 * server has not seen yet, and how far the last sync got. Works with no
 * network; [SyncEngine] sends and fetches when there is one. Any thread may
 * call it: one at a time gets to the database.
 */
class Store(private val db: Db, private val now: () -> Long = System::currentTimeMillis, private val newId: () -> String = ::uuid) {
    private var listener: (() -> Unit)? = null

    // What is not deleted, ready to show. Years of history are read once.
    private val items = HashMap<Key, Item>()

    /** What the screens show. Replaced as a whole after every change. */
    @Volatile
    var books: Books
        private set

    init {
        migrate()
        if (meta(DEVICE) == null) setMeta(DEVICE, newId())
        readAll()
        books = Books.of(ownBooks(), items.values)
    }

    /** Called after every change, on the thread that made it. */
    fun onChange(f: () -> Unit) {
        listener = f
    }

    val deviceId: String @Synchronized get() = meta(DEVICE)!!

    /** Nothing to work with yet: a new device, or one that met a server with no records. */
    val isEmpty: Boolean get() = books.accounts.isEmpty()

    /**
     * Opens the two books of a new user. The starting accounts and
     * categories have fixed ids and the oldest possible time: when a second
     * device starts the same way and then meets the first one, they turn
     * out to be the same, and any change ever made to them wins.
     */
    fun start(starter: Starter) {
        check(isEmpty) { "the books are open already" }
        change {
            val (mine, family) = BookKind.entries.map { kind -> ownBooks().find { it.kind == kind } ?: Book(newId(), kind).also(::open) }
            starter.records(mine.id, family.id).forEach { write(it.copy(updatedAt = OLDEST, deviceId = STARTER_DEVICE), pending = true) }
        }
    }

    private fun open(b: Book) = db.exec("INSERT INTO books (id, kind) VALUES (?, ?)", b.id, b.kind.name)

    /** The accounting rules for the person who keeps this device. */
    fun rules(): Rules = Rules(me = books.me, mine = books.me, family = books.family!!)

    fun newOperationId(): String = newId()

    /**
     * Saves an operation: all its halves, as the rules made them. A half
     * that it had before and has no more is deleted.
     */
    fun save(halves: List<Tx>) = saveAll(listOf(halves))

    /** Many operations at once, such as an import: all or none. */
    fun saveAll(all: List<List<Tx>>) {
        val operations = all.map { o -> o.map { it.copy(party = it.party.fit(MAX_PARTY), note = it.note.fit(MAX_NOTE)) } }
        for (t in operations.flatten()) TxCheck.problem(t)?.let { throw IllegalArgumentException(it) }
        change {
            for (halves in operations) {
                val id = halves.map { it.id }.distinct().single()
                val gone = live(Kinds.TX, id).filter { old -> halves.none { it.book == old.book } }
                stamp(gone.map { it.copy(deleted = true) } + halves.map { record(it.book, Kinds.TX, id, TxBody.serializer(), it.body()) })
            }
        }
    }

    /** Deletes an operation in both books. [restore] brings it back. */
    fun delete(id: String) = mark(id, deleted = true)

    /** Undoes [delete]. Only what was deleted last, not a half given up in an earlier change. */
    fun restore(id: String) = mark(id, deleted = false)

    private fun mark(id: String, deleted: Boolean) = change {
        val halves = both(Kinds.TX, id).filter { it.deleted != deleted }
        val last = halves.maxOfOrNull { it.updatedAt }
        stamp(halves.filter { it.updatedAt == last }.map { it.copy(deleted = deleted) })
    }

    fun save(a: Account) = put(
        a.book,
        Kinds.ACCOUNT,
        a.id,
        AccountBody.serializer(),
        AccountBody(name(a.name), a.type, a.currency, a.order, a.closed),
    )

    fun save(c: Category) = put(
        c.book,
        Kinds.CATEGORY,
        c.id,
        CategoryBody.serializer(),
        CategoryBody(name(c.name), if (c.income) "income" else "expense", c.parent, c.icon, c.order, c.hidden),
    )

    /** People belong to the family book. */
    fun save(p: Person) = put(books.family!!, Kinds.PERSON, p.id, PersonBody.serializer(), PersonBody(name(p.name)))

    fun setSetting(book: String, name: String, value: String) = put(book, Kinds.SETTING, name, SettingBody.serializer(), SettingBody(value))

    /**
     * Takes in lines of a bank's statement and returns how many are new.
     * What the person said about a line stays; what the bank says of it may
     * change while the money is only held.
     */
    fun addBank(lines: List<BankLine>): Int = change {
        val before = lines.associate { it.id to one(Key(it.book, Kinds.BANK, it.id)) }
        val fresh = lines.distinctBy { it.id }.mapNotNull { l ->
            val old = before[l.id] ?: return@mapNotNull record(l)
            val known = Item.of(old)?.value as? BankLine ?: return@mapNotNull null
            val now = record(l.copy(tx = known.tx, skip = known.skip))
            now.takeIf { it.body != old.body }
        }
        // Each on its own: they are not halves of anything.
        fresh.forEach { stamp(listOf(it)) }
        fresh.count { before[it.id] == null }
    }

    /** What the person said about lines of a statement. */
    fun saveBank(lines: List<BankLine>) = change { stamp(lines.map(::record)) }

    private fun record(l: BankLine) = record(
        l.book,
        Kinds.BANK,
        l.id,
        BankBody.serializer(),
        BankBody(l.account, l.at, l.amount, l.description.fit(MAX_NOTE), l.mcc, l.hold, l.tx, l.skip),
    )

    // The server refuses anything longer, and one refused record would stop the sync.
    private fun String.fit(max: Int) = trim().take(max).trim()
    private fun name(s: String) = s.fit(MAX_NAME)

    private fun <T> put(book: String, kind: String, id: String, ser: KSerializer<T>, body: T) =
        change { stamp(listOf(record(book, kind, id, ser, body))) }

    // One time for all: the halves of an operation win or lose together.
    // Never earlier than what they replace, even if the clock went back.
    private fun stamp(rs: List<Record>) {
        val before = rs.mapNotNull { one(it.key) }.maxOfOrNull { it.updatedAt } ?: 0
        val time = maxOf(now(), before + 1)
        val device = deviceId
        rs.forEach { write(it.copy(updatedAt = time, deviceId = device), pending = true) }
    }

    private fun <T> record(book: String, kind: String, id: String, ser: KSerializer<T>, body: T) =
        Record(book, kind, id, wire.encodeToJsonElement(ser, body) as JsonObject, updatedAt = 0, deviceId = "")

    // --- Sync ------------------------------------------------------------

    val cursor: Long @Synchronized get() = meta(CURSOR)?.toLong() ?: 0
    val lastSync: Long? @Synchronized get() = meta(LAST_SYNC)?.toLong()
    val pendingCount: Int @Synchronized get() = db.query("SELECT count(*) FROM records WHERE pending = 1") { it.long(0) }.single().toInt()

    @Synchronized
    fun ownBooks(): List<Book> = db.query("SELECT id, kind FROM books ORDER BY kind DESC") {
        Book(it.text(0), BookKind.valueOf(it.text(1)))
    }

    /** Up to [limit] changes the server has not seen, oldest first, never half an operation. */
    @Synchronized
    fun pending(limit: Int): List<Record> {
        val rs = select("pending = 1 ORDER BY updated_at, kind, id, book LIMIT ${limit + 1}")
        if (rs.size <= limit) return rs
        val next = rs.last()
        return rs.dropLast(1).dropLastWhile { it.kind == next.kind && it.id == next.id && it.updatedAt == next.updatedAt }
    }

    /**
     * Takes in one answer of the server. A change made here while the
     * request was on its way stays and waits for the next sync.
     */
    fun apply(cursor: Long, records: List<Record>, dropped: List<Key>, pushed: List<Record>) = change {
        for (p in pushed) {
            db.exec(
                "UPDATE records SET pending = 0 WHERE book = ? AND kind = ? AND id = ? AND updated_at = ? AND device_id = ?",
                p.book,
                p.kind,
                p.id,
                p.updatedAt,
                p.deviceId,
            )
        }
        for (r in records) {
            val here = one(r.key)
            if (here == null || !here.isNewerThan(r)) write(r, pending = false)
        }
        for (k in dropped) {
            val sent = pushed.find { it.key == k }
            if (sent == null || one(k)?.updatedAt != sent.updatedAt) continue
            db.exec("DELETE FROM records WHERE book = ? AND kind = ? AND id = ?", k.book, k.kind, k.id)
            items.remove(k)
        }
        setMeta(CURSOR, cursor.toString())
        setMeta(LAST_SYNC, now().toString())
    }

    /**
     * Before the first sync: where the server already has a book of the
     * same kind, the records here move into it. The own book's id is also
     * the id of its owner, so it changes inside the records too.
     */
    fun adopt(server: List<Book>) = change {
        for (b in ownBooks()) {
            val theirs = server.find { it.kind == b.kind && it.id != b.id } ?: continue
            db.exec("UPDATE books SET id = ? WHERE id = ?", theirs.id, b.id)
            db.exec("UPDATE records SET book = ? WHERE book = ?", theirs.id, b.id)
            db.exec("UPDATE records SET id = ? WHERE id = ?", theirs.id, b.id)
            db.exec("UPDATE records SET body = replace(body, ?, ?)", b.id, theirs.id)
        }
        for (b in server) if (ownBooks().none { it.id == b.id }) open(b)
        readAll()
    }

    /** After signing in to another server or account: everything here is new to it. */
    fun forgetServer() = change {
        db.exec("UPDATE records SET pending = 1")
        db.exec("DELETE FROM meta WHERE key IN (?, ?)", CURSOR, LAST_SYNC)
    }

    // --- A copy in a file ------------------------------------------------

    @Synchronized
    fun backup(): Backup = db.transaction {
        Backup(exportedAt = now(), books = ownBooks(), records = select("1 = 1 ORDER BY kind, id, book"))
    }

    /**
     * Takes in a copy: into an empty device as it is, otherwise into the
     * books that are here. Returns how many records it changed; they go to
     * the server with the next sync.
     */
    fun load(copy: Backup): Int = change {
        if (ownBooks().isEmpty()) copy.books.forEach(::open)
        copy.moved(ownBooks()).records.count { r ->
            val here = one(r.key)
            (here == null || r.isNewerThan(here)).also { if (it) write(r, pending = true) }
        }
    }

    // --- Database --------------------------------------------------------

    private fun <T> change(block: () -> T): T {
        val r = synchronized(this) {
            try {
                db.transaction(block)
            } catch (@Suppress("TooGenericExceptionCaught") e: Throwable) {
                // Nothing was written, so nothing changed on the screens.
                readAll()
                throw e
            }.also { books = Books.of(ownBooks(), items.values) }
        }
        listener?.invoke()
        return r
    }

    private fun readAll() {
        items.clear()
        select("deleted = 0").forEach(::keep)
    }

    private fun keep(r: Record) {
        val item = Item.of(r)
        if (item == null) items.remove(r.key) else items[r.key] = item
    }

    // By book first: that is how the table is ordered, so no scan.
    private fun both(kind: String, id: String) = select("book IN (SELECT id FROM books) AND kind = ? AND id = ?", kind, id)
    private fun live(kind: String, id: String) = both(kind, id).filterNot { it.deleted }
    private fun one(k: Key) = select("book = ? AND kind = ? AND id = ?", k.book, k.kind, k.id).firstOrNull()

    private fun select(where: String, vararg args: Any?): List<Record> =
        db.query("SELECT book, kind, id, body, updated_at, device_id, deleted FROM records WHERE $where", *args) { r ->
            Record(
                book = r.text(COL_BOOK),
                kind = r.text(COL_KIND),
                id = r.text(COL_ID),
                body = wire.parseToJsonElement(r.text(COL_BODY)) as JsonObject,
                updatedAt = r.long(COL_UPDATED),
                deviceId = r.text(COL_DEVICE),
                deleted = r.long(COL_DELETED) != 0L,
            )
        }

    private fun write(r: Record, pending: Boolean) {
        db.exec(
            "INSERT OR REPLACE INTO records (book, kind, id, body, updated_at, device_id, deleted, pending) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            r.book,
            r.kind,
            r.id,
            r.body.toString(),
            r.updatedAt,
            r.deviceId,
            if (r.deleted) 1L else 0L,
            if (pending) 1L else 0L,
        )
        keep(r)
    }

    private fun meta(key: String): String? = db.query("SELECT value FROM meta WHERE key = ?", key) { it.text(0) }.firstOrNull()
    private fun setMeta(key: String, value: String) = db.exec("INSERT OR REPLACE INTO meta (key, value) VALUES (?, ?)", key, value)

    private fun migrate() {
        val version = db.query("PRAGMA user_version") { it.long(0) }.single().toInt()
        check(version <= MIGRATIONS.size) { "the database is from a newer version of the app" }
        for (i in version until MIGRATIONS.size) {
            db.transaction {
                MIGRATIONS[i].forEach { db.exec(it) }
                db.exec("PRAGMA user_version = ${i + 1}")
            }
        }
    }

    companion object {
        /** 2000-01-01, the earliest time the server accepts. */
        const val OLDEST = 946_684_800_000L
        private const val MAX_NAME = 64
        private const val MAX_PARTY = 200
        private const val MAX_NOTE = 2000
        private const val STARTER_DEVICE = "starter"
        private const val DEVICE = "device_id"
        private const val CURSOR = "cursor"
        private const val LAST_SYNC = "last_sync"

        private const val COL_BOOK = 0
        private const val COL_KIND = 1
        private const val COL_ID = 2
        private const val COL_BODY = 3
        private const val COL_UPDATED = 4
        private const val COL_DEVICE = 5
        private const val COL_DELETED = 6

        // Never edit an applied step: add a new one.
        private val MIGRATIONS = listOf(
            listOf(
                "CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)",
                "CREATE TABLE books (id TEXT PRIMARY KEY, kind TEXT NOT NULL UNIQUE)",
                """CREATE TABLE records (
                    book TEXT NOT NULL, kind TEXT NOT NULL, id TEXT NOT NULL, body TEXT NOT NULL,
                    updated_at INTEGER NOT NULL, device_id TEXT NOT NULL,
                    deleted INTEGER NOT NULL, pending INTEGER NOT NULL,
                    PRIMARY KEY (book, kind, id)) WITHOUT ROWID""",
                "CREATE INDEX records_pending ON records (pending, updated_at)",
            ),
        )
    }
}

private fun uuid() = java.util.UUID.randomUUID().toString()
