package com.beeregg2001.komorebi.data.repository

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import com.beeregg2001.komorebi.data.local.AppDatabase
import com.beeregg2001.komorebi.data.local.dao.LastChannelDao
import com.beeregg2001.komorebi.data.local.entity.LastChannelEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "LastChannel_Repo"

/**
 * アプリ内で最後に視聴したチャンネル履歴（ザッピング・レジューム用）を
 * ローカルDB（Room）で管理するためのリポジトリです。
 */
@Singleton
class LastChannelRepository @Inject constructor(
    private val lastChannelDao: LastChannelDao
) {
    private val _activeProfileId = MutableStateFlow(DEFAULT_PROFILE_ID)
    val activeProfileId: StateFlow<String> = _activeProfileId.asStateFlow()

    fun switchProfile(profileId: String) {
        _activeProfileId.value = profileId.ifBlank { DEFAULT_PROFILE_ID }
    }

    /**
     * アプリ内で最後に視聴したチャンネル（放送局）のリストをローカルDBから取得します。
     */
    @kotlin.OptIn(ExperimentalCoroutinesApi::class)
    fun getLastChannels(): Flow<List<LastChannelEntity>> =
        _activeProfileId.flatMapLatest { pid ->
            lastChannelDao.getLastChannels(pid)
        }

    @OptIn(UnstableApi::class)
    suspend fun saveLastChannel(entity: LastChannelEntity) {
        val profileId = _activeProfileId.value
        lastChannelDao.insertOrUpdate(entity.copy(profileId = profileId))
        Log.d(TAG, "Channel saved: ${entity.name} (profile=$profileId)")
    }

    /**
     * チャンネルの視聴履歴をすべて消去します（設定画面からのリセット用）。
     */
    suspend fun clearLastChannels() {
        lastChannelDao.clearForProfile(_activeProfileId.value)
    }

    suspend fun clearProfileData(profileId: String) {
        lastChannelDao.clearForProfile(profileId.ifBlank { DEFAULT_PROFILE_ID })
    }

    companion object {
        const val DEFAULT_PROFILE_ID = AppDatabase.DEFAULT_PROFILE_ID
    }
}