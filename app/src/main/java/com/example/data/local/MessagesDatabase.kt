package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [ThreadMetaEntity::class], version = 1, exportSchema = false)
abstract class MessagesDatabase : RoomDatabase() {
    abstract fun threadMetaDao(): ThreadMetaDao

    companion object {
        @Volatile
        private var INSTANCE: MessagesDatabase? = null

        fun getInstance(context: Context): MessagesDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MessagesDatabase::class.java,
                    "messages_organization.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
