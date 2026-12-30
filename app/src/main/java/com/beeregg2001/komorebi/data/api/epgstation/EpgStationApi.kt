package com.beeregg2001.komorebi.data.api.epgstation

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.QueryMap

/**
 * EPGStation v2 REST API client.
 */
interface EpgStationApi {

    @GET("api/config")
    suspend fun getConfig(): EpgStationConfig

    @GET("api/channels")
    suspend fun getChannels(): List<EpgStationChannel>

    @GET("api/schedules")
    suspend fun getSchedules(
        @Query("startAt") startAt: Long,
        @Query("endAt") endAt: Long,
        @Query("isHalfWidth") isHalfWidth: Boolean = false,
        @QueryMap types: Map<String, Boolean>,
    ): List<EpgStationSchedule>

    @GET("api/schedules/broadcasting")
    suspend fun getBroadcastingSchedules(
        @Query("isHalfWidth") isHalfWidth: Boolean = false,
    ): List<EpgStationSchedule>

    @GET("api/recorded")
    suspend fun getRecordedPrograms(
        @Query("isHalfWidth") isHalfWidth: Boolean = false,
        @Query("offset") offset: Int = 0,
        @Query("limit") limit: Int = 30,
        @Query("isReverse") reverse: Boolean = false,
        @Query("channelId") channelId: Long? = null,
        @Query("genre") genre: Int? = null,
        @Query("keyword") keyword: String? = null,
    ): EpgStationRecordedResponse

    @GET("api/recorded/{recordedId}")
    suspend fun getRecordedProgram(
        @Path("recordedId") recordedId: Int,
        @Query("isHalfWidth") isHalfWidth: Boolean = false,
    ): EpgStationRecordedItem

    @GET("api/reserves")
    suspend fun getReserves(
        @Query("offset") offset: Int = 0,
        @Query("limit") limit: Int = 1000,
        @Query("isHalfWidth") isHalfWidth: Boolean = false,
    ): EpgStationReservesResponse

    @POST("api/reserves")
    suspend fun addReserve(
        @Body request: EpgStationAddReserveRequest,
    ): Response<EpgStationAddReserveResponse>

    @PUT("api/reserves/{reserveId}")
    suspend fun updateReserve(
        @Path("reserveId") reserveId: Int,
        @Body request: EpgStationUpdateReserveRequest,
    ): Response<Unit>

    @DELETE("api/reserves/{reserveId}")
    suspend fun deleteReserve(
        @Path("reserveId") reserveId: Int,
    ): Response<Unit>

    @GET("api/rules")
    suspend fun getRules(
        @Query("offset") offset: Int = 0,
        @Query("limit") limit: Int = 1000,
    ): EpgStationRulesResponse

    @GET("api/rules/{ruleId}")
    suspend fun getRule(
        @Path("ruleId") ruleId: Int,
    ): EpgStationRule

    @POST("api/rules")
    suspend fun addRule(
        @Body request: EpgStationRuleAddRequest,
    ): Response<EpgStationAddRuleResponse>

    @PUT("api/rules/{ruleId}")
    suspend fun updateRule(
        @Path("ruleId") ruleId: Int,
        @Body request: EpgStationRuleAddRequest,
    ): Response<Unit>

    @DELETE("api/rules/{ruleId}")
    suspend fun deleteRule(
        @Path("ruleId") ruleId: Int,
    ): Response<Unit>
}
