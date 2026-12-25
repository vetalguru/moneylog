package org.vetalguru.moneylog.screens

import java.time.LocalDate
import org.vetalguru.moneylog.client.FolderAddress
import org.vetalguru.moneylog.client.Mono
import org.vetalguru.moneylog.client.Store
import org.vetalguru.offlinesync.Storage
import org.vetalguru.offlinesync.jdbc.JdbcDb

val DAY: LocalDate = LocalDate.of(2027, 1, 15)

class MapPrefs : Prefs {
    val map = HashMap<String, String>()
    override fun get(key: String) = map[key]
    override fun set(key: String, value: String?) {
        if (value == null) map.remove(key) else map[key] = value
    }
}

/** A device with made-up people: Alex keeps the books, Maria also pays for the family. */
class Desk(
    name: String = "d",
    start: Boolean = true,
    someone: String = "Maria",
    folders: Folders? = null,
    later: (Long, () -> Unit) -> Unit = { _, _ -> },
    mono: (String) -> Mono = { Mono(it) },
    seconds: () -> Long = { System.currentTimeMillis() / 1000 },
    storage: (FolderAddress, String, String) -> Storage = { _, _, _ -> error("no folder here") },
    store: Store? = null,
    val prefs: MapPrefs = MapPrefs(),
) {
    var clock = 1_798_000_000_000L
    private var n = 0
    val store = store ?: Store(JdbcDb.inMemory(), now = { clock++ }, newId = { "$name-${++n}" })
    val app = AppModel(this.store, prefs, background = { it.run() }, today = { DAY }, folders = folders, outside = Outside(mono = mono, storage = storage, clock = seconds, later = later))

    init {
        if (start) app.start(Russian, "Alex", 40, someone)
    }

    val books get() = app.books
    val maria get() = books.people.single { it.name == "Maria" }

    fun type(text: String, e: Entry = app.newEntry()) = text.fold(e) { x, c -> x.press(c.toString()) }

    fun buy(sum: String, whose: Whose = Whose.SHARED, category: String = "groceries", from: Source = Source.From("my-card"), party: String = "") = put(type(sum).copy(category = category, whose = whose, party = party).let { app.pickSource(it, from) })

    fun earn(sum: String, to: String = "my-card") = put(type(sum, app.newEntry().inMode(Mode.INCOME)).copy(category = "salary").let { app.pickSource(it, Source.From(to)) })

    fun put(e: Entry): String {
        val before = books.operations.map { it.id }.toSet()
        checkNotNull(app.record(e)) { "${app.plan(e)}" }
        return books.operations.first { it.id !in before }.id
    }

    fun balance(account: String) = books.balance(books.account(account)!!)
    fun missing(e: Entry) = (app.plan(e) as? Plan.Not)?.missing
    fun effect(e: Entry) = (app.plan(e) as Plan.Ready).effect
}
