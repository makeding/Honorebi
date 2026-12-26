package com.beeregg2001.komorebi.data.local.dao

import androidx.room.*
import com.beeregg2001.komorebi.data.local.AppDatabase
import com.beeregg2001.komorebi.data.local.entity.LastChannelEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface LastChannelDao {
    // ★ 修正: channelId(文字列)ではなく、全国共通の networkId と serviceId の組み合わせで重複判定を行う
    @Query("DELETE FROM last_watched_channel WHERE profileId = :profileId AND channelId NOT LIKE 'tif:%' AND networkId = :networkId AND serviceId = :serviceId")
    suspend fun deleteByNetworkAndServiceId(
        networkId: Long,
        serviceId: Long,
        profileId: String = AppDatabase.DEFAULT_PROFILE_ID,
    )

    @Query("DELETE FROM last_watched_channel WHERE profileId = :profileId AND channelId = :channelId")
    suspend fun deleteByChannelId(
        channelId: String,
        profileId: String = AppDatabase.DEFAULT_PROFILE_ID,
    )

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: LastChannelEntity)

    // リポジトリから呼ぶためのトランザクション
    @Transaction
    suspend fun insertOrUpdate(entity: LastChannelEntity) {
        if (entity.channelId.startsWith("tif:")) {
            deleteByChannelId(entity.channelId, entity.profileId)
        } else {
            deleteByNetworkAndServiceId(entity.networkId, entity.serviceId, entity.profileId)
        }
        insert(entity)
    }

    @Query("SELECT * FROM last_watched_channel WHERE profileId = :profileId ORDER BY updatedAt DESC LIMIT 10")
    fun getLastChannels(profileId: String = AppDatabase.DEFAULT_PROFILE_ID): Flow<List<LastChannelEntity>>

    @Query("SELECT * FROM last_watched_channel WHERE profileId = :profileId AND ((:tif AND channelId LIKE 'tif:%') OR (NOT :tif AND channelId NOT LIKE 'tif:%')) ORDER BY updatedAt DESC LIMIT 10")
    fun getLastChannelsForBackend(
        tif: Boolean,
        profileId: String = AppDatabase.DEFAULT_PROFILE_ID,
    ): Flow<List<LastChannelEntity>>

    @Query("DELETE FROM last_watched_channel WHERE profileId = :profileId")
    suspend fun clearForProfile(profileId: String)

    @Query("DELETE FROM last_watched_channel")
    suspend fun clearAll()
}
