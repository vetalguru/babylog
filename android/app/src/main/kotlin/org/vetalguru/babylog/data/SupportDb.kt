package org.vetalguru.babylog.data

import androidx.sqlite.db.SupportSQLiteDatabase
import org.vetalguru.offlinesync.Db

/**
 * offline-sync's tables in Room's database: Room does not mind tables it
 * does not know, and a change of the library and of the app's own tables in
 * one transaction are saved together.
 */
class SupportDb(private val db: SupportSQLiteDatabase) : Db {
    override fun exec(sql: String, vararg args: Any?) = db.execSQL(sql, args)

    override fun <T> query(sql: String, vararg args: Any?, read: (Db.Row) -> T): List<T> = db.query(sql, args).use { c ->
        val row = object : Db.Row {
            override fun long(i: Int): Long = c.getLong(i)
            override fun text(i: Int): String = c.getString(i)
        }
        buildList(c.count) { while (c.moveToNext()) add(read(row)) }
    }

    override fun <T> transaction(block: () -> T): T {
        db.beginTransaction()
        try {
            return block().also { db.setTransactionSuccessful() }
        } finally {
            db.endTransaction()
        }
    }

    /** Room closes its database itself. */
    override fun close() = Unit
}
