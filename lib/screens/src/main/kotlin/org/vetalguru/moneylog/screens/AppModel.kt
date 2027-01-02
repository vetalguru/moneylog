package org.vetalguru.moneylog.screens

import java.io.File
import java.io.IOException
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicInteger
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.ApiClient
import org.vetalguru.moneylog.client.ApiException
import org.vetalguru.moneylog.client.AutoBackup
import org.vetalguru.moneylog.client.Backup
import org.vetalguru.moneylog.client.BackupFolder
import org.vetalguru.moneylog.client.BankLine
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.client.Every
import org.vetalguru.moneylog.client.FolderAddress
import org.vetalguru.moneylog.client.LoanBody
import org.vetalguru.moneylog.client.LoanPlan
import org.vetalguru.moneylog.client.Market
import org.vetalguru.moneylog.client.Mono
import org.vetalguru.moneylog.client.Nbu
import org.vetalguru.moneylog.client.NotMoneylogException
import org.vetalguru.moneylog.client.Person
import org.vetalguru.moneylog.client.Planned
import org.vetalguru.moneylog.client.PlannedBody
import org.vetalguru.moneylog.client.ServerUrl
import org.vetalguru.moneylog.client.Settings
import org.vetalguru.moneylog.client.Store
import org.vetalguru.moneylog.client.SyncEngine
import org.vetalguru.moneylog.core.Claim
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Facts
import org.vetalguru.moneylog.core.Loan
import org.vetalguru.moneylog.core.Rate
import org.vetalguru.moneylog.core.Tx
import org.vetalguru.offlinesync.LocalFolder
import org.vetalguru.offlinesync.Storage
import org.vetalguru.offlinesync.smb.SmbFolder
import org.vetalguru.offlinesync.webdav.WebDav

/** What this device keeps for itself and never syncs: the server, its key, the language, the theme. */
interface Prefs {
    operator fun get(key: String): String?

    /** Null removes it. */
    operator fun set(key: String, value: String?)
}

enum class SyncProblem {
    UNREACHABLE,
    SIGN_IN_AGAIN,
    WRONG_PASSWORD,
    BAD_ADDRESS,
    HTTPS_ONLY,
    SERVER,

    /** The records here belong to another user of the same server. */
    OTHER_ACCOUNT,
}

data class SyncState(
    /** The connected server's address, or null. */
    val server: String? = null,
    val login: String? = null,
    val running: Boolean = false,
    val last: Long? = null,
    val waiting: Int = 0,
    val problem: SyncProblem? = null,
)

/** The automatic copy. */
data class CopyState(
    /** The picked folder as the person knows it, or null. */
    val folder: String? = null,
    /** When the copy was last known to be current. */
    val last: Long? = null,
    /** The folder could not be reached the last time. */
    val failed: Boolean = false,
)

/** Folders for the automatic copy; the screens' host knows how to pick one. */
interface Folders {
    /** The folder behind [id], which the host gave when it was picked. */
    fun open(id: String): BackupFolder

    /** How to show it. */
    fun label(id: String): String
}

/** What is not this app: a test puts something of its own here. */
class Outside(
    val server: (url: String, token: String?) -> ApiClient = { url, token -> ApiClient(url, token) },
    val mono: (token: String) -> Mono = { Mono(it) },
    val storage: (FolderAddress, user: String, password: String) -> Storage = ::openStorage,
    val nbu: () -> Nbu = { Nbu() },
    val market: () -> Market = { Market() },
    /** The time in seconds. */
    val clock: () -> Long = { System.currentTimeMillis() / MS },
    /** Runs something in the background after so many milliseconds. */
    val later: (ms: Long, () -> Unit) -> Unit = { _, _ -> },
) {
    private companion object {
        const val MS = 1000L
    }
}

/**
 * The whole app behind the screens. [background] runs what waits for the
 * network, one thing after another. [changed] is called after anything here
 * is new, from any thread.
 */
class AppModel(
    val store: Store,
    private val prefs: Prefs,
    private val background: Executor,
    private val today: () -> LocalDate = LocalDate::now,
    private val deviceName: String = "device",
    private val folders: Folders? = null,
    private val outside: Outside = Outside(),
) {
    var changed: () -> Unit = {}

    val folder = FolderModel(store, prefs, background, { changed() }, outside.storage)

    val rates = RatesModel(store, prefs, background, { changed() }, today, outside)

    val guide = GuideModel(store, prefs) { changed() }

    val coming = ComingModel(store, prefs, today, ::plan, ::ahead)

    val bank = BankModel(store, prefs, background, { changed() }, outside.mono, outside.clock)

    val statements = StatementModel(store, prefs)

    @Volatile
    var sync = SyncState()
        private set

    @Volatile
    var copy = CopyState()
        private set

    // Counts changes, so that several in a row make one copy.
    private val changes = AtomicInteger()

    val books: Books get() = store.books

    init {
        refresh { it }
        folder.refresh()
        store.onChange {
            refresh { it }
            folder.refresh()
            exchange()
            copySoon()
        }
    }

    /** Before the first entry the screens ask to start, to load a copy or to connect a server. */
    val isNew: Boolean get() = store.isEmpty

    // --- The start -------------------------------------------------------

    /** Opens the books with no server and no sign-in, and the guide over them. */
    fun start(w: Words, name: String, sharePercent: Int, someone: String) {
        guide.open()
        store.start(Catalog.starter(w, name.trim(), sharePercent))
        if (someone.isNotBlank()) addPerson(someone)
    }

    fun addPerson(name: String) = store.save(Person(store.newOperationId(), name))

    // --- Entry -----------------------------------------------------------

    /** An empty entry with the account of the last one. */
    fun newEntry(): Entry {
        val mine = Catalog.paying(books)
        val source = mine.find { it.id == prefs[LAST_SOURCE] } ?: mine.firstOrNull()
        return withRate(Entry(date = today().toString(), source = source?.let { Source.From(it.id) }))
    }

    /** Goes over to spending, income or a transfer. A common account does not come along to spending. */
    fun inMode(e: Entry, mode: Mode): Entry {
        val next = e.inMode(mode)
        return if (next.paidByFamily(books)) withRate(next.copy(source = newEntry().source, rate = "")) else next
    }

    /** Picks a category: who bears it follows the last purchase in it. */
    fun pickCategory(e: Entry, category: String): Entry {
        val next = e.copy(category = category)
        val bears = e.mode == Mode.EXPENSE || e.refund
        if (!bears || e.id != null || e.whose == Whose.SPLIT || e.source is Source.Someone) return next
        val before = prefs[WHOSE + category]?.let { v -> Whose.entries.find { it.name == v } } ?: return next
        return next.copy(whose = before)
    }

    /** Picks an account; its currency brings the last known rate along. */
    fun pickSource(e: Entry, s: Source): Entry = withRate(e.copy(source = s, rate = ""))

    private fun withRate(e: Entry): Entry {
        val currency = e.currency(books)
        return if (currency == Currency.BASE || e.rate.isNotEmpty()) e else e.copy(rate = Accounts.lastRate(books, currency))
    }

    /** Picks where a transfer goes; a loan takes its interest first. */
    fun pickTarget(e: Entry, target: String): Entry {
        val next = e.copy(target = target, interest = "")
        if (!next.repays(books)) return next
        val row = Loans.terms(books, target, LocalDate.parse(e.date))?.let { Loan.interest(it.left, it.percent) } ?: 0
        return if (row > 0) next.copy(interest = Entry.typed(row, next.targetAccount(books)!!.currency)) else next
    }

    /**
     * Keeps a loan: what is owed now, its terms and its monthly payment from
     * [source], which reminds of itself like any planned one. Without [terms],
     * as of a credit card, only the sum is kept.
     */
    fun saveLoan(a: Account, owed: Long, terms: LoanBody?, source: Source?) {
        store.save(a)
        val rate = Rates(books).of(a.currency)?.rate?.let { Rate(a.currency, it) } ?: Rate.BASE.takeIf { a.currency == Currency.BASE }
        if (rate != null) Accounts.count(store, a, -owed, rate, today().toString())
        if (terms == null) return
        store.save(LoanPlan(a.id, terms))
        val before = books.planned.find { it.body.target == a.id }
        val sum = Loans.schedule(books, a.id, LocalDate.parse(terms.next))?.first()?.sum
        if (source == null || sum == null) return
        val body =
            PlannedBody(
                terms.next,
                Every.MONTH,
                remind = before?.body?.remind ?: 0,
                mode = "transfer",
                amount = sum,
                source = (source as? Source.From)?.account,
                person = (source as? Source.Someone)?.person,
                target = a.id,
            )
        store.save(Planned(before?.id ?: store.newOperationId(), body))
    }

    /** No more payments of it are waited for; its history stays. */
    fun closeLoan(a: Account) {
        books.planned.filter { it.body.target == a.id }.forEach(store::delete)
        store.save(a.copy(closed = true))
    }

    fun plan(e: Entry): Plan = ahead(e).let { if (it is Plan.Ready && e.paidByFamily(books)) Plan.Not(Missing.PAYER) else it }

    // A payment planned from a common account still counts in what is ahead: who pays is asked when it is paid.
    private fun ahead(e: Entry): Plan = e.plan(books, store.rules(), store::newOperationId)

    /** Records it and returns the next empty entry, or null when something is missing. */
    fun record(e: Entry): Entry? {
        val ready = plan(e) as? Plan.Ready ?: return null
        val later = isLater(e)
        if (later || (e.id == null && e.every != Every.ONCE)) {
            store.save(Planned(store.newOperationId(), Payments(books).body(e, done = e.date.takeUnless { later })))
        }
        if (later) return withRate(e.next().copy(date = today().toString()))
        store.saveAll(ready.operations)
        if (e.lines.isNotEmpty()) {
            val id = ready.operations.first().first().id
            store.saveBank(books.bank.filter { it.id in e.lines }.map { it.copy(tx = id, skip = false) })
            return newEntry()
        }
        e.sourceAccount(books)?.takeIf { it.book == books.mine }?.let { prefs[LAST_SOURCE] = it.id }
        if (e.mode == Mode.EXPENSE && e.whose != Whose.SPLIT) prefs["$WHOSE${e.category}"] = e.whose.name
        return withRate(e.next().copy(date = if (e.id == null) e.date else today().toString()))
    }

    /** It is to come: recording it makes a plan and no operation. */
    fun isLater(e: Entry): Boolean = e.id == null && !e.refund && LocalDate.parse(e.date) > today()

    /** The app asks who holds the phone before it shows anything. */
    var guarded: Boolean
        get() = prefs[GUARDED] != null
        set(on) {
            prefs[GUARDED] = if (on) "1" else null
        }

    /** What the family owes me and what I hold of its money, both less by the smaller of the two. Returns how to take it back. */
    fun setOff(): (() -> Unit)? {
        val sum = FamilyView(books).toSetOff.takeIf { it > 0 } ?: return null
        val id = store.newOperationId()
        val owed = books.claim(Claim.BACK, books.me)
        store.save(store.rules().setOff(Facts(id, today().toString()), sum, owed, books.claim(Claim.BORROW, books.me)))
        return { store.delete(id) }
    }

    /** A transfer that counts as a gift was the share of an income. Returns how to take it back. */
    fun asShare(gift: Tx): () -> Unit {
        val before = books.operation(gift.id)
        val after = Settling.asShare(books, store.rules(), gift, store::newOperationId)
        store.saveAll(after)
        val made = after.map { it.first().id } - gift.id
        return {
            store.records.together {
                made.forEach(store::delete)
                store.save(before)
            }
        }
    }

    /** The bank's lines are sorted as they happened, not from the newest back. */
    var oldestFirst: Boolean
        get() = prefs[OLDEST_FIRST] != null
        set(on) {
            prefs[OLDEST_FIRST] = if (on) "1" else null
        }

    // --- What the bank knows ---------------------------------------------

    /**
     * The line is [operation], recorded by hand before. The bank knows the
     * exact sum and the place, so they fill in what was rounded or left
     * out. [other] is the same transfer in the other account's statement.
     * Returns how to take it back.
     */
    fun join(line: BankLine, operation: String, other: BankLine? = null): () -> Unit {
        val lines = listOfNotNull(line, other)
        val before = books.operation(operation)
        val after = exact(line, before).map { if (it.party.isEmpty()) it.copy(party = line.description) else it }
        if (after != before) store.save(after)
        store.saveBank(lines.map { it.copy(tx = operation, skip = false) })
        return {
            store.saveBank(lines)
            if (after != before) store.save(before)
        }
    }

    /** Those of [items] that may be recorded with one tap. */
    fun clear(items: List<InboxItem>): List<Clear> = Clear.of(items, books) { e -> if (isLater(e)) Plan.Not(Missing.AMOUNT) else plan(e) }

    /** Records them all. Returns how to take all of it back. */
    fun recordAll(all: List<Clear>): () -> Unit {
        fun take(c: Clear) = c.recorded?.let { join(c.item.line, it.operation.id, it.other) } ?: add(c.entry!!)
        val back = store.records.together { all.map(::take) }
        return { store.records.together { back.asReversed().forEach { it() } } }
    }

    private fun add(e: Entry): () -> Unit {
        val lines = books.bank.filter { it.id in e.lines }
        val made = (plan(e) as? Plan.Ready)?.operations ?: return {}
        store.saveAll(made)
        store.saveBank(lines.map { it.copy(tx = made.first().first().id, skip = false) })
        return {
            store.saveBank(lines)
            made.forEach { store.delete(it.first().id) }
        }
    }

    private fun exact(line: BankLine, halves: List<Tx>): List<Tx> {
        val e = Entry.of(halves, books)?.takeIf { it.mode == Mode.EXPENSE && it.whose != Whose.SPLIT } ?: return halves
        val sum = Entry.typed(kotlin.math.abs(line.amount), e.currency(books))
        if (sum == e.amount) return halves
        return (plan(e.copy(amount = sum)) as? Plan.Ready)?.operations?.singleOrNull() ?: return halves
    }

    /** A new operation for a line that looks like a recorded one but is not. */
    fun freshEntry(item: InboxItem): Entry = inbox().fresh(item.line)

    /** What waits to be sorted, with the jars that are linked. */
    fun inbox(): Inbox = Inbox(books, jars = bank.state.jarLinks)

    /** Nothing to record: another bank's fee that came back, a card check. Returns how to take it back. */
    fun skip(line: BankLine): () -> Unit {
        store.saveBank(listOf(line.copy(tx = null, skip = true)))
        return { store.saveBank(listOf(line)) }
    }

    /** An account beside the one at the bank that fills it; null when there is none, or the bank has not said a balance. */
    fun check(a: Account): BankCheck? {
        Jars(books, bank.state.jarLinks).check(a, bank.state.jars)?.let { return it }
        val link = bank.state.links.singleOrNull { it.account == a.id } ?: return null
        val mono = bank.state.accounts.find { it.id == link.mono } ?: return null
        return BankCheck.of(books, a, mono, link, store.bankBalances())
    }

    /** Call it every minute while the app is on the screen. */
    fun everyMinute() {
        exchange()
        bank.tick()
        rates.tick()
    }

    /** With the server or the folder, whichever is connected. */
    private fun exchange() {
        syncNow()
        folder.syncNow()
    }

    // --- The server ------------------------------------------------------

    /** Signs in and starts to sync. What is here and what is there join; nothing is lost. */
    fun connect(address: String, login: String, password: String) {
        val url = when (val r = ServerUrl.parse(address)) {
            is ServerUrl.Result.Ok -> r.url

            is ServerUrl.Result.Error -> {
                refresh { it.copy(problem = if (r.reason == "https_only") SyncProblem.HTTPS_ONLY else SyncProblem.BAD_ADDRESS) }
                return
            }
        }
        refresh { it.copy(running = true, problem = null) }
        background.execute {
            val problem = attempt(signingIn = true) {
                val answer = outside.server(url, null).login(login.trim(), password, deviceName)
                val (oldUrl, oldLogin) = prefs[ACCOUNT]?.split(' ') ?: listOf(null, null)
                if (oldUrl == url && oldLogin != answer.user.login) {
                    outside.server(url, answer.token).logout()
                    throw OtherAccountException()
                }
                prefs[ACCOUNT] = "$url ${answer.user.login}"
                prefs[TOKEN] = answer.token
                prefs[LOGIN] = answer.user.login
                prefs[SERVER] = url
                engine(url, answer.token).run()
            }
            refresh { it.copy(running = false, problem = problem) }
        }
    }

    private fun engine(url: String, token: String?) = SyncEngine(store, outside.server(url, token), prefs[ACCOUNT]!!)

    /** Ends this device's key. All records stay here and there. */
    fun disconnect() {
        val url = prefs[SERVER]
        val token = prefs[TOKEN]
        listOf(SERVER, TOKEN, LOGIN).forEach { prefs[it] = null }
        refresh { it.copy(problem = null) }
        if (url != null && token != null) background.execute { attempt { outside.server(url, token).logout() } }
    }

    /** One sync now, if a server is connected and none is running. */
    fun syncNow() {
        val url = prefs[SERVER] ?: return
        val token = prefs[TOKEN] ?: return
        synchronized(this) {
            if (sync.running) return
            sync = sync.copy(running = true)
        }
        changed()
        background.execute {
            val problem = attempt { engine(url, token).run() }
            refresh { it.copy(running = false, problem = problem) }
            // Recorded while this one was finishing.
            if (problem == null && sync.waiting > 0) syncNow()
        }
    }

    private fun attempt(signingIn: Boolean = false, block: () -> Unit): SyncProblem? = try {
        block()
        null
    } catch (e: ApiException) {
        when {
            e.status != UNAUTHORIZED -> SyncProblem.SERVER
            signingIn -> SyncProblem.WRONG_PASSWORD
            else -> SyncProblem.SIGN_IN_AGAIN
        }
    } catch (_: OtherAccountException) {
        SyncProblem.OTHER_ACCOUNT
    } catch (_: NotMoneylogException) {
        SyncProblem.SERVER
    } catch (_: IOException) {
        SyncProblem.UNREACHABLE
    }

    private fun refresh(f: (SyncState) -> SyncState) {
        synchronized(this) {
            sync = f(sync).copy(
                server = prefs[SERVER],
                login = prefs[LOGIN],
                last = prefs[ACCOUNT]?.let(store::lastSync),
                waiting = prefs[SERVER]?.let { engine(it, null).unsent } ?: 0,
            )
            copy = CopyState(
                folder = prefs[COPY_FOLDER]?.let { folders?.label(it) },
                last = prefs[COPY_AT]?.toLongOrNull(),
                failed = prefs[COPY_FAILED] != null,
            )
        }
        changed()
    }

    // --- The automatic copy ----------------------------------------------

    /**
     * Copies go to this folder from now on, the first one at once. On a new
     * device the newest copy found there is loaded first.
     */
    fun pickFolder(id: String?) {
        prefs[COPY_FOLDER] = id
        listOf(COPY_AT, COPY_HASH, COPY_FAILED).forEach { prefs[it] = null }
        refresh { it }
        if (id == null) return
        background.execute {
            if (isNew) attemptCopy { found -> found.newest()?.let { store.load(it.copy) } }
            if (!isNew) copyNow()
        }
    }

    private fun copySoon() {
        if (prefs[COPY_FOLDER] == null) return
        val mine = changes.incrementAndGet()
        outside.later(COPY_AFTER_MS) { if (changes.get() == mine) copyNow() }
    }

    /** Writes a copy if anything changed since the last one. Blocks: call it in the background. */
    fun copyNow() {
        if (isNew) return
        attemptCopy { auto ->
            val saved = auto.run(prefs[COPY_HASH])
            prefs[COPY_HASH] = saved.hash
            prefs[COPY_AT] = System.currentTimeMillis().toString()
        }
    }

    @Synchronized
    private fun attemptCopy(block: (AutoBackup) -> Unit) {
        val id = prefs[COPY_FOLDER] ?: return
        val from = folders ?: return
        prefs[COPY_FAILED] = try {
            block(AutoBackup(store, from.open(id)))
            null
        } catch (_: IOException) {
            "1"
        }
        refresh { it }
    }

    // --- A copy in a file ------------------------------------------------

    fun copyText(): String = store.backup().toJson()

    /** How many records came in, or null when [file] is not a copy. */
    fun loadCopy(file: ByteArray): Int? = Backup.parse(file)?.let(store::load)
    fun loadCopy(text: String): Int? = Backup.parse(text)?.let(store::load)

    fun table(w: Words, decimal: Char = DecimalFormatSymbols.getInstance().decimalSeparator): String = Csv.of(books, w, decimal)

    // --- Settings --------------------------------------------------------

    var sharePercent: Int
        get() = books.sharePercent
        set(v) = store.setSetting(books.family!!, Settings.SHARE, v.coerceIn(0, Settings.MAX_SHARE).toString())

    /** `ru`, `uk`, `en`, or null for the system's. */
    var language: String?
        get() = prefs[LANGUAGE]
        set(v) {
            prefs[LANGUAGE] = v
            changed()
        }

    /** `light`, `dark`, or null for the system's. */
    var theme: String?
        get() = prefs[THEME]
        set(v) {
            prefs[THEME] = v
            changed()
        }

    private companion object {
        const val SERVER = "server"
        const val TOKEN = "token"
        const val LOGIN = "login"
        const val ACCOUNT = "account"
        const val LANGUAGE = "language"
        const val THEME = "theme"
        const val LAST_SOURCE = "last_source"
        const val OLDEST_FIRST = "oldest_first"
        const val GUARDED = "guarded"
        const val WHOSE = "whose_"
        const val COPY_FOLDER = "copy_folder"
        const val COPY_AT = "copy_at"
        const val COPY_HASH = "copy_hash"
        const val COPY_FAILED = "copy_failed"
        const val COPY_AFTER_MS = 60_000L
        const val UNAUTHORIZED = 401
    }
}

private class OtherAccountException : IOException("the records here belong to another user")

private fun openStorage(a: FolderAddress, user: String, password: String): Storage = when (a) {
    is FolderAddress.WebDav -> WebDav(a.url, user, password, allowHttp = a.plain)
    is FolderAddress.Smb -> SmbFolder(a.host, a.share, a.path, user, password)
    is FolderAddress.Disk -> LocalFolder(File(a.path).toPath())
}
