package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "thread_meta")
data class ThreadMetaEntity(
    @PrimaryKey val threadKey: String,
    val customCategoryId: String? = null,
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val isHidden: Boolean = false,
    val hiddenTimestamp: Long = 0L,
    val markedReadTimestamp: Long = 0L,
    val forcedUnread: Boolean = false
)
