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
        fun open(context: Context): BabyDatabase =
            Room.databaseBuilder(context, BabyDatabase::class.java, "babylog.db").build()
    }
}
