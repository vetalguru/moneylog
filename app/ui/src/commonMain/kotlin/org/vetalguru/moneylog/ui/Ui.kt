package org.vetalguru.moneylog.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import java.time.YearMonth
import org.vetalguru.moneylog.client.Books
import org.vetalguru.moneylog.client.Goal
import org.vetalguru.moneylog.screens.AppModel
import org.vetalguru.moneylog.screens.BondDraft
import org.vetalguru.moneylog.screens.Count
import org.vetalguru.moneylog.screens.DepositDraft
import org.vetalguru.moneylog.screens.Entry
import org.vetalguru.moneylog.screens.Folders
import org.vetalguru.moneylog.screens.Goals
import org.vetalguru.moneylog.screens.InboxItem
import org.vetalguru.moneylog.screens.LoanDraft
import org.vetalguru.moneylog.screens.OperationRow
import org.vetalguru.moneylog.screens.Payment
import org.vetalguru.moneylog.screens.Scope
import org.vetalguru.moneylog.screens.Words

/** What the phone and the computer do in their own ways. */
interface Host : Folders {
    val version: String

    /** The system's language code, such as `uk`. */
    val language: String

    /** It has a home screen with widgets, and reminders. */
    val isPhone: Boolean

    /** Asks where to put [text] and puts it there. [done] tells whether it did. */
    fun saveFile(name: String, text: String, done: (Boolean) -> Unit)

    /** Asks for a file. [done] gets what is in it, nothing when it cannot be read, and is not called when none is chosen. */
    fun openFile(done: (ByteArray) -> Unit)

    /** Puts [text] on the clipboard. It is a secret: the system must not show it. */
    fun copySecret(text: String)

    /** Asks the person to let the app remind of payments. Asking again does nothing. */
    fun allowReminders()

    /**
     * Asks for a picture, from what is stored or from the camera. [done] gets a small JPEG with nothing
     * in it but the picture (no place, no time), or null when it cannot be read.
     */
    fun pickPicture(camera: Boolean, done: (ByteArray?) -> Unit)

    /** A JPEG to be drawn, or null when it is broken. */
    fun picture(jpeg: ByteArray): ImageBitmap?

    /** Null where there is no such question. */
    val guard: Guard? get() = null

    /** Asks for a folder. [done] gets its id for [Folders.open]; nothing happens when none is chosen. */
    fun pickFolder(done: (String) -> Unit)
}

/** The system's question who holds the phone: a fingerprint, a face or the phone's PIN. */
interface Guard {
    /** The phone has a lock of its own. */
    val ready: Boolean

    /** Asks with [title] over the question. */
    fun ask(title: String, done: (Boolean) -> Unit)
}

enum class Tab(val icon: String) {
    ENTRY("entry"),
    OPERATIONS("operations"),
    BUDGET("budget"),
    FAMILY("family"),
    ACCOUNTS("accounts"),

    /** On a phone it opens from the corner of the other screens, not from the bar. */
    SETTINGS("settings"),
    ;

    fun name(w: Words) = when (this) {
        ENTRY -> w.entry
        OPERATIONS -> w.operations
        BUDGET -> w.budget
        FAMILY -> w.family
        ACCOUNTS -> w.accounts
        SETTINGS -> w.settings
    }
}

/** What the budget screen shows. */
enum class BudgetPart { LIMITS, PLAN, PAYMENTS, CHARTS, OUTLOOK, GOALS }

/** What the screens watch. Lives as long as the app, across a turn of the phone. */
class Ui(val model: AppModel, val host: Host) {
    var books: Books by mutableStateOf(model.books)
        private set
    var sync by mutableStateOf(model.sync)
        private set
    var folder by mutableStateOf(model.folder.state)
        private set
    var copy by mutableStateOf(model.copy)
        private set
    var bank by mutableStateOf(model.bank.state)
        private set
    var ratesOn by mutableStateOf(model.rates.on)
        private set
    var rateProblems by mutableStateOf(model.rates.problems)
        private set
    var ratesLast by mutableStateOf(model.rates.last)
        private set
    var guide by mutableStateOf(model.guide.step)
        private set
    var inbox: List<InboxItem> by mutableStateOf(model.inbox().items(model.oldestFirst))
        private set
    var oldestFirst by mutableStateOf(model.oldestFirst)
        private set
    var isNew by mutableStateOf(model.isNew)
        private set
    var words by mutableStateOf(words())
        private set
    var language by mutableStateOf(model.language)
        private set
    var theme by mutableStateOf(model.theme)
        private set

    var guarded by mutableStateOf(model.guarded)
        private set

    /** Nothing is shown until [unlock]. */
    var locked by mutableStateOf(model.guarded)
        private set

    var tab by mutableStateOf(Tab.ENTRY)
    var scope by mutableStateOf(Scope.ALL)
    var entry by mutableStateOf(if (model.isNew) Entry("2000-01-01") else model.newEntry())

    /** A recorded operation that is open over the list. */
    var open: OperationRow? by mutableStateOf(null)

    /** What is looked for in the list of operations, and in which month. */
    var query by mutableStateOf("")
    var queryMonth: String? by mutableStateOf(null)

    var budgetPart by mutableStateOf(BudgetPart.LIMITS)

    /** The month whose plan is open; null for the whole year. */
    var planMonth: String? by mutableStateOf(YearMonth.now().toString())

    val yearOpen: Boolean get() = budgetPart == BudgetPart.PLAN && planMonth == null

    /** A planned payment that is open over the list. */
    var payment: Payment? by mutableStateOf(null)

    /** A goal that is being bought. */
    var buying: Goal? by mutableStateOf(null)

    /** The calculators are open, at this one. */
    var counting: Count? by mutableStateOf(null)

    /** What is typed there, kept until the app is closed. */
    var loanDraft by mutableStateOf(LoanDraft())
    var depositDraft by mutableStateOf(DepositDraft())
    var bondDraft by mutableStateOf(BondDraft())

    /** The list of what the bank knows is open. */
    var sorting by mutableStateOf(false)

    /** Those of them that are clear are looked over, to be recorded all at once. */
    var clearing by mutableStateOf(false)

    /** One line of it is being filled in by hand. */
    var sortEntry: Entry? by mutableStateOf(null)

    /** Said once at the bottom, with something to take back. */
    var notice: Notice? by mutableStateOf(null)

    init {
        model.changed = ::refresh
    }

    /** Turns the lock on or off. Either way only who can open the phone does. */
    fun guard(on: Boolean) {
        host.guard?.ask(words.guard.title) { yes ->
            if (!yes) return@ask
            model.guarded = on
            guarded = on
        }
    }

    /** The app was out of sight for long. */
    fun lock() {
        locked = guarded
    }

    fun unlock() {
        val g = host.guard
        // The phone's own lock was taken off, and only its owner can do that.
        if (g == null || !g.ready) locked = false else g.ask(words.guard.ask) { if (it) locked = false }
    }

    private fun sorted() = model.inbox().items(model.oldestFirst)

    /** The order in which the bank's lines are sorted. */
    fun sortFrom(oldest: Boolean) {
        model.oldestFirst = oldest
        oldestFirst = oldest
        inbox = sorted()
    }

    // From any thread: the screens see all of it at once.
    private fun refresh() = Snapshot.withMutableSnapshot {
        val started = isNew && !model.isNew
        val before = books to bank.jarLinks
        books = model.books
        sync = model.sync
        folder = model.folder.state
        copy = model.copy
        bank = model.bank.state
        ratesOn = model.rates.on
        rateProblems = model.rates.problems
        ratesLast = model.rates.last
        // An account of the entry may have been put away in the guide.
        if (guide != null && model.guide.step == null && !isNew) entry = model.newEntry()
        guide = model.guide.step
        if (books !== before.first || bank.jarLinks != before.second) inbox = sorted()
        isNew = model.isNew
        words = words()
        language = model.language
        theme = model.theme
        if (started) entry = model.newEntry()
    }

    private fun words() = Words.of(model.language ?: host.language)

    /** Records what is typed. Says nothing when something is missing: the button does. */
    fun record(e: Entry): Boolean {
        val before = books.planned
        val next = model.record(e) ?: return false
        model.books.planned.firstOrNull { it !in before }?.let { p ->
            host.allowReminders()
            if (model.isLater(e)) took(words.scheduled) { model.store.delete(p) }
        }
        if (e.id == null) entry = next
        return true
    }

    fun recordFromBank(e: Entry): Boolean {
        val before = books.operations.map { it.id }.toSet()
        if (model.record(e) == null) return false
        val made = model.books.operations.map { it.id }.filter { it !in before }.distinct()
        took(words.recorded) { made.forEach(model.store::delete) }
        return true
    }

    /** Says what was done with a line of the bank's, and how to take it back. */
    fun took(text: String, back: () -> Unit) {
        notice = Notice(text, words.undo, back)
    }

    /** Records what was paid for a planned payment. For another sum it offers to change the plan too. */
    fun pay(x: Payment, e: Entry): Boolean {
        val undo = model.coming.pay(x, e) ?: return false
        val other = model.coming.otherSum(x, e)
        if (other == null) {
            took(words.recorded, undo)
        } else {
            val planned = words.money(x.planned.body.amount, e.currency(books))
            notice = Notice(words.planWas(planned), words.changePlanToo) { model.coming.plan(x, other) }
        }
        return true
    }

    /** Records the purchase of a goal; its savings are free then. */
    fun buy(g: Goal, e: Entry): Boolean {
        val before = books.operations.map { it.id }.toSet()
        if (model.record(e) == null) return false
        // For a day ahead it only waits, and the goal with it.
        val made = model.books.operations.firstOrNull { it.id !in before }?.id ?: return true
        Goals.buy(model.store, g, made)
        took(words.recorded) {
            model.store.delete(made)
            model.store.save(g)
        }
        return true
    }

    /** Opens a payment to be confirmed: from a reminder, by its operation. */
    fun confirm(operation: String) {
        goPayments()
        payment = model.coming.payments.next.find { it.operation == operation }
        paying = payment != null
    }

    /** The open payment is being confirmed: its sum can be changed. */
    var paying by mutableStateOf(false)

    fun delete(id: String) {
        model.store.delete(id)
        notice = Notice(words.deleted, words.undo) { model.store.restore(id) }
    }

    fun go(t: Tab) {
        tab = t
        sorting = false
        clearing = false
    }

    /** An empty entry; what was typed and not recorded stays unless a category is asked for. */
    fun goEntry(category: String?) {
        if (category != null && !isNew) entry = model.pickCategory(model.newEntry(), category)
        go(Tab.ENTRY)
    }

    fun goPart(part: BudgetPart) {
        budgetPart = part
        go(Tab.BUDGET)
    }

    /** The operations of a category, in one month or in all of them. */
    fun goCategory(name: String, shared: Boolean, month: String?) {
        scope = if (shared) Scope.SHARED else Scope.MINE
        query = name
        queryMonth = month
        go(Tab.OPERATIONS)
    }

    fun goPayments() {
        budgetPart = BudgetPart.PAYMENTS
        go(Tab.BUDGET)
    }

    /** One step back inside the app. False when there is nowhere to go. */
    fun back(): Boolean = when {
        counting != null -> true.also { counting = null }
        payment != null -> true.also { payment = null }
        buying != null -> true.also { buying = null }
        guide != null -> model.guide.back() || true.also { model.guide.close() }
        sortEntry != null -> true.also { sortEntry = null }
        open != null -> true.also { open = null }
        clearing -> true.also { clearing = false }
        sorting -> true.also { sorting = false }
        tab != Tab.ENTRY -> true.also { tab = Tab.ENTRY }
        else -> false
    }
}

class Notice(val text: String, val action: String? = null, val act: () -> Unit = {})

val LocalUi = staticCompositionLocalOf<Ui> { error("no Ui") }
