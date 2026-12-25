package org.vetalguru.moneylog.client

import org.vetalguru.moneylog.core.AccountRef
import org.vetalguru.moneylog.core.Facts
import org.vetalguru.moneylog.core.Part
import org.vetalguru.moneylog.core.Payer
import org.vetalguru.offlinesync.Db
import org.vetalguru.offlinesync.jdbc.JdbcDb

/** Made-up accounts and categories for the tests. */
val STARTER = Starter(
    me = "Alex",
    sharePercent = 40,
    accounts = listOf(
        Account("my-card", Starter.MINE, "Card", AccountType.CARD, order = 1),
        Account("my-cash", Starter.MINE, "Cash", AccountType.CASH, order = 2),
        Account("common-card", Starter.FAMILY, "Common card", AccountType.CARD, order = 1),
    ),
    categories = listOf(
        Category("food", Starter.MINE, "Food", order = 1),
        Category("food", Starter.FAMILY, "Food", order = 1),
        Category("salary", Starter.MINE, "Salary", income = true),
    ),
)

/** A device with its own database and a clock the test moves. */
class Device(name: String, val db: Db = JdbcDb.inMemory(), start: Boolean = true) {
    var clock = 1_798_000_000_000L
    private var n = 0
    val store = Store(db, now = { clock }, newId = { "$name-${++n}" })

    init {
        if (start) store.start(STARTER)
    }

    val books get() = store.books
    fun ref(id: String): AccountRef = books.account(id)!!.ref

    /** A purchase from my card, in whole hryvnias. Returns its id. */
    fun buy(shared: Long, own: Long = 0, id: String = store.newOperationId(), date: String = "2027-01-15", party: String = ""): String {
        val parts = listOf(Part("food", shared * 100, shared = true), Part("food", own * 100, shared = false)).filter { it.amount > 0 }
        clock += 1000
        store.save(store.rules().expense(Facts(id, date, party), Payer.Me(ref("my-card")), parts))
        return id
    }
}
