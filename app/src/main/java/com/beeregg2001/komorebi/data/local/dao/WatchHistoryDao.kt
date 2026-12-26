package com.beeregg2001.komorebi.data.local.dao

import androidx.room.*
import com.beeregg2001.komorebi.data.local.AppDatabase
import com.beeregg2001.komorebi.data.local.entity.WatchHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface WatchHistoryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(history: WatchHistoryEntity)

    // ★追加: リストを一括で保存する（N+1問題解消用）
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateAll(histories: List<WatchHistoryEntity>)

    // 最新30件を取得するFlow
    @Query("SELECT * FROM watch_history WHERE profileId = :profileId ORDER BY watchedAt DESC LIMIT 30")
    fun getAllHistory(profileId: String = AppDatabase.DEFAULT_PROFILE_ID): Flow<List<WatchHistoryEntity>>

    @Query("SELECT * FROM watch_history WHERE profileId = :profileId ORDER BY watchedAt DESC LIMIT 50")
    suspend fun getAllHistoryOnce(profileId: String = AppDatabase.DEFAULT_PROFILE_ID): List<WatchHistoryEntity>

    // IDによる個別取得（メタデータ引き継ぎ用）
    @Query("SELECT * FROM watch_history WHERE profileId = :profileId AND id = :id")
    suspend fun getById(id: Int, profileId: String = AppDatabase.DEFAULT_PROFILE_ID): WatchHistoryEntity?

    // ★追加: 複数のIDから一括で取得する（N+1問題解消用）
    @Query("SELECT * FROM watch_history WHERE profileId = :profileId AND id IN (:ids)")
    suspend fun getByIds(ids: List<Int>, profileId: String = AppDatabase.DEFAULT_PROFILE_ID): List<WatchHistoryEntity>

    @Query("DELETE FROM watch_history WHERE profileId = :profileId AND id = :id")
    suspend fun deleteById(id: Int, profileId: String = AppDatabase.DEFAULT_PROFILE_ID)

    @Query("DELETE FROM watch_history WHERE profileId = :profileId")
    suspend fun clearForProfile(profileId: String)

    // ★追加: 履歴の全削除
    @Query("DELETE FROM watch_history")
    suspend fun clearAll()
}
