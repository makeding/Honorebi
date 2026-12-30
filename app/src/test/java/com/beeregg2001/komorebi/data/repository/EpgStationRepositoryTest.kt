package com.beeregg2001.komorebi.data.repository

import com.beeregg2001.komorebi.data.api.epgstation.EpgStationAddReserveRequest
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationAddReserveResponse
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationAddRuleResponse
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationApi
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationChannel
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationConfig
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationDataMapper
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationDropLog
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationLiveStreamConfig
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationLiveTsConfig
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationProgram
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationRecordedItem
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationRecordedResponse
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationReserveItem
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationReservesResponse
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationRule
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationRuleAddRequest
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationRuleGenre
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationRuleReserveOption
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationRuleSearchOption
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationRuleTime
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationRulesResponse
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationSchedule
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationStreamConfig
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationStreamModeItem
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationUpdateReserveRequest
import com.beeregg2001.komorebi.data.api.epgstation.EpgStationVideoFile
import com.beeregg2001.komorebi.data.model.Genre
import com.beeregg2001.komorebi.data.model.ProgramSearchCondition
import com.beeregg2001.komorebi.data.model.ProgramSearchConditionDate
import com.beeregg2001.komorebi.data.model.ProgramSearchConditionService
import com.beeregg2001.komorebi.data.model.RecordSettings
import com.beeregg2001.komorebi.data.model.RecordingFolder
import com.beeregg2001.komorebi.data.model.ReservationConditionAddRequest
import com.beeregg2001.komorebi.data.model.ReservationConditionUpdateRequest
import com.beeregg2001.komorebi.data.model.ReserveRecordSettings
import com.beeregg2001.komorebi.data.model.ReserveRequest
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response

class EpgStationRepositoryTest {

    private class FakeEpgStationApi : EpgStationApi {
        var config = EpgStationConfig(
            streamConfig = EpgStationStreamConfig(
                live = EpgStationLiveStreamConfig(
                    ts = EpgStationLiveTsConfig(
                        m2ts = listOf(
                            EpgStationStreamModeItem("1080p"),
                            EpgStationStreamModeItem("720p"),
                        )
                    )
                )
            )
        )
        var channels = listOf(
            EpgStationChannel(
                id = 3273601024L,
                serviceId = 1024L,
                networkId = 32736L,
                name = "NHK総合1・東京",
                channelType = "GR",
                channel = "27",
                remoteControlKeyId = 1,
            ),
            EpgStationChannel(
                id = 400101L,
                serviceId = 101L,
                networkId = 4L,
                name = "NHK BS",
                channelType = "BS",
                channel = "101",
                remoteControlKeyId = 1,
            ),
        )
        var schedules: List<EpgStationSchedule> = emptyList()
        var recordedResponse = EpgStationRecordedResponse()
        var recordedItem = EpgStationRecordedItem(
            id = 42,
            channelId = 3273601024L,
            startAt = 1_700_000_000_000L,
            endAt = 1_700_001_800_000L,
            name = "テスト録画番組",
            description = "番組概要",
            extended = "詳細テキスト",
            genre1 = 0x7,
            subGenre1 = 0x0,
            thumbnails = listOf(99),
            videoFiles = listOf(
                EpgStationVideoFile(id = 1001, name = "TS", filename = "test.ts", type = "ts"),
                EpgStationVideoFile(id = 1002, name = "MP4", filename = "test.mp4", type = "encoded"),
            ),
            dropLog = EpgStationDropLog(dropCnt = 2L),
        )
        var reservesResponse = EpgStationReservesResponse()
        var rulesResponse = EpgStationRulesResponse()
        var ruleById: MutableMap<Int, EpgStationRule> = mutableMapOf()

        var lastRecordedOffset: Int? = null
        var lastRecordedLimit: Int? = null
        var lastRecordedReverse: Boolean? = null
        var lastRecordedChannelId: Long? = null
        var lastRecordedGenre: Int? = null
        var lastRecordedKeyword: String? = null
        var lastAddedReserve: EpgStationAddReserveRequest? = null
        var lastUpdatedReserve: Pair<Int, EpgStationUpdateReserveRequest>? = null
        var lastDeletedReserveId: Int? = null
        var deleteReserveStatusCode: Int = 200
        var lastAddedRule: EpgStationRuleAddRequest? = null
        var lastUpdatedRule: Pair<Int, EpgStationRuleAddRequest>? = null
        var lastDeletedRuleId: Int? = null
        var lastScheduleTypes = emptyMap<String, Boolean>()

        override suspend fun getConfig(): EpgStationConfig = config

        override suspend fun getChannels(): List<EpgStationChannel> = channels

        override suspend fun getSchedules(
            startAt: Long,
            endAt: Long,
            isHalfWidth: Boolean,
            types: Map<String, Boolean>,
        ): List<EpgStationSchedule> {
            lastScheduleTypes = types
            return schedules
        }

        override suspend fun getBroadcastingSchedules(isHalfWidth: Boolean): List<EpgStationSchedule> =
            schedules

        override suspend fun getRecordedPrograms(
            isHalfWidth: Boolean,
            offset: Int,
            limit: Int,
            reverse: Boolean,
            channelId: Long?,
            genre: Int?,
            keyword: String?,
        ): EpgStationRecordedResponse {
            lastRecordedOffset = offset
            lastRecordedLimit = limit
            lastRecordedReverse = reverse
            lastRecordedChannelId = channelId
            lastRecordedGenre = genre
            lastRecordedKeyword = keyword
            return recordedResponse
        }

        override suspend fun getRecordedProgram(recordedId: Int, isHalfWidth: Boolean): EpgStationRecordedItem =
            recordedItem

        override suspend fun getReserves(
            offset: Int,
            limit: Int,
            isHalfWidth: Boolean,
        ): EpgStationReservesResponse = reservesResponse

        override suspend fun addReserve(request: EpgStationAddReserveRequest): Response<EpgStationAddReserveResponse> {
            lastAddedReserve = request
            return Response.success(EpgStationAddReserveResponse(reserveId = 555))
        }

        override suspend fun updateReserve(
            reserveId: Int,
            request: EpgStationUpdateReserveRequest,
        ): Response<Unit> {
            lastUpdatedReserve = reserveId to request
            return Response.success(Unit)
        }

        override suspend fun deleteReserve(reserveId: Int): Response<Unit> {
            lastDeletedReserveId = reserveId
            return if (deleteReserveStatusCode in 200..299) {
                Response.success(Unit)
            } else {
                Response.error(
                    deleteReserveStatusCode,
                    "{}".toResponseBody("application/json".toMediaType()),
                )
            }
        }

        override suspend fun getRules(offset: Int, limit: Int): EpgStationRulesResponse = rulesResponse

        override suspend fun getRule(ruleId: Int): EpgStationRule =
            ruleById[ruleId] ?: error("Rule $ruleId not found")

        override suspend fun addRule(request: EpgStationRuleAddRequest): Response<EpgStationAddRuleResponse> {
            lastAddedRule = request
            return Response.success(EpgStationAddRuleResponse(ruleId = 777))
        }

        override suspend fun updateRule(
            ruleId: Int,
            request: EpgStationRuleAddRequest,
        ): Response<Unit> {
            lastUpdatedRule = ruleId to request
            return Response.success(Unit)
        }

        override suspend fun deleteRule(ruleId: Int): Response<Unit> {
            lastDeletedRuleId = ruleId
            return Response.success(Unit)
        }
    }

    @Test
    fun `getChannels maps terrestrial and BS channels with present and following programs`() = runBlocking {
        val now = 1_700_000_500_000L
        val api = FakeEpgStationApi().apply {
            schedules = listOf(
                EpgStationSchedule(
                    channel = channels[0],
                    programs = listOf(
                        EpgStationProgram(
                            id = 101L,
                            channelId = 3273601024L,
                            startAt = 1_700_000_000_000L,
                            endAt = 1_700_001_000_000L,
                            name = "現在の番組",
                            description = "今の概要",
                            genre1 = 0x0,
                            subGenre1 = 0x0,
                        ),
                        EpgStationProgram(
                            id = 102L,
                            channelId = 3273601024L,
                            startAt = 1_700_001_000_000L,
                            endAt = 1_700_002_800_000L,
                            name = "次の番組",
                        ),
                    ),
                )
            )
        }
        val repo = EpgStationRepository.createForTest(api, { "http://192.168.1.10:8888" }, { now })

        val result = repo.getChannels()

        assertEquals(1, result.terrestrial?.size)
        assertEquals(1, result.bs?.size)
        val nhk = result.terrestrial!!.first()
        assertEquals("3273601024", nhk.id)
        assertEquals("27", nhk.channelNumber)
        assertEquals("現在の番組", nhk.programPresent?.title)
        assertEquals("ニュース・報道", nhk.programPresent?.genres?.firstOrNull()?.major)
        assertEquals("次の番組", nhk.programFollowing?.title)
        assertEquals(1800, nhk.programFollowing?.duration)
    }

    @Test
    fun `getLiveStreamUrl and getChannelLogoUrl resolve configured base URL and mode`() = runBlocking {
        val api = FakeEpgStationApi()
        val repo = EpgStationRepository.createForTest(api, { "http://192.168.1.10:8888/" })

        assertEquals(listOf("1080p" to "0", "720p" to "1"), repo.getLiveStreamQualities().map { it.label to it.value })
        assertEquals(
            "http://192.168.1.10:8888/api/streams/live/3273601024/m2ts?mode=1",
            repo.getLiveStreamUrl("3273601024", "720p"),
        )
        assertEquals(
            "http://192.168.1.10:8888/api/channels/3273601024/logo",
            repo.getChannelLogoUrl("epgstation_3273601024"),
        )
    }

    @Test
    fun `getLiveStreamUrl throws clear error when host is blank`() = runBlocking {
        val repo = EpgStationRepository.createForTest(FakeEpgStationApi(), { "" })
        val failure = runCatching { repo.getLiveStreamUrl("3273601024", "1080p") }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
    }

    @Test
    fun `getRecordedPrograms and searchRecordedPrograms map pagination, filters, and video metadata`() = runBlocking {
        val api = FakeEpgStationApi()
        api.recordedResponse = EpgStationRecordedResponse(records = listOf(api.recordedItem), total = 1)
        val repo = EpgStationRepository.createForTest(api, { "http://192.168.1.10:8888" })

        val page2 = repo.getRecordedPrograms(
            page = 2,
            order = "asc",
            channelId = "3273601024",
            genre = "アニメ・特撮",
        )
        assertEquals(30, api.lastRecordedOffset)
        assertEquals(30, api.lastRecordedLimit)
        assertEquals(true, api.lastRecordedReverse)
        assertEquals(3273601024L, api.lastRecordedChannelId)
        assertEquals(0x7, api.lastRecordedGenre)

        val item = page2.recordedPrograms.first()
        assertEquals(42, item.id)
        assertEquals("テスト録画番組", item.title)
        assertEquals("MP4", item.recordedVideo.containerFormat)
        assertEquals(1002, item.recordedVideo.id)
        assertTrue(item.isPartiallyRecorded)
        assertEquals("http://192.168.1.10:8888/api/thumbnails/99", item.apiThumbnailUrl)
        assertEquals("アニメ・特撮", item.genres?.firstOrNull()?.major)

        repo.searchRecordedPrograms(keyword = "ニュース", page = 1, order = "desc")
        assertEquals("ニュース", api.lastRecordedKeyword)
        assertEquals(0, api.lastRecordedOffset)
        assertEquals(false, api.lastRecordedReverse)
    }

    @Test
    fun `getRecordStreamUrl selects encoded video file and getTiledThumbnailUrl returns null`() = runBlocking {
        val api = FakeEpgStationApi()
        val repo = EpgStationRepository.createForTest(api, { "http://192.168.1.10:8888" })

        assertEquals(
            "http://192.168.1.10:8888/api/videos/1002",
            repo.getRecordStreamUrl(videoId = 42, quality = "1080p", sessionId = "s1"),
        )
        assertNull(repo.getTiledThumbnailUrl(42))
    }

    @Test
    fun `reserves CRUD maps EPGStation reserves and treats 404 delete as success`() = runBlocking {
        val now = 1_700_000_500_000L
        val api = FakeEpgStationApi().apply {
            reservesResponse = EpgStationReservesResponse(
                total = 2,
                reserves = listOf(
                    EpgStationReserveItem(
                        id = 10,
                        programId = 9001L,
                        channelId = 3273601024L,
                        startAt = 1_700_000_000_000L,
                        endAt = 1_700_001_000_000L,
                        name = "録画中予約",
                    ),
                    EpgStationReserveItem(
                        id = 11,
                        programId = 9002L,
                        channelId = 3273601024L,
                        startAt = 1_700_002_000_000L,
                        endAt = 1_700_003_000_000L,
                        name = "競合予約",
                        isConflict = true,
                    ),
                ),
            )
        }
        val repo = EpgStationRepository.createForTest(api, { "http://192.168.1.10:8888" }, { now })

        val reserves = repo.getReserves().getOrThrow()
        assertEquals(2, reserves.size)
        assertTrue(reserves[0].isRecordingInProgress)
        assertEquals("Full", reserves[0].recordingAvailability)
        assertFalse(reserves[1].isRecordingInProgress)
        assertEquals("Unavailable", reserves[1].recordingAvailability)

        assertTrue(
            repo.addReserve(
                ReserveRequest(
                    programId = "9003",
                    recordSettings = ReserveRecordSettings(isEnabled = true, recordingFolders = listOf("anime")),
                )
            ).isSuccess
        )
        assertEquals(9003L, api.lastAddedReserve?.programId)
        assertEquals("anime", api.lastAddedReserve?.saveOption?.directory)

        assertTrue(
            repo.updateReserve(
                10,
                ReserveRequest(
                    programId = "9001",
                    recordSettings = ReserveRecordSettings(isEnabled = false),
                )
            ).isSuccess
        )
        assertEquals(10, api.lastUpdatedReserve?.first)
        assertEquals(false, api.lastUpdatedReserve?.second?.option?.enable)

        api.deleteReserveStatusCode = 404
        assertTrue(repo.deleteReservation(10).isSuccess)
        assertEquals(10, api.lastDeletedReserveId)
    }

    @Test
    fun `reservation conditions CRUD maps rules and round-trips genres and times`() = runBlocking {
        val api = FakeEpgStationApi()
        val sampleRule = EpgStationRule(
            id = 77,
            reservesCnt = 3,
            searchOption = EpgStationRuleSearchOption(
                keyword = "機動戦士",
                ignoreKeyword = "再",
                name = true,
                description = false,
                extended = false,
                channelIds = listOf(3273601024L),
                genres = listOf(EpgStationRuleGenre(genre = 0x7, subGenre = 0x0)),
                times = listOf(EpgStationRuleTime(start = 23, range = 2, week = 0b0000010)), // Mon 23:00-01:00
                isFree = true,
                durationMin = 1500,
                durationMax = 3600,
                avoidDuplicate = true,
                periodToAvoidDuplicate = 7,
            ),
            reserveOption = EpgStationRuleReserveOption(
                enable = true,
                avoidDuplicate = true,
                periodToAvoidDuplicate = 7,
            ),
        )
        api.rulesResponse = EpgStationRulesResponse(rules = listOf(sampleRule), total = 1)
        api.ruleById[77] = sampleRule

        val repo = EpgStationRepository.createForTest(api, { "http://192.168.1.10:8888" })
        val conditions = repo.getReservationConditions().getOrThrow()
        assertEquals(1, conditions.size)
        val cond = conditions.first()
        assertEquals(77, cond.id)
        assertEquals(3, cond.reservationCount)
        assertEquals("機動戦士", cond.programSearchCondition.keyword)
        assertTrue(cond.programSearchCondition.isTitleOnly)
        assertEquals("FreeOnly", cond.programSearchCondition.broadcastType)
        assertEquals(25, cond.programSearchCondition.durationRangeMin)
        assertEquals(60, cond.programSearchCondition.durationRangeMax)
        assertEquals("アニメ・特撮", cond.programSearchCondition.genreRanges?.firstOrNull()?.major)
        assertEquals(1, cond.programSearchCondition.dateRanges?.firstOrNull()?.startDayOfWeek)

        val addResult = repo.addReservationCondition(
            ReservationConditionAddRequest(
                programSearchCondition = ProgramSearchCondition(
                    keyword = "特番",
                    genreRanges = listOf(Genre("アニメ・特撮", "国内アニメ")),
                    serviceRanges = listOf(ProgramSearchConditionService(32736, 0, 1024)),
                    dateRanges = listOf(ProgramSearchConditionDate(1, 22, 0, 1, 23, 0)),
                    durationRangeMin = 30,
                ),
                recordSettings = RecordSettings(
                    isEnabled = true,
                    recordingFolders = listOf(RecordingFolder("special")),
                ),
            )
        )
        assertTrue(addResult.isSuccess)
        assertEquals("特番", api.lastAddedRule?.searchOption?.keyword)
        assertEquals(listOf(3273601024L), api.lastAddedRule?.searchOption?.channelIds)
        assertEquals(1800, api.lastAddedRule?.searchOption?.durationMin)
        assertEquals("special", api.lastAddedRule?.saveOption?.directory)

        val updateResult = repo.updateReservationCondition(
            77,
            ReservationConditionUpdateRequest(
                programSearchCondition = cond.programSearchCondition,
                recordSettings = cond.recordSettings,
            ),
        )
        assertTrue(updateResult.isSuccess)
        assertEquals(77, updateResult.getOrNull()?.id)

        assertTrue(repo.deleteReservationCondition(77).isSuccess)
        assertEquals(77, api.lastDeletedRuleId)
    }

    @Test
    fun `getEpgPrograms and getPinnedEpgPrograms filter by channelType and pinned IDs`() = runBlocking {
        val api = FakeEpgStationApi().apply {
            schedules = listOf(
                EpgStationSchedule(
                    channel = channels[0],
                    programs = listOf(
                        EpgStationProgram(
                            id = 201L,
                            channelId = channels[0].id,
                            startAt = 1_700_000_000_000L,
                            endAt = 1_700_001_800_000L,
                            name = "地上波番組",
                        )
                    ),
                ),
                EpgStationSchedule(
                    channel = channels[1],
                    programs = listOf(
                        EpgStationProgram(
                            id = 202L,
                            channelId = channels[1].id,
                            startAt = 1_700_000_000_000L,
                            endAt = 1_700_001_800_000L,
                            name = "BS番組",
                        )
                    ),
                ),
            )
        }
        val repo = EpgStationRepository.createForTest(api, { "http://192.168.1.10:8888" })

        val grOnly = repo.getEpgPrograms(channelType = "GR")
        assertEquals(mapOf("GR" to true, "GR-ALT" to true, "BS" to false, "CS" to false, "SKY" to false, "BS4K" to false), api.lastScheduleTypes)
        assertEquals(1, grOnly.size)
        assertEquals("地上波番組", grOnly.first().programs.first().title)

        val pinned = repo.getPinnedEpgPrograms("400101")
        assertEquals(1, pinned.size)
        assertEquals("BS番組", pinned.first().programs.first().title)

        // Verify ISO round-trip helper
        val iso = EpgStationDataMapper.formatEpochMsToIso(1_700_000_000_000L)
        assertEquals(1_700_000_000_000L, EpgStationDataMapper.parseIsoToEpochMs(iso))
    }
}
