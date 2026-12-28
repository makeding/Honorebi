package com.beeregg2001.komorebi.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beeregg2001.komorebi.common.UserFacingFailure
import com.beeregg2001.komorebi.common.userFacingFailure
import com.beeregg2001.komorebi.data.model.EpgProgram
import com.beeregg2001.komorebi.data.model.ReservationCondition
import com.beeregg2001.komorebi.data.model.ReserveItem
import com.beeregg2001.komorebi.data.model.ReserveRecordSettings
import com.beeregg2001.komorebi.data.model.ReserveRequest
import com.beeregg2001.komorebi.data.model.ToruCount
import com.beeregg2001.komorebi.data.repository.KonomiRepository
import com.beeregg2001.komorebi.data.repository.ReserveProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val TAG = "ReserveViewModel"
private const val SINGLE_RESERVATION_TIMEOUT_MS = 15_000L

sealed interface SingleReservationResult {
    data object Success : SingleReservationResult
    data class Failure(val failure: UserFacingFailure) : SingleReservationResult
    data object AlreadySubmitting : SingleReservationResult
}

enum class ToruRankingFilterOption(
    val channelType: String? = null,
    val genre: String? = null,
) {
    ALL,
    GR(channelType = "GR"),
    BS(channelType = "BS"),
    CS(channelType = "CS"),
    ANIME(genre = "アニメ・特撮"),
    VARIETY(genre = "バラエティ"),
    DRAMA(genre = "ドラマ"),
    DOCUMENTARY(genre = "ドキュメンタリー・教養"),
    SPORTS(genre = "スポーツ"),
    MUSIC(genre = "音楽"),
    MOVIE(genre = "映画"),
}

/**
 * 録画予約タブ（Reserve Tab）のUI状態とビジネスロジックを管理するViewModel。
 * 抽象化された ReserveProvider と通信し、単発の録画予約や自動予約条件（キーワード予約など）の
 * 取得・追加・更新・削除を行います。
 */
@HiltViewModel
class ReserveViewModel private constructor(
    private val reserveProvider: ReserveProvider,
    private val nhkExclusionRepository: com.beeregg2001.komorebi.data.repository.NHKExclusionRepository,
    private val konomiRepository: dagger.Lazy<KonomiRepository>?,
) : ViewModel() {

    @Inject
    constructor(
        reserveProvider: ReserveProvider,
        konomiRepository: dagger.Lazy<KonomiRepository>,
        nhkExclusionRepository: com.beeregg2001.komorebi.data.repository.NHKExclusionRepository,
    ) : this(reserveProvider, nhkExclusionRepository, konomiRepository)

    internal constructor(
        reserveProvider: ReserveProvider,
        nhkExclusionRepository: com.beeregg2001.komorebi.data.repository.NHKExclusionRepository,
    ) : this(reserveProvider, nhkExclusionRepository, null)

    // ==========================================
    // UI状態の管理 (State)
    // ==========================================

    // 現在選択されているタブ（0: 単発予約リスト, 1: 自動予約条件リスト）のインデックス
    private val _selectedTabIndex = MutableStateFlow(0)
    val selectedTabIndex: StateFlow<Int> = _selectedTabIndex.asStateFlow()

    private var refreshAllJob: Job? = null
    private var reservesFetchJob: Job? = null
    private var conditionsFetchJob: Job? = null
    private var reservesGeneration = 0L
    private var conditionsGeneration = 0L
    private var activeLoadingCount = 0
    private var activeRefreshingCount = 0

    private fun beginLoading(blockLoading: Boolean, refreshing: Boolean = false) {
        if (blockLoading) {
            activeLoadingCount++
            _isLoading.value = true
        }
        if (refreshing) {
            activeRefreshingCount++
            _isRefreshing.value = true
        }
    }

    private fun endLoading(blockLoading: Boolean, refreshing: Boolean = false) {
        if (blockLoading) {
            activeLoadingCount = (activeLoadingCount - 1).coerceAtLeast(0)
            _isLoading.value = activeLoadingCount > 0
        }
        if (refreshing) {
            activeRefreshingCount = (activeRefreshingCount - 1).coerceAtLeast(0)
            _isRefreshing.value = activeRefreshingCount > 0
        }
    }

    // ReserveViewModel.kt に以下のメソッドを追加
    fun refreshAll(showLoading: Boolean = true) {
        refreshAllJob?.cancel()
        reservesFetchJob?.cancel()
        conditionsFetchJob?.cancel()
        refreshAllJob = viewModelScope.launch {
            val shouldBlock = showLoading && _reserves.value.isEmpty() && _conditions.value.isEmpty()
            val rGen = ++reservesGeneration
            val cGen = ++conditionsGeneration
            beginLoading(blockLoading = shouldBlock, refreshing = true)
            try {
                coroutineScope {
                    launch {
                        _reservesError.value = null
                        reserveProvider.getReserves()
                            .onSuccess { list ->
                                if (rGen == reservesGeneration) {
                                    _reserves.value = list
                                    _reservesError.value = null
                                }
                            }
                            .onFailure { e ->
                                if (e is CancellationException) throw e
                                Log.e(TAG, "Failed to fetch reservations", e)
                                if (rGen == reservesGeneration) {
                                    _reservesError.value = userFacingFailure(e, "RESERVES_LOAD_FAILED")
                                }
                            }
                    }
                    launch {
                        _conditionsError.value = null
                        reserveProvider.getReservationConditions()
                            .onSuccess { list ->
                                if (cGen == conditionsGeneration) {
                                    _conditions.value = list
                                    _conditionsError.value = null
                                }
                            }
                            .onFailure { e ->
                                if (e is CancellationException) throw e
                                Log.e(TAG, "Failed to fetch conditions", e)
                                if (cGen == conditionsGeneration) {
                                    _conditionsError.value = userFacingFailure(e, "CONDITIONS_LOAD_FAILED")
                                }
                            }
                    }
                    launch {
                        val counts = konomiRepository?.get()?.getToruCounts().orEmpty()
                        if (counts.isNotEmpty()) _toruCounts.value = counts
                    }
                }
            } finally {
                endLoading(blockLoading = shouldBlock, refreshing = true)
            }
        }
    }

    fun updateTabIndex(index: Int) {
        _selectedTabIndex.value = index
        if (index == 3 && _toruRankingPrograms.value.isEmpty() && !_isToruRankingLoading.value) {
            refreshToruRanking()
        }
    }

    private var toruRankingJob: Job? = null
    private val _toruCounts = MutableStateFlow<Map<String, ToruCount>>(emptyMap())
    val toruCounts: StateFlow<Map<String, ToruCount>> = _toruCounts.asStateFlow()

    private val _toruRankingFilter = MutableStateFlow(ToruRankingFilterOption.ALL)
    val toruRankingFilter: StateFlow<ToruRankingFilterOption> = _toruRankingFilter.asStateFlow()

    private val _toruRankingPrograms = MutableStateFlow<List<EpgProgram>>(emptyList())
    val toruRankingPrograms: StateFlow<List<EpgProgram>> = _toruRankingPrograms.asStateFlow()

    private val _isToruRankingLoading = MutableStateFlow(false)
    val isToruRankingLoading: StateFlow<Boolean> = _isToruRankingLoading.asStateFlow()

    private val _toruRankingError = MutableStateFlow<String?>(null)
    val toruRankingError: StateFlow<String?> = _toruRankingError.asStateFlow()

    fun selectToruRankingFilter(filter: ToruRankingFilterOption) {
        if (_toruRankingFilter.value == filter && _toruRankingPrograms.value.isNotEmpty()) return
        _toruRankingFilter.value = filter
        refreshToruRanking()
    }

    fun refreshToruRanking() {
        val filter = _toruRankingFilter.value
        toruRankingJob?.cancel()
        toruRankingJob = viewModelScope.launch {
            _isToruRankingLoading.value = true
            _toruRankingError.value = null
            try {
                val repo = konomiRepository?.get() ?: return@launch
                val counts = repo.getToruCounts()
                if (counts.isNotEmpty()) _toruCounts.value = counts
                val response = repo.getToruRanking(
                    channelType = filter.channelType,
                    genre = filter.genre,
                    page = 1,
                )
                _toruRankingPrograms.value = response.programs
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Failed to fetch toru ranking", e)
                _toruRankingError.value = e.message ?: "Failed to load ranking"
            } finally {
                _isToruRankingLoading.value = false
            }
        }
    }

    // サーバーから取得したすべての録画予約リスト
    private val _reserves = MutableStateFlow<List<ReserveItem>>(emptyList())
    val reserves: StateFlow<List<ReserveItem>> = combine(_reserves, nhkExclusionRepository.state) { reservations, exclusion ->
        if (!exclusion.isLoaded) emptyList() else reservations.filterNot(nhkExclusionRepository::isExcluded)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // バックエンド（EDCBなど）の自動予約によって生成された予約（EPG自動予約）を除外し、
    // 手動で登録した「単発予約」のみを抽出したリスト。UIの「単発予約タブ」で表示します。
    val normalReserves: StateFlow<List<ReserveItem>> = _reserves
        .map { list -> list.filter { !it.comment.contains("EPG自動予約") } }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // サーバーから取得した自動予約条件（キーワードやジャンルによる自動録画のルール）のリスト
    private val _conditions = MutableStateFlow<List<ReservationCondition>>(emptyList())
    val conditions: StateFlow<List<ReservationCondition>> = _conditions.asStateFlow()

    private val _reservesError = MutableStateFlow<UserFacingFailure?>(null)
    val reservesError: StateFlow<UserFacingFailure?> = _reservesError.asStateFlow()

    private val _conditionsError = MutableStateFlow<UserFacingFailure?>(null)
    val conditionsError: StateFlow<UserFacingFailure?> = _conditionsError.asStateFlow()

    // API通信中かどうかを示すローディングフラグ（初回空状態のみ）
    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    // バックグラウンド再取得中フラグ（表示中のリストを破棄しない）
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _isSingleReservationSubmitting = MutableStateFlow(false)
    val isSingleReservationSubmitting: StateFlow<Boolean> = _isSingleReservationSubmitting.asStateFlow()

    // 🌟 追加: フォーカス復帰用のID記憶（画面破棄対策）
    var lastClickedReserveId: Int? = null
    var lastClickedConditionId: Int? = null

    fun clearFocusMemory() {
        lastClickedReserveId = null
        lastClickedConditionId = null
    }

    // ==========================================
    // データ取得系メソッド (Fetch)
    // ==========================================

    /**
     * 現在登録されているすべての録画予約（単発・自動生成問わず）を取得します。
     * @param showLoading trueの場合、取得中は画面にローディングインジケーターを表示します。
     */
    fun fetchReserves(showLoading: Boolean = true) {
        reservesFetchJob?.cancel()
        reservesFetchJob = viewModelScope.launch {
            val shouldBlock = showLoading && _reserves.value.isEmpty()
            val gen = ++reservesGeneration
            _reservesError.value = null
            beginLoading(blockLoading = shouldBlock, refreshing = true)
            try {
                // ★ 修正: reserveProvider のメソッドを呼び出す
                reserveProvider.getReserves()
                    .onSuccess { list ->
                        if (gen == reservesGeneration) {
                            _reserves.value = list
                            _reservesError.value = null
                        }
                    }
                    .onFailure { e ->
                        if (e is CancellationException) throw e
                        Log.e(TAG, "Failed to fetch reservations", e)
                        if (gen == reservesGeneration) {
                            _reservesError.value = userFacingFailure(e, "RESERVES_LOAD_FAILED")
                        }
                    }
            } finally {
                endLoading(blockLoading = shouldBlock, refreshing = true)
            }
        }
    }

    /**
     * 現在登録されている自動予約条件（ルール）を取得します。
     */
    fun fetchConditions(showLoading: Boolean = true) {
        conditionsFetchJob?.cancel()
        conditionsFetchJob = viewModelScope.launch {
            val shouldBlock = showLoading && _conditions.value.isEmpty()
            val gen = ++conditionsGeneration
            _conditionsError.value = null
            beginLoading(blockLoading = shouldBlock, refreshing = true)
            try {
                // ★ 修正: reserveProvider のメソッドを呼び出す
                reserveProvider.getReservationConditions()
                    .onSuccess { list ->
                        if (gen == conditionsGeneration) {
                            _conditions.value = list
                            _conditionsError.value = null
                        }
                    }
                    .onFailure { e ->
                        if (e is CancellationException) throw e
                        Log.e(TAG, "Failed to fetch conditions", e)
                        if (gen == conditionsGeneration) {
                            _conditionsError.value = userFacingFailure(e, "CONDITIONS_LOAD_FAILED")
                        }
                    }
            } finally {
                endLoading(blockLoading = shouldBlock, refreshing = true)
            }
        }
    }

    // ==========================================
    // 単発予約の操作メソッド (Single Reservation)
    // ==========================================

    /**
     * デフォルト設定で番組を単発予約します（番組表から「録画する」を押した場合など）。
     */
    fun addReserve(programId: String, onResult: (SingleReservationResult) -> Unit) =
        submitSingleReservation(onResult) {
            reserveProvider.addReserve(
                ReserveRequest(programId = programId, recordSettings = ReserveRecordSettings())
            )
        }

    /**
     * 録画マージンや優先度などの詳細設定を指定して、番組を単発予約します。
     */
    fun addReserveWithSettings(
        programId: String,
        settings: ReserveRecordSettings,
        onResult: (SingleReservationResult) -> Unit
    ) = submitSingleReservation(onResult) {
        reserveProvider.addReserve(ReserveRequest(programId = programId, recordSettings = settings))
    }

    /**
     * 既に登録されている予約の設定（優先度や録画モードなど）を更新します。
     */
    fun updateReservation(
        reserve: ReserveItem,
        newSettings: ReserveRecordSettings,
        onResult: (SingleReservationResult) -> Unit
    ) = submitSingleReservation(onResult) {
        reserveProvider.updateReserve(
            reserve.id,
            ReserveRequest(programId = reserve.program.id, recordSettings = newSettings)
        )
    }

    /**
     * 予約を削除（キャンセル）します。
     */
    fun deleteReservation(reservationId: Int, onResult: (SingleReservationResult) -> Unit) =
        submitSingleReservation(onResult) {
            reserveProvider.deleteReservation(reservationId)
        }

    private fun submitSingleReservation(
        onResult: (SingleReservationResult) -> Unit,
        request: suspend () -> Result<Unit>,
    ) {
        if (_isSingleReservationSubmitting.value) {
            onResult(SingleReservationResult.AlreadySubmitting)
            return
        }
        _isSingleReservationSubmitting.value = true
        viewModelScope.launch {
            try {
                val result = withTimeout(SINGLE_RESERVATION_TIMEOUT_MS) { request() }
                result.fold(
                    onSuccess = {
                        reserveProvider.getReserves()
                            .onSuccess { list -> _reserves.value = list }
                            .onFailure { e -> Log.e(TAG, "Failed to refresh reservations after mutation", e) }
                        onResult(SingleReservationResult.Success)
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        Log.e(TAG, "Single reservation operation failed", error)
                        onResult(SingleReservationResult.Failure(userFacingFailure(error, "RESERVATION_FAILED")))
                    },
                )
            } catch (error: TimeoutCancellationException) {
                onResult(SingleReservationResult.Failure(userFacingFailure(error, "RESERVATION_FAILED")))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Log.e(TAG, "Single reservation operation failed", error)
                onResult(SingleReservationResult.Failure(userFacingFailure(error, "RESERVATION_FAILED")))
            } finally {
                _isSingleReservationSubmitting.value = false
            }
        }
    }

    /**
     * 特定の予約項目の最新状態だけをサーバーから再取得してコールバックに返します。
     * （予約詳細画面を開く直前に最新ステータスを確認するためなどに使用）
     */
    fun refreshReserveItem(reservationId: Int, onResult: (ReserveItem?) -> Unit) {
        viewModelScope.launch {
            reserveProvider.getReserves()
                .onSuccess { list ->
                    _reserves.value = list
                    val item = list.find { it.id == reservationId }
                    onResult(item)
                }
                .onFailure {
                    Log.e(TAG, "Failed to refresh item", it)
                    onResult(null)
                }
        }
    }

    // ==========================================
    // EPG自動予約（条件予約）の操作メソッド (Auto Reservation)
    // ==========================================

    /**
     * 番組表データに基づくキーワード検索条件（EPG自動予約）を新規作成します。
     * UIで入力された多数のパラメータを、バックエンドが解釈できるデータモデルに変換して送信します。
     */
    fun addEpgReserve(
        keyword: String,
        networkId: Int,
        transportStreamId: Int,
        serviceId: Int,
        daysOfWeek: Set<Int>,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        excludeKeyword: String,
        isTitleOnly: Boolean,
        broadcastType: String,
        isFuzzySearch: Boolean,
        duplicateScope: String,
        priority: Int,
        isEventRelay: Boolean,
        isExactRecord: Boolean,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            beginLoading(blockLoading = true)
            try {
                // 開始時刻より終了時刻の方が小さい場合は「日またぎ（翌日終了）」と判定して曜日を調整
                val isNextDay = endHour < startHour || (endHour == startHour && endMinute < startMinute)
                val dateRanges = daysOfWeek.map { dayOfWeek ->
                    com.beeregg2001.komorebi.data.model.ProgramSearchConditionDate(
                        startDayOfWeek = dayOfWeek,
                        startHour = startHour,
                        startMinute = startMinute,
                        endDayOfWeek = if (isNextDay) (dayOfWeek + 1) % 7 else dayOfWeek,
                        endHour = endHour,
                        endMinute = endMinute
                    )
                }

                // 検索対象のサービス（チャンネル）を特定するID群
                val serviceRange = com.beeregg2001.komorebi.data.model.ProgramSearchConditionService(
                    networkId = networkId,
                    transportStreamId = transportStreamId,
                    serviceId = serviceId
                )

                // 検索条件の組み立て（キーワード、除外ワード、あいまい検索など）
                val searchCondition = com.beeregg2001.komorebi.data.model.ProgramSearchCondition(
                    isEnabled = true,
                    keyword = keyword,
                    excludeKeyword = excludeKeyword,
                    isTitleOnly = isTitleOnly,
                    broadcastType = broadcastType,
                    isFuzzySearchEnabled = isFuzzySearch,
                    serviceRanges = listOf(serviceRange),
                    dateRanges = dateRanges,
                    duplicateTitleCheckScope = duplicateScope,
                    duplicateTitleCheckPeriodDays = 6
                )

                // 録画実行時の振る舞い設定（優先度、イベントリレー追従など）
                val recordSettings = com.beeregg2001.komorebi.data.model.RecordSettings(
                    isEnabled = true,
                    priority = priority,
                    recordingMode = "SpecifiedService",
                    isEventRelayFollowEnabled = isEventRelay,
                    isExactRecordingEnabled = isExactRecord
                )

                val request = com.beeregg2001.komorebi.data.model.ReservationConditionAddRequest(
                    programSearchCondition = searchCondition,
                    recordSettings = recordSettings
                )

                reserveProvider.addReservationCondition(request)
                    .onSuccess {
                        // 追加に成功したらリストを更新
                        fetchConditions(showLoading = false)
                        fetchReserves(showLoading = false)
                        onSuccess()

                        // 新しい条件が登録された後、バックエンドが実際に番組表を検索して
                        // 予約リスト（ReserveItem）を生成するまでにはタイムラグがあります。
                        // そのため、3秒後に裏でこっそり予約リストを再取得し、UIに反映させます。
                        viewModelScope.launch {
                            delay(3000)
                            fetchConditions(showLoading = false)
                            fetchReserves(showLoading = false)
                        }
                    }
                    .onFailure { e ->
                        Log.e(TAG, "Failed to add EPG reservation", e)
                        onSuccess()
                    }
            } finally {
                endLoading(blockLoading = true)
            }
        }
    }

    /**
     * 既存のEPG自動予約条件（キーワードや時間帯など）を更新します。
     */
    fun updateEpgReserve(
        originalCondition: ReservationCondition,
        isEnabled: Boolean,
        keyword: String,
        daysOfWeek: Set<Int>,
        startHour: Int,
        startMinute: Int,
        endHour: Int,
        endMinute: Int,
        excludeKeyword: String,
        isTitleOnly: Boolean,
        broadcastType: String,
        isFuzzySearch: Boolean,
        duplicateScope: String,
        priority: Int,
        isEventRelay: Boolean,
        isExactRecord: Boolean,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            beginLoading(blockLoading = true)
            try {
                // 条件を更新する前に、古い条件によって既に生成されていた予約をいったん削除します。
                // サーバー側で条件が更新されると新しい予約を作り直しますが、古い予約が残ってしまうことがあるためのフェイルセーフです。
                val exactComment = "EPG自動予約(${originalCondition.programSearchCondition.keyword})"
                val relatedReserves = _reserves.value.filter { it.comment == exactComment }
                relatedReserves.forEach { reserve ->
                    reserveProvider.deleteReservation(reserve.id)
                }

                // 新しい時間帯・曜日の計算
                val isNextDay = endHour < startHour || (endHour == startHour && endMinute < startMinute)
                val dateRanges = daysOfWeek.map { dayOfWeek ->
                    com.beeregg2001.komorebi.data.model.ProgramSearchConditionDate(
                        startDayOfWeek = dayOfWeek,
                        startHour = startHour,
                        startMinute = startMinute,
                        endDayOfWeek = if (isNextDay) (dayOfWeek + 1) % 7 else dayOfWeek,
                        endHour = endHour,
                        endMinute = endMinute
                    )
                }

                // 古い条件オブジェクトをコピーし、変更されたパラメータだけを上書き
                val searchCondition = originalCondition.programSearchCondition.copy(
                    isEnabled = isEnabled,
                    keyword = keyword,
                    excludeKeyword = excludeKeyword,
                    isTitleOnly = isTitleOnly,
                    broadcastType = broadcastType,
                    isFuzzySearchEnabled = isFuzzySearch,
                    duplicateTitleCheckScope = duplicateScope,
                    dateRanges = dateRanges
                )

                val recordSettings = originalCondition.recordSettings.copy(
                    priority = priority,
                    isEventRelayFollowEnabled = isEventRelay,
                    isExactRecordingEnabled = isExactRecord
                )

                val request = com.beeregg2001.komorebi.data.model.ReservationConditionUpdateRequest(
                    programSearchCondition = searchCondition,
                    recordSettings = recordSettings
                )

                reserveProvider.updateReservationCondition(originalCondition.id, request)
                    .onSuccess {
                        fetchConditions(showLoading = false)
                        fetchReserves(showLoading = false)
                        onSuccess()

                        // 追加時と同様、バックエンドが新しい条件で予約を再構築するのを待ってから裏でリストを更新
                        viewModelScope.launch {
                            delay(3000)
                            fetchConditions(showLoading = false)
                            fetchReserves(showLoading = false)
                        }
                    }
                    .onFailure { e ->
                        Log.e(TAG, "Failed to update EPG reservation", e)
                        onSuccess()
                    }
            } finally {
                endLoading(blockLoading = true)
            }
        }
    }

    /**
     * 自動予約条件を削除します。
     * @param deleteRelatedReserves trueの場合、この条件によって生成されていた実際の予約項目も道連れにして一括削除します。
     */
    fun deleteConditionWithCleanup(
        condition: ReservationCondition,
        deleteRelatedReserves: Boolean,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            beginLoading(blockLoading = true)
            try {
                // 1. まず条件（ルール）自体を削除
                reserveProvider.deleteReservationCondition(condition.id)

                // 2. ユーザーが希望した場合は、このルールによって生成された予約も削除
                if (deleteRelatedReserves) {
                    val keyword = condition.programSearchCondition.keyword
                    val exactComment = "EPG自動予約($keyword)"
                    val relatedReserves = _reserves.value.filter { it.comment == exactComment }
                    relatedReserves.forEach { reserve ->
                        reserveProvider.deleteReservation(reserve.id)
                    }
                }

                fetchConditions()
                fetchReserves()
                onSuccess()
            } finally {
                endLoading(blockLoading = true)
            }
        }
    }
}
