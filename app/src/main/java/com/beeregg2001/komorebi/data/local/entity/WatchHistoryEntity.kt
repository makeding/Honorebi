package com.beeregg2001.komorebi.data.local.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import com.beeregg2001.komorebi.data.local.AppDatabase

@Entity(
    tableName = "watch_history",
    primaryKeys = ["profileId", "id"],
)
data class WatchHistoryEntity(
    val id: Int,
    val title: String,
    val description: String,
    val detailJson: String?, // ★ MapからStringに変更し、JSONとして保存する
    val startTime: String,
    val endTime: String,
    val duration: Double,
    val videoId: Int,
    val playbackPosition: Double = 0.0,
    val watchedAt: Long = System.currentTimeMillis(),
    val tileColumns: Int = 1,
    val tileRows: Int = 1,
    val tileInterval: Double = 10.0,
    val tileWidth: Int = 320,
    val tileHeight: Int = 180,
    @ColumnInfo(defaultValue = "'default'")
    val profileId: String = AppDatabase.DEFAULT_PROFILE_ID,
)