package org.vetalguru.moneylog

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import org.vetalguru.moneylog.client.Db

/** The phone's own SQLite. */
class AndroidDb private constructor(private val db: SQLiteDatabase) : Db {
    override fun exec(sql: String, vararg args: Any?) = db.execSQL(sql, args)

    // Android binds only strings in a query; a comparison with a number
    // column turns them back into numbers.
    override fun <T> query(sql: String, vararg args: Any?, read: (Db.Row) -> T): List<T> =
        db.rawQuery(sql, args.map { it.toString() }.toTypedArray()).use { c ->
            val row = CursorRow(c)
            buildList(c.count) { while (c.moveToNext()) add(read(row)) }
        }

    override fun <T> transaction(block: () -> T): T {
        check(!db.inTransaction()) { "a transaction inside a transaction" }
        db.beginTransaction()
        try {
            return block().also { db.setTransactionSuccessful() }
        } finally {
            db.endTransaction()
        }
    }

    override fun close() = db.close()

    private class CursorRow(private val c: Cursor) : Db.Row {
        override fun long(i: Int): Long = c.getLong(i)
        override fun text(i: Int): String = c.getString(i)
    }

    companion object {
        fun open(context: Context, name: String): AndroidDb = AndroidDb(context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null))
    }
}
