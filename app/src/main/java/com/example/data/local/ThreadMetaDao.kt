package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ThreadMetaDao {
    @Query("SELECT * FROM thread_meta")
    fun observeAll(): Flow<List<ThreadMetaEntity>>

    @Query("SELECT * FROM thread_meta WHERE threadKey = :threadKey LIMIT 1")
    suspend fun getByKey(threadKey: String): ThreadMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(meta: ThreadMetaEntity)

    @Query("UPDATE thread_meta SET customCategoryId = NULL")
    suspend fun clearAllCategoryOverrides()

    @Query("UPDATE thread_meta SET isHidden = 0, hiddenTimestamp = 0")
    suspend fun unhideAll()
}
