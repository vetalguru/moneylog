package org.vetalguru.moneylog.client

import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonObject
import org.vetalguru.moneylog.client.Said.Companion.text
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Rate
import org.vetalguru.moneylog.core.Rules
import org.vetalguru.moneylog.core.Tx
import org.vetalguru.moneylog.core.TxCheck
import org.vetalguru.offlinesync.Db
import org.vetalguru.offlinesync.Draft
import org.vetalguru.offlinesync.RecordStore
import org.vetalguru.offlinesync.Stamp

/**
 * Everything on this device: the books and the operations in them, kept by
 * offline-sync. Works with no network; [SyncEngine] sends and fetches when
 * there is one. Any thread may call it.
 */
class Store(private val db: Db, private val now: () -> Long = System::currentTimeMillis, private val newId: () -> String = ::uuid) {
    private var listener: (() -> Unit)? = null

    // What is not deleted, ready to show. Years of history are read once.
    private val items = HashMap<Key, Item>()

    // What the bank said was on the account after each line. No record: another
    // device asks the bank itself, and a server of an older version would refuse it.
    private val balances = ConcurrentHashMap<String, Long>()

    /** The records; the sync works on them. */
    val records = RecordStore(db, linked = setOf(Kinds.TX), now = now, newId = newId)

    /** What the screens show. Replaced as a whole after every change. */
    @Volatile
    var books: Books
        private set

    init {
        migrate()
        db.query("SELECT id, balance FROM bank_balance") { it.text(0) to it.long(1) }.toMap(balances)
        records.all().forEach { r -> r.toItem()?.let { items[it.key] = it } }
        books = Books.of(ownBooks(), items.values)
        records.onChange = ::changed
    }

    /** Called after every change, on the thread that made it. */
    fun onChange(f: () -> Unit) {
        listener = f
    }

    /** What was on a bank's account after a line of its statement, by the id of the line. */
    fun bankBalances(): Map<String, Long> = balances

    fun keepBalances(after: Map<String, Long>) {
        val fresh = after.filter { (id, sum) -> balances[id] != sum }
        if (fresh.isEmpty()) return
        db.transaction {
            for ((id, sum) in fresh) db.exec("INSERT OR REPLACE INTO bank_balance (id, balance) VALUES (?, ?)", id, sum)
        }
        balances += fresh
    }

    val deviceId: String get() = records.deviceId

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
        records.together {
            val (mine, family) = BookKind.entries.map { kind -> ownBooks().find { it.kind == kind } ?: open(Book(newId(), kind)) }
            records.seed(starter.records(mine.id, family.id).map { Draft(it.book, it.kind, it.id, it.body) }, by = STARTER_DEVICE)
        }
    }

    private fun open(b: Book) = b.also { records.openSpace(it.kind.name, it.id) }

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
        records.save(operations.flatMap { o -> o.map { draft(it.book, Kinds.TX, it.id, TxBody.serializer(), it.body()) } })
    }

    /**
     * The person says that [sum] is on [account] now. [id] is the opening or
     * the correction that comes out of it, a new one or, to start over, the
     * one that is there.
     */
    fun say(account: Account, sum: Long, rate: Rate, day: String, opening: Boolean, id: String = newId()) {
        val hryvnias = rate.hryvnias.toPlainString().takeIf { rate.currency != Currency.BASE }
        val said = Said(account.id, opening, sum, now(), day, hryvnias, Said.known(books, account, day))
        records.save(draft(account.book, Kinds.SETTING, Said.PREFIX + id, SettingBody.serializer(), SettingBody(said.text())))
    }

    /** The opening [id] of an older version holds from now on, whatever is recorded later of the time before [at]. */
    fun keepOpening(account: Account, id: String, at: Long, day: String) {
        val said = Said.keeping(books, account, id, at, day) ?: return
        records.save(draft(account.book, Kinds.SETTING, Said.PREFIX + id, SettingBody.serializer(), SettingBody(said.text())))
    }

    // Nothing to do almost always; what it saves comes back here and is right then.
    private fun recount() {
        val b = books
        if (b.family == null || b.mine == null || b.said.isEmpty()) return
        val due = Said.due(b, rules())
        if (due.isEmpty()) return
        records.together {
            saveAll(due.values.filterNotNull())
            due.filterValues { it == null }.keys.forEach { markHalves(it, deleted = true) }
        }
    }

    /** Deletes an operation in both books. [restore] brings it back. */
    fun delete(id: String) = mark(id, deleted = true)

    /** Undoes [delete]. Only what was deleted last, not a half given up in an earlier change. */
    fun restore(id: String) = mark(id, deleted = false)

    // With an opening goes what was said for it, or it would be back at once.
    private fun mark(id: String, deleted: Boolean) = records.together {
        val said = ownBooks().mapNotNull { records.get(Key(it.id, Kinds.SETTING, Said.PREFIX + id)) }.filter { it.deleted != deleted }
        records.save(said.map { Draft(it.space, it.kind, it.id, it.body, deleted) })
        markHalves(id, deleted)
    }

    private fun markHalves(id: String, deleted: Boolean) {
        records.together {
            val halves = ownBooks().mapNotNull { records.get(Key(it.id, Kinds.TX, id)) }.filter { it.deleted != deleted }
            val last = halves.maxOfOrNull { it.stamp }
            records.save(halves.filter { it.stamp == last }.map { Draft(it.space, it.kind, it.id, it.body, deleted) })
        }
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

    fun save(p: Planned) = records.save(draft(p))

    fun delete(p: Planned) = records.save(draft(p).copy(deleted = true))

    private fun draft(p: Planned) = draft(
        books.me,
        Kinds.PLANNED,
        p.id,
        PlannedBody.serializer(),
        p.body.copy(party = p.body.party.fit(MAX_PARTY), note = p.body.note.fit(MAX_NOTE)),
    )

    fun save(g: Goal) {
        val b = g.body.copy(name = name(g.body.name), link = g.body.link.fit(MAX_LINK))
        put(g.book, Kinds.GOAL, g.id, GoalBody.serializer(), b)
    }

    /** With what was put aside for it: that money is free again. */
    fun delete(g: Goal) {
        val with = listOf(g.id to Kinds.GOAL, g.id to Kinds.PICTURE) +
            books.savings.filter { it.body.goal == g.id }.map { it.id to Kinds.SAVING }
        records.save(
            with.mapNotNull { (id, kind) ->
                records.get(Key(g.book, kind, id))
            }.map { Draft(it.space, it.kind, it.id, it.body, deleted = true) },
        )
    }

    fun save(s: Saving) = put(s.book, Kinds.SAVING, s.id, SavingBody.serializer(), s.body)

    fun delete(s: Saving) = records.save(draft(s.book, Kinds.SAVING, s.id, SavingBody.serializer(), s.body).copy(deleted = true))

    fun save(l: LoanPlan) = put(books.account(l.account)!!.book, Kinds.LOAN, l.account, LoanBody.serializer(), l.body)

    /** Shows [jpeg] beside a goal or a loan of [book]; null takes it away. */
    fun setPicture(book: String, of: String, jpeg: ByteArray?) {
        val body = PictureBody(jpeg?.let(Base64.getEncoder()::encodeToString).orEmpty())
        require(body.jpeg.length <= MAX_PICTURE) { "the picture is too large" }
        records.save(draft(book, Kinds.PICTURE, of, PictureBody.serializer(), body).copy(deleted = jpeg == null))
    }

    fun setSetting(book: String, name: String, value: String) = put(book, Kinds.SETTING, name, SettingBody.serializer(), SettingBody(value))

    /**
     * Takes in lines of a bank's statement and returns how many are new.
     * What the person said about a line stays; what the bank says of it may
     * change while the money is only held.
     */
    fun addBank(lines: List<BankLine>): Int = records.together {
        val before = lines.associate { it.id to records.get(Key(it.book, Kinds.BANK, it.id)) }
        val fresh = lines.distinctBy { it.id }.mapNotNull { l ->
            val old = before[l.id]?.takeIf { !it.deleted } ?: return@mapNotNull draft(l)
            val known = old.toItem()?.value as? BankLine ?: return@mapNotNull null
            draft(l.copy(tx = known.tx, skip = known.skip)).takeIf { it.body != old.body }
        }
        records.save(fresh)
        fresh.count { before[it.id]?.deleted != false }
    }

    /** Lines that came from the wrong file or to the wrong account. They may come again. */
    fun forgetBank(ids: Collection<String>) = records.save(books.bank.filter { it.id in ids }.map { draft(it).copy(deleted = true) })

    /** What the person said about lines of a statement. */
    fun saveBank(lines: List<BankLine>) {
        records.save(lines.map(::draft))
    }

    private fun draft(l: BankLine): Draft = draft(
        l.book,
        Kinds.BANK,
        l.id,
        BankBody.serializer(),
        BankBody(l.account, l.at, l.amount, l.description.fit(MAX_NOTE), l.mcc, l.hold, l.tx, l.skip),
    )

    // The server refuses anything longer, and one refused record would stop the sync.
    private fun String.fit(max: Int) = trim().take(max).trim()
    private fun name(s: String) = s.fit(MAX_NAME)

    private fun <T> put(book: String, kind: String, id: String, ser: KSerializer<T>, body: T) {
        records.save(draft(book, kind, id, ser, body))
    }

    private fun <T> draft(book: String, kind: String, id: String, ser: KSerializer<T>, body: T) =
        Draft(book, kind, id, wire.encodeToJsonElement(ser, body) as JsonObject)

    // --- Sync ------------------------------------------------------------

    /** When the last sync with [server] ended; null before the first one. */
    fun lastSync(server: String): Long? = meta(LAST_SYNC + server)?.toLong()
    fun synced(server: String) = setMeta(LAST_SYNC + server, now().toString())

    fun ownBooks(): List<Book> = records.spaces().map { Book(it.id, BookKind.valueOf(it.role)) }.sortedByDescending { it.kind.name }

    /**
     * Before the first sync: where the server already has a book of the
     * same kind, the records here move into it. The own book's id is also
     * the id of its owner, so it changes inside the records too.
     */
    fun adopt(server: List<Book>) = records.together {
        for (theirs in server) {
            val from = records.space(theirs.kind.name)?.id
            if (from == null) {
                open(theirs)
            } else {
                records.moveSpace(theirs.kind.name, theirs.id, editId = { if (it == from) theirs.id else it }) {
                    wire.decodeFromString(it.toString().replace(from, theirs.id))
                }
            }
        }
    }

    // --- A copy in a file ------------------------------------------------

    fun backup(): Backup = db.transaction {
        Backup(exportedAt = now(), books = ownBooks(), records = records.all(deleted = null).map { it.toWire() })
    }

    /**
     * Takes in a copy: into an empty device as it is, otherwise into the
     * books that are here. Returns how many records it changed; they go to
     * the server with the next sync.
     */
    fun load(copy: Backup): Int = records.together {
        if (ownBooks().isEmpty()) copy.books.forEach(::open)
        records.load(copy.moved(ownBooks()).records.map { it.toLibrary() })
    }

    // --- Database --------------------------------------------------------

    // Two threads may come here at once, so each reads what is there now.
    private fun changed(keys: Set<Key>) {
        synchronized(items) {
            for (k in keys) records.get(k)?.toItem().let { if (it == null) items.remove(k) else items[k] = it }
            books = Books.of(ownBooks(), items.values)
        }
        recount()
        listener?.invoke()
    }

    private fun meta(key: String): String? = db.query("SELECT value FROM meta WHERE key = ?", key) { it.text(0) }.firstOrNull()
    private fun setMeta(key: String, value: String) = db.exec("INSERT OR REPLACE INTO meta (key, value) VALUES (?, ?)", key, value)

    private fun migrate() {
        val version = db.query("PRAGMA user_version") { it.long(0) }.single().toInt()
        check(version <= VERSION) { "the database is from a newer version of the app" }
        if (version == VERSION) return
        db.transaction {
            db.exec("CREATE TABLE IF NOT EXISTS meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
            db.exec("CREATE TABLE IF NOT EXISTS bank_balance (id TEXT PRIMARY KEY, balance INTEGER NOT NULL)")
            if (version == BEFORE_LIBRARY) takeOver()
            db.exec("PRAGMA user_version = $VERSION")
        }
    }

    /** The tables of the versions before offline-sync. */
    private fun takeOver() {
        db.query("SELECT id, kind FROM books") { records.openSpace(it.text(1), it.text(0)) }
        val old = db.query("SELECT book, kind, id, body, updated_at, device_id, deleted FROM records") { r ->
            @Suppress("MagicNumber")
            Record(r.text(0), r.text(1), r.text(2), wire.decodeFromString(r.text(3)), r.long(4), r.text(5), r.long(6) != 0L)
        }
        records.load(old.map { it.toLibrary() })
        check(old.all { it.deleted || records.get(it.key)?.body == it.body }) { "not all records were taken over" }
        // Kept aside for a version or two: nobody reads them, and nothing is lost if a mistake turns up.
        db.exec("ALTER TABLE records RENAME TO records_before_4")
        db.exec("ALTER TABLE books RENAME TO books_before_4")
        db.exec("DELETE FROM meta")
    }

    companion object {
        private const val MAX_NAME = 64
        private const val MAX_PARTY = 200
        private const val MAX_NOTE = 2000
        private const val MAX_LINK = 500

        /** Characters of Base64; the server refuses more. */
        const val MAX_PICTURE = 200_000
        private const val STARTER_DEVICE = "starter"
        private const val LAST_SYNC = "last_sync "
        private const val BEFORE_LIBRARY = 1
        private const val VERSION = 3
    }
}

private fun uuid() = java.util.UUID.randomUUID().toString()
