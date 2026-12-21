package com.beeregg2001.komorebi.viewmodel

import com.beeregg2001.komorebi.data.repository.ChannelLogoCache
import com.beeregg2001.komorebi.ui.video.player.ProgramDetailRequest
import com.beeregg2001.komorebi.data.model.RecordedChannel
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import com.beeregg2001.komorebi.data.model.SeekPositionResponse

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.model.ArchivedComment
import com.beeregg2001.komorebi.data.model.CmSection
import com.beeregg2001.komorebi.data.model.RecordedApiResponse
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.data.repository.KonomiRepository
import com.beeregg2001.komorebi.data.repository.NHKExclusionRepository
import com.beeregg2001.komorebi.data.repository.RecordProvider
import com.beeregg2001.komorebi.data.repository.WatchHistoryRepository
import com.beeregg2001.komorebi.ui.video.player.ChapterInfo
import com.beeregg2001.komorebi.ui.video.player.matchesQuickSeriesProgram
import com.beeregg2001.komorebi.ui.video.player.policy.selectNaturalEpisodePrograms
import com.beeregg2001.komorebi.ui.player.HdrToneMapping
import com.beeregg2001.komorebi.ui.player.PlaybackQualityCatalog
import com.beeregg2001.komorebi.ui.player.recorded.RecordedPlaybackSourceResolver
import com.beeregg2001.komorebi.util.ChapterParser
import com.beeregg2001.komorebi.util.TitleNormalizer
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

data class QuickVideoCandidates(
    val seriesPrograms: List<RecordedProgram> = emptyList(),
    val recentPrograms: List<RecordedProgram> = emptyList(),
    val sourceProgramId: Int = 0,
    val seriesKey: String = "",
    val fetchedAtMillis: Long = 0L,
    val isLoading: Boolean = false
)

@HiltViewModel
class VideoPlayerViewModel @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
    private val recordProvider: RecordProvider,
    private val historyRepository: WatchHistoryRepository,
    private val settingsRepository: SettingsRepository,
    private val konomiRepository: KonomiRepository,
    private val channelLogoCache: ChannelLogoCache,
    private val playbackQualityCatalog: PlaybackQualityCatalog,
    private val playbackSourceResolver: RecordedPlaybackSourceResolver,
    private val nhkExclusionRepository: NHKExclusionRepository,
) : ViewModel() {

    companion object {
        private const val TAG = "VideoPlayerViewModel"
        private const val QUICK_VIDEO_CACHE_TTL_MS = 60_000L
        private const val QUICK_VIDEO_LIMIT = 48
        private const val STREAM_KEEP_ALIVE_INTERVAL_MS = 3_000L
    }

    private val _programDetail = MutableStateFlow<RecordedProgram?>(null)
    val programDetail: StateFlow<RecordedProgram?> = _programDetail.asStateFlow()

    private val _programDetailRequest = MutableStateFlow(ProgramDetailRequest())
    val programDetailRequest = _programDetailRequest.asStateFlow()

    suspend fun recordedChannelLogo(channel: RecordedChannel): String {
        val id = if (settingsRepository.backendType.first() == "MIRAKURUN_ONLY") channel.id
            else channel.displayChannelId.ifBlank { channel.id }
        return channelLogoCache.getChannelLogoUrl(id)
    }

    private val _tiledThumbnailUrl = MutableStateFlow<String?>(null)
    val tiledThumbnailUrl: StateFlow<String?> = _tiledThumbnailUrl.asStateFlow()

    private val _chapters = MutableStateFlow<List<ChapterInfo>>(emptyList())
    val chapters: StateFlow<List<ChapterInfo>> = _chapters.asStateFlow()

    // ★ 追加: 外部ファイルなどから取得したチャプター情報を保持するStateFlow
    private val _externalChapters = MutableStateFlow<List<ChapterInfo>>(emptyList())
    val externalChapters: StateFlow<List<ChapterInfo>> = _externalChapters.asStateFlow()

    private val _isLiveStream = MutableStateFlow(false)
    val isLiveStream: StateFlow<Boolean> = _isLiveStream.asStateFlow()

    private val _availableQualities = MutableStateFlow(emptyList<StreamQuality>())
    val availableQualities: StateFlow<List<StreamQuality>> = _availableQualities.asStateFlow()

    private val _isQualitiesLoaded = MutableStateFlow(false)
    val isQualitiesLoaded: StateFlow<Boolean> = _isQualitiesLoaded.asStateFlow()

    private val _qualitiesProgramId = MutableStateFlow<Int?>(null)
    val qualitiesProgramId: StateFlow<Int?> = _qualitiesProgramId.asStateFlow()

    private val _quickVideoCandidates = MutableStateFlow(QuickVideoCandidates())
    val quickVideoCandidates: StateFlow<QuickVideoCandidates> =
        _quickVideoCandidates.asStateFlow()

    val hdrRenderMode: StateFlow<String> = settingsRepository.hdrRenderMode.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        HdrToneMapping.RENDER_MODE_ORIGINAL
    )
    val isHdrToSdrToneMappingSupported: Boolean
        get() = HdrToneMapping.isSupported

    private var detailFetchJob: Job? = null
    private var qualityFetchJob: Job? = null
    @Volatile
    private var qualityFetchGeneration = 0L
    private var streamMaintenanceJob: Job? = null
    private var quickVideoFetchJob: Job? = null
    private val quickVideoGeneration = AtomicLong(0L)
    private val quickVideoCache = ConcurrentHashMap<String, QuickVideoCandidates>()
    private var quickSeriesIdentity: String? = null
    private var preferredQuickSeriesChannelId: String? = null

    init {
        viewModelScope.launch {
            nhkExclusionRepository.state.collect {
                quickVideoGeneration.incrementAndGet()
                quickVideoFetchJob?.cancel()
                quickVideoCache.clear()
                val current = _quickVideoCandidates.value
                _quickVideoCandidates.value = current.copy(
                    seriesPrograms = current.seriesPrograms.filterNot(nhkExclusionRepository::isExcluded),
                    recentPrograms = current.recentPrograms.filterNot(nhkExclusionRepository::isExcluded),
                    isLoading = false,
                )
                if (nhkExclusionRepository.isExcluded(_programDetail.value ?: return@collect)) {
                    clearProgramDetail()
                }
            }
        }
    }

    fun fetchAvailableQualities(program: RecordedProgram) {
        qualityFetchJob?.cancel()
        val generation = ++qualityFetchGeneration
        _isQualitiesLoaded.value = false
        _qualitiesProgramId.value = null
        _availableQualities.value = emptyList()
        qualityFetchJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val qualities = playbackQualityCatalog.recorded(program)
                if (isActive && qualityFetchGeneration == generation) {
                    _availableQualities.value = qualities
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load stream qualities from cache", e)
                if (qualityFetchGeneration == generation) _availableQualities.value = emptyList()
            } finally {
                if (isActive && qualityFetchGeneration == generation) {
                    _qualitiesProgramId.value = program.id
                    _isQualitiesLoaded.value = true
                }
            }
        }
    }

    fun saveVideoQuality(qualityValue: String) {
        viewModelScope.launch {
            settingsRepository.saveString(SettingsRepository.VIDEO_QUALITY, qualityValue)
        }
    }

    fun setHdrRenderMode(mode: String) {
        val normalizedMode = if (
            mode == HdrToneMapping.RENDER_MODE_SDR && isHdrToSdrToneMappingSupported
        ) {
            HdrToneMapping.RENDER_MODE_SDR
        } else {
            HdrToneMapping.RENDER_MODE_ORIGINAL
        }
        viewModelScope.launch {
            settingsRepository.saveString(SettingsRepository.HDR_RENDER_MODE, normalizedMode)
        }
    }

    suspend fun resolveStreamUrl(
        videoId: Int,
        quality: String,
        sessionId: String,
        offsetSeconds: Double = 0.0,
        isRecording: Boolean = false
    ): String = resolvePlaybackSource(videoId, quality, sessionId, offsetSeconds, isRecording).url

    suspend fun resolvePlaybackSource(
        videoId: Int,
        quality: String,
        sessionId: String,
        offsetSeconds: Double = 0.0,
        isRecording: Boolean = false,
    ): com.beeregg2001.komorebi.ui.player.recorded.RecordedPlaybackSource {
        val source = withContext(Dispatchers.IO) {
            playbackSourceResolver.resolve(videoId, quality, sessionId, offsetSeconds, isRecording)
        }
        if (source.url.isNotBlank()) _isLiveStream.value = source.usesTranscodingLiveWindow
        return source
    }

    fun fetchProgramDetail(videoId: Int) {
        if (!nhkExclusionRepository.state.value.isLoaded) {
            clearProgramDetail()
            return
        }
        detailFetchJob?.cancel()
        _programDetail.value = null
        _tiledThumbnailUrl.value = null
        _chapters.value = emptyList()
        _externalChapters.value = emptyList()
        _isLiveStream.value = false
        _programDetailRequest.value = ProgramDetailRequest(videoId, loading = true)
        detailFetchJob = viewModelScope.launch {
            val result = try {
                withTimeout(15_000) {
                    withContext(Dispatchers.IO) { recordProvider.getRecordedProgram(videoId) }
                }
            } catch (error: TimeoutCancellationException) {
                Result.failure(error)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Result.failure(error)
            }
            if (!isActive) return@launch
            result.onSuccess { program ->
                if (nhkExclusionRepository.isExcluded(program)) {
                    _programDetailRequest.value = ProgramDetailRequest(videoId)
                    _programDetail.value = null
                    return@onSuccess
                }
                if (settingsRepository.backendType.first() == "KONOMITV" &&
                    program.recordedVideo.containerFormat.isBlank()) {
                    _programDetailRequest.value = ProgramDetailRequest(
                        videoId, error = "ファイル形式を確認できませんでした。再試行してください。（CONTAINER_FORMAT）")
                    return@onSuccess
                }
                _programDetailRequest.value = ProgramDetailRequest(videoId)

                _programDetail.value = program

                Log.i(TAG, "[DataCheck] Fetched Program Detail. Title: ${program.title}")
                Log.i(
                    TAG,
                    "[DataCheck] CM Sections from API: ${program.recordedVideo.cmSections?.size ?: 0} sections found."
                )

                val tileUrl = withContext(Dispatchers.IO) { recordProvider.getTiledThumbnailUrl(videoId) }
                if (!isActive || _programDetailRequest.value.programId != videoId) return@launch
                _tiledThumbnailUrl.value = tileUrl

                val durationMs = (program.recordedVideo.duration * 1000).toLong()
                val cmSections = program.recordedVideo.cmSections ?: emptyList()
                val chapterText = program.recordedVideo.chapterText
                val parsedChapters = if (chapterText.isNullOrBlank()) {
                    emptyList()
                } else {
                    ChapterParser.parse(chapterText, program.recordedVideo.duration)
                }
                _chapters.value = when {
                    parsedChapters.isEmpty() -> calculateChapters(durationMs, cmSections)
                    cmSections.isEmpty() -> parsedChapters
                    else -> {
                        // Preserve the existing two-second CM coalescing while retaining named markers.
                        (calculateChapters(durationMs, cmSections) +
                            parsedChapters.filter { it.isMarkerOnly })
                            .sortedBy { it.startTimeMs }
                    }
                }

            }.onFailure {
                if (it is CancellationException && it !is TimeoutCancellationException) throw it
                _programDetailRequest.value = ProgramDetailRequest(
                    videoId, error = com.beeregg2001.komorebi.ui.video.player.programDetailFailureMessage(context, it))
                Log.e(TAG, "Failed to fetch program detail", it)
            }
        }
    }

    fun clearProgramDetail() {
        detailFetchJob?.cancel()
        _programDetailRequest.value = ProgramDetailRequest()
        _programDetail.value = null
        _tiledThumbnailUrl.value = null
        _chapters.value = emptyList()
        _externalChapters.value = emptyList() // ★ 追加: 外部チャプター情報もクリア
        _isLiveStream.value = false
    }

    fun refreshQuickVideoCandidates(
        program: RecordedProgram,
        localRecentPrograms: List<RecordedProgram>,
        force: Boolean = false
    ) {
        if (!nhkExclusionRepository.state.value.isLoaded || nhkExclusionRepository.isExcluded(program)) {
            cancelQuickVideoRefresh()
            _quickVideoCandidates.value = QuickVideoCandidates()
            return
        }
        val seriesTitle = quickSeriesDisplayTitle(program)
        val seriesKey = normalizeQuickSeriesKey(seriesTitle)
        val seriesIdentity = program.seriesId?.let { "series:$it" } ?: seriesKey
        if (quickSeriesIdentity != seriesIdentity) {
            quickSeriesIdentity = seriesIdentity
            preferredQuickSeriesChannelId = program.channel?.id
        }
        val cacheKey = seriesIdentity.ifBlank { "program:${program.id}" }
        val now = System.currentTimeMillis()
        val localCandidates = QuickVideoCandidates(
            seriesPrograms = buildSeriesProgramList(program, localRecentPrograms, seriesKey, seriesTitle),
            recentPrograms = buildRecentProgramList(program, localRecentPrograms),
            sourceProgramId = program.id,
            seriesKey = cacheKey,
            fetchedAtMillis = 0L
        )
        val current = _quickVideoCandidates.value
        if (
            !force &&
            current.isLoading &&
            current.sourceProgramId == program.id &&
            current.seriesKey == cacheKey
        ) {
            return
        }
        val cached = quickVideoCache[cacheKey]

        if (cached != null && now - cached.fetchedAtMillis < QUICK_VIDEO_CACHE_TTL_MS) {
            _quickVideoCandidates.value = cached.copy(
                sourceProgramId = program.id,
                isLoading = false,
                seriesPrograms = buildSeriesProgramList(
                    program,
                    cached.seriesPrograms + localCandidates.seriesPrograms,
                    seriesKey,
                    seriesTitle
                ),
                recentPrograms = buildRecentProgramList(program, cached.recentPrograms + localCandidates.recentPrograms)
            )
            if (!force) return
        } else {
            _quickVideoCandidates.value = localCandidates.copy(isLoading = true)
        }

        quickVideoFetchJob?.cancel()
        val generation = quickVideoGeneration.incrementAndGet()
        quickVideoFetchJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val seriesDeferred = async {
                    runQuickVideoFetch {
                        fetchSeriesProgramsForQuickMenu(program, seriesTitle, seriesKey)
                    }
                }
                val recentDeferred = async {
                    runQuickVideoFetch {
                        recordProvider.getRecordedPrograms(page = 1, order = "desc")
                            .recordedPrograms
                    }
                }

                val seriesResult = seriesDeferred.await()
                val fetchedSeries = seriesResult.getOrElse {
                    Log.w(TAG, "Failed to fetch quick series programs", it)
                    localCandidates.seriesPrograms
                }
                val fetchedRecent = recentDeferred.await().getOrElse {
                    Log.w(TAG, "Failed to fetch latest recorded programs", it)
                    localCandidates.recentPrograms
                }
                val fresh = QuickVideoCandidates(
                    seriesPrograms = buildSeriesProgramList(
                        program,
                        fetchedSeries + localCandidates.seriesPrograms,
                        seriesKey,
                        seriesTitle
                    ),
                    recentPrograms = buildRecentProgramList(
                        program,
                        fetchedRecent + localCandidates.recentPrograms
                    ),
                    sourceProgramId = program.id,
                    seriesKey = cacheKey,
                    fetchedAtMillis = System.currentTimeMillis(),
                    isLoading = false
                )
                if (isActive && quickVideoGeneration.get() == generation) {
                    if (seriesResult.isSuccess) {
                        quickVideoCache[cacheKey] = fresh
                    }
                    _quickVideoCandidates.value = fresh
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to refresh quick video candidates", e)
                if (quickVideoGeneration.get() == generation) {
                    _quickVideoCandidates.value = localCandidates.copy(isLoading = false)
                }
            }
        }
    }

    fun cancelQuickVideoRefresh() {
        quickVideoGeneration.incrementAndGet()
        quickVideoFetchJob?.cancel()
        quickVideoFetchJob = null
        val current = _quickVideoCandidates.value
        if (current.isLoading) {
            _quickVideoCandidates.value = current.copy(isLoading = false)
        }
    }

    private suspend fun <T> runQuickVideoFetch(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }

    private suspend fun fetchSeriesProgramsForQuickMenu(
        program: RecordedProgram,
        seriesTitle: String,
        seriesKey: String
    ): List<RecordedProgram> {
        program.seriesId?.let { seriesId ->
            return fetchAllUniqueRecordedPrograms { page ->
                recordProvider.getRecordedProgramsBySeries(seriesId, page, "asc")
            }
        }

        val keywords = listOf(
            seriesTitle,
            program.seriesName?.trim().orEmpty(),
            TitleNormalizer.extractDisplayTitle(program.title),
            program.title
        )
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()

        val fetched = mutableListOf<RecordedProgram>()
        for (keyword in keywords.take(3)) {
            fetched += fetchAllUniqueRecordedPrograms { page ->
                recordProvider.searchRecordedPrograms(keyword = keyword, page = page, order = "desc")
            }
        }
        return fetched
    }

    private fun buildSeriesProgramList(
        program: RecordedProgram,
        candidates: List<RecordedProgram>,
        seriesKey: String,
        seriesTitle: String
    ): List<RecordedProgram> =
        selectNaturalEpisodePrograms(
            currentProgram = program,
            candidates = (listOf(program) + candidates)
                .distinctBy { it.id }
                .filterNot(nhkExclusionRepository::isExcluded)
                .filter { candidate ->
                    matchesQuickSeriesProgram(
                        currentProgram = program,
                        candidate = candidate,
                        seriesKey = seriesKey,
                        seriesTitle = seriesTitle,
                    )
                },
            preferredChannelId = preferredQuickSeriesChannelId,
        )

    private fun buildRecentProgramList(
        program: RecordedProgram,
        candidates: List<RecordedProgram>
    ): List<RecordedProgram> =
        (listOf(program) + candidates)
            .distinctBy { it.id }
            .filterNot(nhkExclusionRepository::isExcluded)
            .sortedByDescending { it.startTime }
            .take(QUICK_VIDEO_LIMIT)

    private fun quickSeriesDisplayTitle(program: RecordedProgram): String {
        val seriesName = program.seriesName?.trim().orEmpty()
        return seriesName.ifBlank { TitleNormalizer.extractDisplayTitle(program.title) }
    }

    private fun normalizeQuickSeriesKey(value: String): String =
        value
            .trim()
            .replace(Regex("[\\s　]+"), "")
            .lowercase()

    private fun calculateChapters(
        durationMs: Long,
        cmSections: List<CmSection>
    ): List<ChapterInfo> {
        if (cmSections.isEmpty()) return emptyList()

        val sortedMs = cmSections.map {
            CmSection(it.startTime * 1000.0, it.endTime * 1000.0)
        }.sortedBy { it.startTime }

        val mergedCmSections = mutableListOf<CmSection>()
        var currentStart = sortedMs[0].startTime
        var currentEnd = sortedMs[0].endTime

        for (i in 1 until sortedMs.size) {
            val next = sortedMs[i]
            if (next.startTime <= currentEnd + 2000.0) {
                currentEnd = maxOf(currentEnd, next.endTime)
            } else {
                mergedCmSections.add(CmSection(currentStart, currentEnd))
                currentStart = next.startTime
                currentEnd = next.endTime
            }
        }
        mergedCmSections.add(CmSection(currentStart, currentEnd))

        val boundaries = mutableSetOf(0L, durationMs)
        mergedCmSections.forEach {
            boundaries.add(it.startTime.toLong())
            boundaries.add(it.endTime.toLong())
        }
        val sortedBoundaries = boundaries.sorted()

        val list = mutableListOf<ChapterInfo>()
        for (i in 0 until sortedBoundaries.size - 1) {
            val start = sortedBoundaries[i]
            val end = sortedBoundaries[i + 1]

            if (end - start < 1000 && i != sortedBoundaries.size - 2) continue

            val midPoint = (start + end) / 2
            val isCm = mergedCmSections.any { cm ->
                midPoint >= cm.startTime.toLong() && midPoint <= cm.endTime.toLong()
            }
            list.add(ChapterInfo(start, end, isCm))
        }

        Log.i(
            TAG,
            "[DataCheck] Calculated ${list.size} chapters. (CM count: ${list.count { it.isCm }})"
        )
        return list
    }

    /**
     * HonomiTV ローカル拡張: 録画ファイル内の指定時刻直前のキーフレーム位置を解決する。
     * 失敗時は null を返し、呼び出し側は従来のファイルサイズ比例シークにフォールバックする。
     */
    suspend fun resolveSeekPosition(videoId: Int, timeSeconds: Double): SeekPositionResponse? {
        return try {
            withContext(Dispatchers.IO) { konomiRepository.getSeekPosition(videoId, timeSeconds) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Failed to resolve seek position. [video=$videoId, time=$timeSeconds]", e)
            null
        }
    }

    suspend fun fetchRecordedComments(videoId: Int): Result<List<ArchivedComment>> =
        withContext(Dispatchers.IO) { recordProvider.getArchivedJikkyo(videoId) }

    suspend fun getChaseJikkyoWatchSessionUrl(program: RecordedProgram): String? {
        return withContext(Dispatchers.IO) {
            recordProvider.getChaseJikkyoWatchSessionUrl(program)
        }
    }

    fun updateWatchHistory(program: RecordedProgram, positionSeconds: Double, durationSeconds: Double? = null) {
        historyRepository.enqueueWatchHistorySave(program, positionSeconds, durationSeconds)
    }

    fun uploadCapture(
        jpegBytes: ByteArray,
        onResult: (Result<com.beeregg2001.komorebi.data.model.CaptureItem>) -> Unit,
    ) {
        viewModelScope.launch {
            onResult(konomiRepository.uploadCapture(jpegBytes))
        }
    }

    @UnstableApi
    fun startStreamMaintenance(
        program: RecordedProgram,
        quality: String,
        sessionId: String,
        currentStreamUrlProvider: () -> String? = { null }
    ) {
        streamMaintenanceJob?.cancel()
        streamMaintenanceJob = viewModelScope.launch(Dispatchers.IO) {
            while (isActive) {
                try {
                    val streamSession = resolveCurrentStreamSession(
                        currentStreamUrl = currentStreamUrlProvider(),
                        expectedVideoId = program.recordedVideo.id,
                        fallbackQuality = quality,
                        fallbackSessionId = sessionId
                    )
                    if (streamSession == null) {
                        delay(STREAM_KEEP_ALIVE_INTERVAL_MS)
                        continue
                    }

                    recordProvider.keepAlive(
                        videoId = program.recordedVideo.id,
                        sessionId = streamSession.sessionId,
                        quality = streamSession.quality
                    )
                    Log.d(
                        TAG,
                        "Keep-Alive sent. [video=${program.recordedVideo.id}, quality=${streamSession.quality}, session=${streamSession.sessionId}]"
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to send Keep-Alive", e)
                }
                delay(STREAM_KEEP_ALIVE_INTERVAL_MS)
            }
        }
    }

    private data class StreamSession(
        val quality: String,
        val sessionId: String
    )

    private fun resolveCurrentStreamSession(
        currentStreamUrl: String?,
        expectedVideoId: Int,
        fallbackQuality: String,
        fallbackSessionId: String
    ): StreamSession? {
        val fallback = StreamSession(
            quality = fallbackQuality,
            sessionId = fallbackSessionId
        ).takeIf { it.quality.isNotBlank() && it.sessionId.isNotBlank() }

        if (currentStreamUrl.isNullOrBlank()) {
            return fallback
        }

        return runCatching {
            val uri = Uri.parse(currentStreamUrl)
            val segments = uri.pathSegments
            val streamsIndex = segments.indexOf("streams")
            val videoIndex = if (
                streamsIndex >= 0 &&
                segments.getOrNull(streamsIndex + 1) == "video"
            ) {
                streamsIndex + 1
            } else {
                -1
            }
            val qualityFromUrl = if (videoIndex >= 0) {
                segments.getOrNull(videoIndex + 2)
            } else {
                null
            }
            val videoIdFromUrl = if (videoIndex >= 0) {
                segments.getOrNull(videoIndex + 1)?.toIntOrNull()
            } else {
                null
            }
            val sessionIdFromUrl = uri.getQueryParameter("session_id")

            if (
                videoIdFromUrl == expectedVideoId &&
                !qualityFromUrl.isNullOrBlank() &&
                !sessionIdFromUrl.isNullOrBlank()
            ) {
                StreamSession(qualityFromUrl, sessionIdFromUrl)
            } else {
                fallback
            }
        }.getOrElse {
            fallback
        }
    }

    fun stopStreamMaintenance() {
        streamMaintenanceJob?.cancel()
        streamMaintenanceJob = null
    }

    override fun onCleared() {
        super.onCleared()
        stopStreamMaintenance()
        detailFetchJob?.cancel()
        quickVideoFetchJob?.cancel()
    }
}

internal suspend fun fetchAllUniqueRecordedPrograms(
    fetchPage: suspend (page: Int) -> RecordedApiResponse,
): List<RecordedProgram> {
    val programs = mutableListOf<RecordedProgram>()
    var page = 1
    var total = Int.MAX_VALUE
    while (programs.size < total) {
        val response = fetchPage(page)
        total = response.total
        if (response.recordedPrograms.isEmpty()) break
        val knownIds = programs.asSequence().map { it.id }.toHashSet()
        val fresh = response.recordedPrograms.filter { it.id !in knownIds }
        if (fresh.isEmpty()) break
        programs += fresh
        page++
    }
    return programs
}
