package com.beeregg2001.komorebi.data.api

import com.beeregg2001.komorebi.data.model.*
import com.beeregg2001.komorebi.data.model.ChannelApiResponse
import com.google.gson.JsonObject
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.*

interface KonomiApi {
    // --- ユーザー ---
    @GET("api/users/me")
    suspend fun getCurrentUser(): KonomiUser

    @GET("api/settings/client/watched-history")
    suspend fun getSyncedWatchHistory(@Tag target: HistorySyncBackendTarget): WatchedHistoryPayload

    @PUT("api/settings/client/watched-history")
    suspend fun updateSyncedWatchHistory(
        @Body request: WatchedHistoryPayload,
        @Tag target: HistorySyncBackendTarget,
    ): WatchedHistoryPayload

    @DELETE("api/settings/client/watched-history/{videoId}")
    suspend fun deleteSyncedWatchHistoryItem(
        @Path("videoId") videoId: Int,
        @Tag target: HistorySyncBackendTarget,
    ): WatchedHistoryPayload

    @DELETE("api/settings/client/watched-history")
    suspend fun clearSyncedWatchHistory(
        @Tag target: HistorySyncBackendTarget,
    ): WatchedHistoryPayload

    @GET("api/settings/client")
    suspend fun getClientSettings(
        @Tag target: HistorySyncBackendTarget,
    ): JsonObject

    @PUT("api/settings/client")
    suspend fun updateClientSettings(
        @Body request: JsonObject,
        @Tag target: HistorySyncBackendTarget,
    ): Response<Unit>

    // --- チャンネル ---
    @GET("api/channels")
    suspend fun getChannels(): Response<ChannelApiResponse>

    @POST("api/streams/live/sessions")
    suspend fun createLiveStreamSession(@Body request: LiveStreamSessionRequest, @Tag target: LiveSessionBackendTarget): LiveStreamSessionResponse

    @DELETE("api/streams/live/sessions/{sessionId}")
    suspend fun closeLiveStreamSession(@Path("sessionId") sessionId: String, @Tag target: LiveSessionBackendTarget): Response<Unit>

    // --- 録画番組 ---
    @GET("api/videos")
    suspend fun getRecordedPrograms(
        @Query("page") page: Int = 1,
        @Query("order") order: String = "desc",
        @Query("channel_id") channelId: String? = null,
        @Query("genre") genre: String? = null
    ): RecordedApiResponse

    @GET("api/videos/search")
    suspend fun searchVideos(
        @Query("query") keyword: String,
        @Query("page") page: Int = 1,
        @Query("order") order: String = "desc"
    ): RecordedApiResponse

    @GET("api/videos/series/{series_id}")
    suspend fun getRecordedProgramsBySeries(
        @Path("series_id") seriesId: Int,
        @Query("page") page: Int = 1,
        @Query("order") order: String = "desc"
    ): RecordedApiResponse

    @GET("api/series")
    suspend fun getSeriesList(
        @Query("page") page: Int = 1,
        @Query("order") order: String = "desc"
    ): SeriesApiResponse

    /** Series which HonomiTV has classified as currently airing/recently airing. */
    @GET("api/series/on-air")
    suspend fun getOnAirSeries(): OnAirSeriesApiResponse

    /** Lightweight metadata used by the expanded On Air detail panel. */
    @GET("api/series/{series_id}/summary")
    suspend fun getSeriesSummary(@Path("series_id") seriesId: Int): SeriesProgram

    // ★追加: 個別の録画番組詳細を取得 (詳細情報を含む完全なデータ)
    @GET("api/videos/{video_id}")
    suspend fun getRecordedProgram(@Path("video_id") videoId: Int): RecordedProgram

    @GET("api/videos/{video_id}/available-channels")
    suspend fun getVideoAvailableChannels(@Path("video_id") videoId: Int): List<VideoAvailableChannel>

    @POST("api/videos/{video_id}/reanalyze")
    suspend fun reanalyzeVideo(
        @Path("video_id") videoId: Int,
        @Query("selected_service_id") selectedServiceId: Int? = null,
        @Query("files_only") filesOnly: Boolean = false,
    ): Response<Unit>

    // --- 視聴維持 ---
    @PUT("api/streams/video/{videoId}/{quality}/keep-alive")
    suspend fun keepAlive(
        @Path("videoId") videoId: Int,
        @Path("quality") quality: String,
        @Query("session_id") sessionId: String
    ): Response<Unit>

    // --- マイリスト ---
    @GET("api/mylists")
    suspend fun getBookmarks(): List<KonomiProgram>

    @GET("api/videos")
    suspend fun getRecordedProgramsByIds(
        @Query("order") order: String = "ids",
        @Query("page") page: Int = 1,
        @Query("ids") ids: List<Int>,
    ): RecordedApiResponse

    // --- キャプチャ ---
    @GET("api/captures")
    suspend fun getCaptures(
        @Query("order") order: String = "CapturedAtDesc",
        @Query("limit") limit: Int = 60,
        @Query("cursor") cursor: String? = null,
        @Query("capture_program_id") captureProgramId: Int? = null,
        @Query("recorded_program_id") recordedProgramId: Int? = null,
        @Query("is_favorite") isFavorite: Boolean? = null,
        @Query("tag_ids") tagIds: List<Int>? = null,
        @Query("query") query: String? = null,
    ): CapturesResponse

    @GET("api/captures/programs")
    suspend fun getCapturePrograms(
        @Query("order") order: String = "BroadcastAtDesc",
        @Query("limit") limit: Int = 40,
        @Query("cursor") cursor: String? = null,
    ): CaptureProgramsResponse

    @GET("api/captures/tags")
    suspend fun getCaptureTags(): List<CaptureTagItem>

    @POST("api/captures/tags")
    suspend fun createCaptureTag(@Body request: CaptureTagRequest): CaptureTagItem

    @DELETE("api/captures/tags/{tagId}")
    suspend fun deleteCaptureTag(@Path("tagId") tagId: Int): Response<Unit>

    @POST("api/captures/favorites")
    suspend fun addCaptureFavorites(@Body request: CaptureIDsRequest): Response<Unit>

    @retrofit2.http.HTTP(method = "DELETE", path = "api/captures/favorites", hasBody = true)
    suspend fun removeCaptureFavorites(@Body request: CaptureIDsRequest): Response<Unit>

    @POST("api/captures/tags/{tagId}/items")
    suspend fun addCaptureTagItems(
        @Path("tagId") tagId: Int,
        @Body request: CaptureIDsRequest,
    ): Response<Unit>

    @retrofit2.http.HTTP(method = "DELETE", path = "api/captures/tags/{tagId}/items", hasBody = true)
    suspend fun removeCaptureTagItems(
        @Path("tagId") tagId: Int,
        @Body request: CaptureIDsRequest,
    ): Response<Unit>

    @retrofit2.http.HTTP(method = "DELETE", path = "api/captures", hasBody = true)
    suspend fun deleteCaptures(@Body request: CaptureIDsRequest): CaptureDeleteResult

    @Multipart
    @POST("api/captures")
    suspend fun uploadCapture(
        @Part image: MultipartBody.Part,
        @Part("file_modified_at") fileModifiedAt: RequestBody? = null,
    ): CaptureItem

    // --- 視聴履歴 ---
    @GET("api/histories")
    suspend fun getWatchHistory(): List<KonomiHistoryProgram>

    @POST("api/histories")
    suspend fun updateWatchHistory(@Body request: HistoryUpdateRequest): Response<Unit>

    // --- 実況 ---
    @GET("api/jikkyo/{channelId}")
    suspend fun getJikkyoInfo(@Path("channelId") channelId: String): JikkyoResponse

    @GET("api/videos/{videoId}/jikkyo")
    suspend fun getArchivedJikkyo(@Path("videoId") videoId: Int): ArchivedJikkyoResponse

    // ★追加 (HonomiTV ローカル拡張): 録画ファイル内の指定時刻直前のキーフレーム位置を解決する
    @GET("api/videos/{videoId}/seek-position")
    suspend fun getSeekPosition(
        @Path("videoId") videoId: Int,
        @Query("time") timeSeconds: Double,
    ): SeekPositionResponse

    // --- 予約関連 ---
    @GET("api/recording/reservations")
    suspend fun getReserves(): ReserveApiResponse

    // 予約追加 (新しいリクエストボディに対応)
    @POST("api/recording/reservations")
    suspend fun addReserve(@Body request: ReserveRequest): Response<Unit>

    // ★追加: 予約更新 (ID指定でPUT)
    @PUT("api/recording/reservations/{reservation_id}")
    suspend fun updateReserve(
        @Path("reservation_id") reservationId: Int,
        @Body request: ReserveRequest
    ): Response<Unit>

    // 予約削除
    @DELETE("api/recording/reservations/{reservation_id}")
    suspend fun deleteReservation(@Path("reservation_id") reservationId: Int): Response<Unit>

    // =================================================================================
    // キーワード自動予約条件 (EPG予約) 関連 API
    // =================================================================================

    // 1. 自動予約条件の一覧取得
    @GET("api/recording/conditions")
    suspend fun getReservationConditions(): ReservationConditionsResponse

    // 2. 自動予約条件の新規登録 (成功時は 201 Created が返る)
    @POST("api/recording/conditions")
    suspend fun addReservationCondition(@Body request: ReservationConditionAddRequest): Response<Unit>

    // 3. 自動予約条件の個別取得
    @GET("api/recording/conditions/{reservation_condition_id}")
    suspend fun getReservationCondition(
        @Path("reservation_condition_id") conditionId: Int
    ): ReservationCondition

    // 4. 自動予約条件の更新 (更新後のデータがそのまま返ってくる仕様)
    @PUT("api/recording/conditions/{reservation_condition_id}")
    suspend fun updateReservationCondition(
        @Path("reservation_condition_id") conditionId: Int,
        @Body request: ReservationConditionUpdateRequest
    ): ReservationCondition

    // 5. 自動予約条件の削除 (成功時は 204 No Content が返る)
    @DELETE("api/recording/conditions/{reservation_condition_id}")
    suspend fun deleteReservationCondition(
        @Path("reservation_condition_id") conditionId: Int
    ): Response<Unit>

    // EPG
    @GET("api/programs/toru-counts")
    suspend fun getToruCounts(): Map<String, ToruCount>

    @GET("api/programs/toru-ranking")
    suspend fun getToruRanking(
        @Query("channel_type") channelType: String? = null,
        @Query("genre") genre: String? = null,
        @Query("page") page: Int = 1,
    ): ToruRankingResponse

    @GET("api/programs/gguide")
    suspend fun getGGuide(): GGuideCollection

    @GET("api/programs/timetable")
    suspend fun getEpgPrograms(
        @Query("start_time") startTime: String? = null,
        @Query("end_time") endTime: String? = null,
        @Query("channel_type") channelType: String? = null,
        @Query("pinned_channel_ids") pinnedChannelIds: String? = null
    ): EpgChannelResponse
}
