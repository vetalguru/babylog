package org.vetalguru.babylog.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

// Migrations are written by hand and tested against the exact schema of the
// version before (data/BabyDatabaseMigrationTest).
@Database(
    entities = [ChildEntity::class, EventEntity::class, ContactEntity::class, SyncState::class],
    version = 2,
    exportSchema = false,
)
abstract class BabyDatabase : RoomDatabase() {
    abstract fun records(): RecordsDao

    companion object {
        /** 2 (0.2.0): contacts. The cursor goes back to 0 so contacts added on the other phone come in. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `contacts` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `role` TEXT NOT NULL, " +
                        "`phone` TEXT, `telegram` TEXT, `note` TEXT, `deviceId` TEXT NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                        "`deleted` INTEGER NOT NULL, `serverSeq` INTEGER, `pending` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                )
                db.execSQL("UPDATE sync_state SET cursor = 0")
            }
        }

        @Volatile private var instance: BabyDatabase? = null

        /** The app's one database, shared by the screens and the sync worker. */
        fun get(context: Context): BabyDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(context.applicationContext, BabyDatabase::class.java, "babylog.db")
                    .addMigrations(MIGRATION_1_2)
                    .build().also { instance = it }
            }
    }
}
