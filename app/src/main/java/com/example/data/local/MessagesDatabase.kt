package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [ThreadMetaEntity::class], version = 2, exportSchema = false)
abstract class MessagesDatabase : RoomDatabase() {
    abstract fun threadMetaDao(): ThreadMetaDao

    companion object {
        @Volatile
        private var INSTANCE: MessagesDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE thread_meta ADD COLUMN hiddenTimestamp INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getInstance(context: Context): MessagesDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MessagesDatabase::class.java,
                    "messages_organization.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
