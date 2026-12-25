package org.vetalguru.moneylog

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.vetalguru.moneylog.client.Store
import org.vetalguru.moneylog.screens.AppModel
import org.vetalguru.moneylog.screens.Mode
import org.vetalguru.moneylog.screens.Russian
import org.vetalguru.moneylog.screens.Source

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

    @Test
    fun `half a change is no change`() {
        val db = AndroidDb.open(context, "tx.db")
        db.exec("CREATE TABLE t (a INTEGER)")
        assertThrows(IllegalStateException::class.java) {
            db.transaction {
                db.exec("INSERT INTO t VALUES (?)", 1L)
                error("no")
            }
        }
        assertTrue(db.query("SELECT a FROM t") { it.long(0) }.isEmpty())
        db.exec("INSERT INTO t VALUES (?)", 7L)
        assertEquals(listOf(7L), db.query("SELECT a FROM t WHERE a = ?", 7L) { it.long(0) })
    }
}
