package org.vetalguru.babylog.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

// exportSchema stays off until the first schema change: version 2 brings
// the exported schemas and migration tests.
@Database(
    entities = [ChildEntity::class, EventEntity::class, SyncState::class],
    version = 1,
    exportSchema = false,
)
abstract class BabyDatabase : RoomDatabase() {
    abstract fun records(): RecordsDao

    companion object {
        @Volatile private var instance: BabyDatabase? = null

        /** The app's one database, shared by the screens and the sync worker. */
        fun get(context: Context): BabyDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(context.applicationContext, BabyDatabase::class.java, "babylog.db")
                    .build().also { instance = it }
            }
    }
}
