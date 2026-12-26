package org.vetalguru.moneylog.screens

import java.time.LocalDate
import org.vetalguru.moneylog.client.Account
import org.vetalguru.moneylog.client.AccountType
import org.vetalguru.moneylog.client.Store
import org.vetalguru.moneylog.core.Currency
import org.vetalguru.moneylog.core.Facts
import org.vetalguru.moneylog.core.Part
import org.vetalguru.moneylog.core.Payer
import org.vetalguru.moneylog.core.Rate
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
    outside: Outside = Outside(),
    /** The device before the app was started again. */
    before: Desk? = null,
) {
    var clock = 1_798_000_000_000L
    private var n = 0
    val prefs: MapPrefs = before?.prefs ?: MapPrefs()
    val store: Store = before?.store ?: Store(JdbcDb.inMemory(), now = { clock++ }, newId = { "$name-${++n}" })
    val app = AppModel(store, prefs, background = { it.run() }, today = { DAY }, folders = folders, outside = outside)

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

    /** A purchase straight from a common account, as versions up to 0.5 recorded it. */
    fun fromCommon(sum: Long, whose: Whose = Whose.SHARED, category: String = "groceries", account: String = "common-card", rate: Rate = Rate.BASE): String {
        val id = store.newOperationId()
        val part = Part(category, sum, whose == Whose.SHARED)
        store.save(store.rules().expense(Facts(id, DAY.toString(), "Market"), Payer.Common(books.account(account)!!.ref), listOf(part), rate))
        return id
    }

    /** An account of my own in dollars. */
    fun dollars() = Source.From("my-usd").also { store.save(Account("my-usd", books.mine!!, "Dollars", AccountType.CASH, Currency.USD, order = 3)) }

    fun balance(account: String) = books.balance(books.account(account)!!)
    fun missing(e: Entry) = (app.plan(e) as? Plan.Not)?.missing
    fun effect(e: Entry) = (app.plan(e) as Plan.Ready).effect
}
