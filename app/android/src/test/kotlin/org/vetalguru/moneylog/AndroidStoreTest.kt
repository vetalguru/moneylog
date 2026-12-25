package org.vetalguru.moneylog

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.vetalguru.moneylog.client.Store
import org.vetalguru.moneylog.screens.AppModel
import org.vetalguru.moneylog.screens.Mode
import org.vetalguru.moneylog.screens.Russian
import org.vetalguru.moneylog.screens.Source
import org.vetalguru.offlinesync.android.AndroidDb

/** The store on Android's SQLite, with a made-up person. */
@RunWith(RobolectricTestRunner::class)
class AndroidStoreTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun open() = AppModel(
        Store(AndroidDb.open(context, "test.db")),
        AndroidPrefs(context),
        background = { it.run() },
        today = { LocalDate.of(2027, 1, 15) },
    )

    @Test
    fun `records are there after a restart`() {
        val app = open()
        app.start(Russian, "Alex", 40, "Maria")
        app.record(app.newEntry().copy(amount = "450", category = "groceries", source = Source.From("my-card")))
        app.record(app.newEntry().inMode(Mode.INCOME).copy(amount = "1000", category = "salary", source = Source.From("my-card")))
        val before = app.books.operations
        assertEquals(4, before.size)
        val again = open()
        assertEquals(before, again.books.operations)
        assertEquals(550_00L, again.books.balance(again.books.account("my-card")!!))
        again.store.delete(before.first().id)
        assertEquals(2, open().books.operations.size)
    }

    /** Records of a version before offline-sync, in the tables it made. */
    @Test
    fun `the phone's records move into the new tables`() {
        val app = open()
        app.start(Russian, "Alex", 40, "Maria")
        app.record(app.newEntry().copy(amount = "450", category = "groceries", source = Source.From("my-card")))
        val copy = app.store.backup()
        val db = AndroidDb.open(context, "old.db")
        listOf(
            "CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)",
            "CREATE TABLE books (id TEXT PRIMARY KEY, kind TEXT NOT NULL UNIQUE)",
            """CREATE TABLE records (
                    book TEXT NOT NULL, kind TEXT NOT NULL, id TEXT NOT NULL, body TEXT NOT NULL,
                    updated_at INTEGER NOT NULL, device_id TEXT NOT NULL,
                    deleted INTEGER NOT NULL, pending INTEGER NOT NULL,
                    PRIMARY KEY (book, kind, id)) WITHOUT ROWID""",
            "PRAGMA user_version = 1",
        ).forEach { db.exec(it) }
        copy.books.forEach { db.exec("INSERT INTO books VALUES (?, ?)", it.id, it.kind.name) }
        for (r in copy.records) {
            db.exec("INSERT INTO records VALUES (?, ?, ?, ?, ?, ?, 0, 1)", r.book, r.kind, r.id, r.body.toString(), r.updatedAt, r.deviceId)
        }
        val now = Store(db)
        assertEquals(copy.records.toSet(), now.backup().records.toSet())
        assertEquals(app.books.operations, now.books.operations)
    }
}
