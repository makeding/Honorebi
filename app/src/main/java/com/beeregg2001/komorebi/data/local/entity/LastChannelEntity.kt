package com.beeregg2001.komorebi.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.beeregg2001.komorebi.data.local.AppDatabase

@Entity(tableName = "last_watched_channel")
data class LastChannelEntity(
    @PrimaryKey(autoGenerate = true) val id: Int = 0, // 常に1つのレコードを更新
    val channelId: String,
    val name: String,
    val type: String,
    val channelNumber: String?,
    val networkId: Long,
    val serviceId: Long,
    val updatedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "'default'")
    val profileId: String = AppDatabase.DEFAULT_PROFILE_ID,
)