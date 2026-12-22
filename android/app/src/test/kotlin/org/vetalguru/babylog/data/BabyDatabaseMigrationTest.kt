package org.vetalguru.babylog.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.vetalguru.babylog.model.Contact

/**
 * A database written by app 0.1.0 (schema 1, the exact tables Room made
 * for it) opens in the new app: records kept, contacts table added, the
 * cursor back to 0. Room checks the migrated schema against the entities
 * when it opens, so a wrong column fails here.
 */
@RunWith(AndroidJUnit4::class)
class BabyDatabaseMigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val kid = "5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f"

    private fun writeVersion1(name: String) {
        context.deleteDatabase(name)
        val file = context.getDatabasePath(name)
        file.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `children` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `birthDate` TEXT, `sex` TEXT, " +
                    "`deviceId` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, `deleted` INTEGER NOT NULL, `serverSeq` INTEGER, " +
                    "`pending` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `events` (`id` TEXT NOT NULL, `childId` TEXT NOT NULL, `type` TEXT NOT NULL, " +
                    "`startedAt` INTEGER NOT NULL, `endedAt` INTEGER, `payload` TEXT NOT NULL, `deviceId` TEXT NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL, `deleted` INTEGER NOT NULL, `authorUserId` INTEGER, `serverSeq` INTEGER, " +
                    "`pending` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_events_childId_type_startedAt` ON `events` (`childId`, `type`, `startedAt`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_events_pending` ON `events` (`pending`)")
            db.execSQL("CREATE TABLE IF NOT EXISTS `sync_state` (`id` INTEGER NOT NULL, `cursor` INTEGER NOT NULL, PRIMARY KEY(`id`))")
            db.execSQL("INSERT INTO children VALUES ('$kid', 'Малыш', '2026-11-30', NULL, 's26', 1797969600000, 0, 1, 0)")
            db.execSQL(
                "INSERT INTO events VALUES ('00000000-0000-4000-8000-000000000001', '$kid', 'diaper', 1797969000000, " +
                    "1797969000000, '{\"wet\":true,\"dirty\":false}', 's26', 1797969600000, 0, 1, 2, 1)",
            )
            db.execSQL("INSERT INTO sync_state VALUES (1, 42)")
            db.version = 1
        }
    }

    @Test
    fun upgradesFromVersion1() = runTest {
        writeVersion1("migration-test.db")
        val db = Room.databaseBuilder(context, BabyDatabase::class.java, "migration-test.db")
            .addMigrations(BabyDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()
        try {
            val store = LocalStore(db) { 1_797_969_600_000L }
            assertEquals(listOf("Малыш"), store.children().map { it.name })
            assertEquals(
                listOf("00000000-0000-4000-8000-000000000001"),
                store.pendingEvents().map { it.id },
                "a change not yet sent stays pending",
            )
            assertEquals(0L, store.cursor(), "cursor back to 0, so the other phone's contacts come in")
            assertEquals(emptyList(), store.contacts())
            val c = Contact(
                id = "7c3e9a51-2b4d-4f6a-9e8c-1d2f3a4b5c6d",
                name = "Др. Олена",
                role = "pediatrician",
                deviceId = "s26",
                updatedAt = 1_797_969_600_000L,
            )
            store.saveContact(c)
            assertEquals(listOf(c), store.contacts())
            assertEquals(2, db.openHelper.readableDatabase.version)
        } finally {
            db.close()
            context.deleteDatabase("migration-test.db")
        }
    }
}
