package com.jurnalcore.domain.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [PaperEntity::class, PaperFtsEntity::class, DuplicateLogEntity::class],
    version = 1,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class JurnalDatabase : RoomDatabase() {
    abstract fun paperDao(): PaperDao
    abstract fun duplicateDao(): DuplicateDao

    companion object {
        fun build(context: Context): JurnalDatabase =
            Room.databaseBuilder(context.applicationContext, JurnalDatabase::class.java, "jurnalcore.db").build()
    }
}
