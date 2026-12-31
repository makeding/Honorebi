package com.beeregg2001.komorebi.data.remote

import com.beeregg2001.komorebi.data.model.ChapterInfo
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import com.beeregg2001.komorebi.data.repository.NHKExclusionRepository
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.os.Build
import com.beeregg2001.komorebi.data.auth.honomiDeviceName
import moe.huggy.honorebi.data.honolink.HonoLinkRoute
import android.util.Base64
import androidx.media3.common.util.Log
import com.beeregg2001.komorebi.data.auth.HonomiAuthRepository
import com.beeregg2001.komorebi.data.auth.HonomiSessionStore
import com.beeregg2001.komorebi.data.model.CmSkipMode
import com.beeregg2001.komorebi.data.profile.ProfileRepository
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import com.beeregg2001.komorebi.data.SettingsRepository
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** チャプター送り・戻しの方向。HonomiTV 側の direction フィールドと 1 対 1 で対応する。 */
enum class HonomiRemoteSkipDirection { NEXT, PREVIOUS }

/**
 * CM 判定から導かれたチャプター区間を HonomiTV の進捗バーへ通知するための最小表現。
 *
 * UI レイヤーの ChapterInfo をそのまま送らないのは、data レイヤーが ui レイヤーへ依存しないようにするため。
 */
data class HonomiRemoteChapter(
    val startSeconds: Double,
    val endSeconds: Double,
    val isCm: Boolean,
    val label: String,
)

data class HonomiRemoteSubtitleLanguage(
    val id: Int,
    val displayName: String,
)

sealed interface HonomiRemoteCommand {
    data class SelectSource(val sourceId: String, val commandId: String) : HonomiRemoteCommand
    data class OpenLive(val displayChannelId: String) : HonomiRemoteCommand
    data class OpenRecording(val recordedProgramId: Int, val positionSeconds: Double) : HonomiRemoteCommand
    data object Play : HonomiRemoteCommand
    data object Pause : HonomiRemoteCommand
    data object Stop : HonomiRemoteCommand
    data object NextTrack : HonomiRemoteCommand
    data object PreviousTrack : HonomiRemoteCommand
    data class SeekRelative(val deltaSeconds: Double) : HonomiRemoteCommand
    data class SeekTo(val positionSeconds: Double) : HonomiRemoteCommand
    data class SkipChapter(val direction: HonomiRemoteSkipDirection) : HonomiRemoteCommand
    data object SkipCM : HonomiRemoteCommand
    data class SetCMSkipMode(val mode: CmSkipMode) : HonomiRemoteCommand
    data class EnableTemporaryNHKHide(val commandId: String) : HonomiRemoteCommand
    data object VolumeUp : HonomiRemoteCommand
    data object VolumeDown : HonomiRemoteCommand
    data object VolumeMute : HonomiRemoteCommand
    data class SetVolume(val volume: Int) : HonomiRemoteCommand
    data object CycleAudioTrack : HonomiRemoteCommand
    data object ToggleSubtitle : HonomiRemoteCommand
    data object CycleSubtitleLanguage : HonomiRemoteCommand
    data class SetPlaybackSpeed(val speed: Float) : HonomiRemoteCommand
    data object CyclePlaybackSpeed : HonomiRemoteCommand
    data object ToggleKaraoke : HonomiRemoteCommand
    data object ToggleLCrop : HonomiRemoteCommand
    data object TakeCapture : HonomiRemoteCommand
    data object ToggleComment : HonomiRemoteCommand
    data object ToggleScreenOff : HonomiRemoteCommand
    data class SetSleepTimer(val mode: String, val minutes: Int? = null) : HonomiRemoteCommand
    data class DataBroadcastKey(val key: String) : HonomiRemoteCommand
}

private val VALID_DATA_BROADCAST_KEYS = setOf(
    "data", "red", "green", "yellow", "blue", "up", "down", "left", "right", "enter", "back"
)

internal sealed interface HonomiRemoteServerEvent {
    data object RequestState : HonomiRemoteServerEvent
    data class RequestArtwork(val artworkHash: String) : HonomiRemoteServerEvent
    data class Command(val command: HonomiRemoteCommand) : HonomiRemoteServerEvent
}

/** CmSkipMode を HonomiTV の mode フィールド表記 (UpperCamelCase) へ変換する。 */
internal fun CmSkipMode.toRemoteValue(): String = when (this) {
    CmSkipMode.OFF -> "Off"
    CmSkipMode.MANUAL -> "Manual"
    CmSkipMode.AUTO -> "Auto"
}

internal fun parseHonomiRemoteCommand(gson: Gson, text: String): HonomiRemoteCommand? = runCatching {
    val envelope = gson.fromJson(text, JsonObject::class.java)
    if (envelope.get("type")?.asString != "Command") return@runCatching null
    val command = envelope.getAsJsonObject("command") ?: return@runCatching null
    when (command.get("type")?.asString) {
        "SelectSource" -> HonomiRemoteCommand.SelectSource(command.get("source_id").asString, envelope.get("command_id").asString)
        "OpenLive" -> HonomiRemoteCommand.OpenLive(command.get("display_channel_id").asString)
        "OpenRecording" -> HonomiRemoteCommand.OpenRecording(
            recordedProgramId = command.get("recorded_program_id").asInt,
            positionSeconds = command.get("position_seconds")?.asDouble ?: 0.0,
        )
        "Play" -> HonomiRemoteCommand.Play
        "Pause" -> HonomiRemoteCommand.Pause
        "Stop" -> HonomiRemoteCommand.Stop
        "NextTrack" -> HonomiRemoteCommand.NextTrack
        "PreviousTrack" -> HonomiRemoteCommand.PreviousTrack
        "SeekRelative" -> HonomiRemoteCommand.SeekRelative(command.get("delta_seconds").asDouble)
        "SeekTo" -> HonomiRemoteCommand.SeekTo(command.get("position_seconds").asDouble.coerceAtLeast(0.0))
        // 未知の direction / mode は黙って落とす。壊れた値で意図しないシークを起こすより無視する方が安全。
        "SkipChapter" -> when (command.get("direction")?.asString) {
            "Next" -> HonomiRemoteCommand.SkipChapter(HonomiRemoteSkipDirection.NEXT)
            "Previous" -> HonomiRemoteCommand.SkipChapter(HonomiRemoteSkipDirection.PREVIOUS)
            else -> null
        }
        "SkipCM" -> HonomiRemoteCommand.SkipCM
        "EnableTemporaryNHKHide" -> {
            val commandId = envelope.get("command_id")?.asString?.takeIf { it.isNotBlank() }
            if (command.get("duration_seconds")?.asInt == 1800 && commandId != null) {
                HonomiRemoteCommand.EnableTemporaryNHKHide(commandId)
            } else null
        }
        "SetCMSkipMode" -> when (command.get("mode")?.asString) {
            "Off" -> HonomiRemoteCommand.SetCMSkipMode(CmSkipMode.OFF)
            "Manual" -> HonomiRemoteCommand.SetCMSkipMode(CmSkipMode.MANUAL)
            "Auto" -> HonomiRemoteCommand.SetCMSkipMode(CmSkipMode.AUTO)
            else -> null
        }
        "VolumeUp" -> HonomiRemoteCommand.VolumeUp
        "VolumeDown" -> HonomiRemoteCommand.VolumeDown
        "VolumeMute" -> HonomiRemoteCommand.VolumeMute
        "SetVolume" -> {
            val volume = command.get("volume")?.takeUnless { it.isJsonNull }?.asInt
            if (volume != null) HonomiRemoteCommand.SetVolume(volume.coerceIn(0, 100)) else null
        }
        "CycleAudioTrack" -> HonomiRemoteCommand.CycleAudioTrack
        "ToggleSubtitle" -> HonomiRemoteCommand.ToggleSubtitle
        "CycleSubtitleLanguage" -> HonomiRemoteCommand.CycleSubtitleLanguage
        "SetPlaybackSpeed" -> {
            val speed = command.get("speed")?.asFloat
            if (speed != null && speed.isFinite() && speed > 0f && speed <= 4.0f) {
                HonomiRemoteCommand.SetPlaybackSpeed(speed)
            } else null
        }
        "CyclePlaybackSpeed" -> HonomiRemoteCommand.CyclePlaybackSpeed
        "ToggleKaraoke" -> HonomiRemoteCommand.ToggleKaraoke
        "ToggleLCrop" -> HonomiRemoteCommand.ToggleLCrop
        "TakeCapture" -> HonomiRemoteCommand.TakeCapture
        "ToggleComment" -> HonomiRemoteCommand.ToggleComment
        "ToggleScreenOff" -> HonomiRemoteCommand.ToggleScreenOff
        "SetSleepTimer" -> {
            val mode = command.get("mode")?.asString
            val minutes = command.get("minutes")?.takeUnless { it.isJsonNull }?.asInt
            if (mode == "Off" || mode == "EndOfProgram") {
                HonomiRemoteCommand.SetSleepTimer(mode, null)
            } else if (mode == "Minutes" && minutes != null && minutes in 1..360) {
                HonomiRemoteCommand.SetSleepTimer(mode, minutes)
            } else {
                null
            }
        }
        "DataBroadcastKey" -> {
            val key = command.get("key")?.asString
            if (key != null && key in VALID_DATA_BROADCAST_KEYS) {
                HonomiRemoteCommand.DataBroadcastKey(key)
            } else null
        }
        else -> null
    }
}.getOrNull()

internal fun parseHonomiRemoteServerEvent(gson: Gson, text: String): HonomiRemoteServerEvent? = runCatching {
    val envelope = gson.fromJson(text, JsonObject::class.java)
    when (envelope.get("type")?.asString) {
        "RequestState" -> HonomiRemoteServerEvent.RequestState
        "RequestArtwork" -> envelope.get("artwork_hash")?.asString
            ?.takeIf { it.isNotBlank() }
            ?.let(HonomiRemoteServerEvent::RequestArtwork)
        "Command" -> parseHonomiRemoteCommand(gson, text)?.let(HonomiRemoteServerEvent::Command)
        else -> null
    }
}.getOrNull()

/** HonomiTV Server と接続し、選択されたこのテレビ宛ての操作だけを配信する。 */
@Singleton
class HonomiRemoteControlClient @Inject constructor(
    @ApplicationContext private val context: Context,
    okHttpClient: OkHttpClient,
    private val gson: Gson,
    private val sessionStore: HonomiSessionStore,
    private val nhkExclusionRepository: NHKExclusionRepository,
    private val settingsRepository: SettingsRepository,
    private val honomiAuthRepository: HonomiAuthRepository,
    private val profileRepository: ProfileRepository,
    private val honoLink: dagger.Lazy<moe.huggy.honorebi.data.honolink.HonoLinkClient>,
) {
    private val webSocketClient = okHttpClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()
    private val _commands = MutableSharedFlow<HonomiRemoteCommand>(extraBufferCapacity = 16)
    val commands: SharedFlow<HonomiRemoteCommand> = _commands.asSharedFlow()
    private var connectionJob: Job? = null
    private val stateLock = Any()
    private var activeWebSocket: WebSocket? = null
    private var latestStateJson: String? = null
    private var lastRawArtworkData: ByteArray? = null
    private var cachedArtworkHash: String? = null
    private var cachedArtworkDataUrl: String? = null
    private var inputSources: JsonArray? = null
    private var accessMode = CastAccessMode.ACCOUNT
    private var volumeControlMode = RemoteVolumeControlMode.DIRECT
    private var sourceCommandResult: JsonObject? = null

    fun reportInputSignal(sourceId: String, status: String, reason: String? = null) {
        synchronized(stateLock) {
            val state = latestStateJson?.let { gson.fromJson(it, JsonObject::class.java) } ?: return
            state.add("input_signal", JsonObject().apply {
                addProperty("source_id", sourceId)
                addProperty("status", status)
                reason?.let { addProperty("reason", it) }
            })
            state.addProperty("state_sequence", ++stateSequence)
            val json = gson.toJson(state)
            latestStateJson = json
            activeWebSocket?.send(json)
        }
    }

    fun reportSourceResult(commandId: String, applied: Boolean, errorCode: String? = null) {
        synchronized(stateLock) {
            val state = latestStateJson?.let { gson.fromJson(it, JsonObject::class.java) } ?: return
            sourceCommandResult = JsonObject().apply {
                addProperty("command_id", commandId)
                addProperty("status", if (applied) "Applied" else "Failed")
                errorCode?.let { addProperty("error_code", it) }
            }
            state.add("source_command_result", sourceCommandResult)
            state.addProperty("state_sequence", ++stateSequence)
            val json = gson.toJson(state)
            latestStateJson = json
            activeWebSocket?.send(json)
        }
    }

    fun updateInputSources(sources: JsonArray) {
        synchronized(stateLock) {
            inputSources = sources
            val state = latestStateJson?.let { gson.fromJson(it, JsonObject::class.java) } ?: return
            state.add("input_sources", sources)
            state.addProperty("state_sequence", ++stateSequence)
            val json = gson.toJson(state)
            latestStateJson = json
            activeWebSocket?.send(json)
        }
    }
    private var nhkCommandResult: JsonObject? = null
    private val appliedNHKCommands = linkedSetOf<String>()

    fun wasNHKCommandApplied(commandId: String): Boolean = synchronized(stateLock) {
        commandId in appliedNHKCommands
    }

    fun reportNHKExclusionResult(commandId: String, applied: Boolean) {
        synchronized(stateLock) {
            if (applied) {
                appliedNHKCommands.add(commandId)
                if (appliedNHKCommands.size > 64) appliedNHKCommands.remove(appliedNHKCommands.first())
            }
            nhkCommandResult = JsonObject().apply {
                addProperty("command_id", commandId)
                addProperty("status", if (applied) "Applied" else "Failed")
                if (!applied) addProperty("error_code", "NHK_EXCLUSION_SAVE_FAILED")
            }
            refreshNHKExclusionState()
        }
    }

    fun updateVolumeState(volumeLevel: Int, isMuted: Boolean) {
        synchronized(stateLock) {
            val current = latestStateJson?.let { gson.fromJson(it, JsonObject::class.java) } ?: return
            val audioManager = context.getSystemService(AudioManager::class.java)
            current.addProperty("can_adjust_volume", !audioManager.isVolumeFixed)
            current.addProperty("volume_control_mode", volumeControlMode.toRemoteValue())
            current.addProperty("volume_level", volumeLevel.coerceIn(0, 100))
            current.addProperty("is_muted", isMuted)
            current.addProperty("state_sequence", ++stateSequence)
            val json = gson.toJson(current)
            latestStateJson = json
            activeWebSocket?.send(json)
        }
    }

    fun refreshNHKExclusionState() {
        synchronized(stateLock) {
            val current = latestStateJson?.let { gson.fromJson(it, JsonObject::class.java) } ?: JsonObject().apply {
                addProperty("type", "State")
                add("capabilities", JsonObject().apply {
                    add("commands", JsonArray().apply { add("SelectSource") })
                })
                inputSources?.let { add("input_sources", it) }
                addProperty("content_type", "Idle")
            }
            addNHKExclusionState(current)
            current.addProperty("access_mode", accessMode.name)
            current.addProperty("volume_control_mode", volumeControlMode.toRemoteValue())
            current.addProperty("state_sequence", ++stateSequence)
            val json = gson.toJson(current)
            latestStateJson = json
            activeWebSocket?.send(json)
        }
    }

    private fun addNHKExclusionState(target: JsonObject) {
        val exclusion = nhkExclusionRepository.state.value
        target.addProperty("supports_nhk_exclusion", exclusion.isLoaded)
        target.addProperty("nhk_exclusion_mode", exclusion.mode.name)
        target.addProperty("nhk_exclusion_expires_at", exclusion.expiresAtMillis)
        target.add("nhk_exclusion_command_result", nhkCommandResult)
    }
    // stateLock 下で連番をインクリメントし、再接続時の再送と競合しないようにする。
    private var stateSequence: Long = 0L

    private fun updateArtworkCache(artworkData: ByteArray?): String? {
        if (artworkData == null || artworkData.isEmpty()) {
            lastRawArtworkData = null
            cachedArtworkHash = null
            cachedArtworkDataUrl = null
            return null
        }
        val previous = lastRawArtworkData
        if (previous != null && (previous === artworkData || previous.contentEquals(artworkData))) {
            return cachedArtworkHash
        }
        val dataUrl = encodeArtworkThumbnailDataUrl(artworkData)
        if (dataUrl == null) {
            lastRawArtworkData = artworkData
            cachedArtworkHash = null
            cachedArtworkDataUrl = null
            return null
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(dataUrl.toByteArray(Charsets.UTF_8))
        val hash = digest.take(8).joinToString("") { "%02x".format(it) }
        lastRawArtworkData = artworkData
        cachedArtworkHash = hash
        cachedArtworkDataUrl = dataUrl
        return hash
    }

    private fun encodeArtworkThumbnailDataUrl(rawBytes: ByteArray): String? = runCatching {
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return@runCatching null
        val maxDimension = MAX_ARTWORK_DIMENSION_PX
        val scale = minOf(1f, maxDimension.toFloat() / maxOf(decoded.width, decoded.height).toFloat())
        val targetWidth = (decoded.width * scale).toInt().coerceAtLeast(1)
        val targetHeight = (decoded.height * scale).toInt().coerceAtLeast(1)
        val bitmap = if (scale < 1f) {
            Bitmap.createScaledBitmap(decoded, targetWidth, targetHeight, true)
        } else {
            decoded
        }
        try {
            val out = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, ARTWORK_JPEG_QUALITY, out)) return@runCatching null
            val jpegBytes = out.toByteArray()
            if (jpegBytes.size > MAX_ARTWORK_JPEG_BYTES) return@runCatching null
            "data:image/jpeg;base64," + Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        } finally {
            if (bitmap !== decoded) bitmap.recycle()
            decoded.recycle()
        }
    }.getOrNull()

    /** 現在の再生状態を HonomiTV の接続先選択・操作メニューへ通知する。 */
    fun sendState(
        contentType: String,
        displayChannelId: String? = null,
        recordedProgramId: Int? = null,
        title: String? = null,
        subtitle: String? = null,
        artworkUrl: String? = null,
        artworkData: ByteArray? = null,
        isPlaying: Boolean = false,
        isBuffering: Boolean = false,
        positionSeconds: Double? = null,
        durationSeconds: Double? = null,
        canSeek: Boolean = false,
        playbackRate: Double? = null,
        isChasePlayback: Boolean = false,
        chapters: List<HonomiRemoteChapter> = emptyList(),
        cmSkipMode: CmSkipMode? = null,
        seriesId: Int? = null,
        audioMode: String? = null,
        isSubtitleEnabled: Boolean? = null,
        subtitleLanguageId: Int? = null,
        subtitleLanguages: List<HonomiRemoteSubtitleLanguage> = emptyList(),
        canChangeSpeed: Boolean = false,
        isDataBroadcastingAvailable: Boolean = false,
        isDataBroadcastingActive: Boolean = false,
        isKaraokeEnabled: Boolean = false,
        isLCropEnabled: Boolean = false,
        isCommentEnabled: Boolean? = null,
        isScreenOff: Boolean = false,
        sleepTimerMode: String = "Off",
        sleepTimerRemainingSeconds: Int? = null,
        hasPrevious: Boolean = false,
        hasNext: Boolean = false,
        volumeLevel: Int? = null,
        isMuted: Boolean? = null,
    ) {
        synchronized(stateLock) {
            val audioManager = context.getSystemService(AudioManager::class.java)
            val resolvedVolumeLevel = volumeLevel?.coerceIn(0, 100) ?: run {
                val min = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    audioManager.getStreamMinVolume(AudioManager.STREAM_MUSIC)
                } else {
                    0
                }
                val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                com.beeregg2001.komorebi.media.RemoteVolumeController.indexToPercent(current, min, max)
            }
            val resolvedIsMuted = isMuted ?: audioManager.isStreamMute(AudioManager.STREAM_MUSIC)
            val state = JsonObject().apply {
                addProperty("type", "State")
                addProperty("access_mode", accessMode.name)
                add("capabilities", JsonObject().apply {
                    addProperty("protocol_version", 1)
                    add("commands", JsonArray().apply {
                        listOf(
                            "OpenLive", "OpenRecording", "Play", "Pause", "Stop",
                            "NextTrack", "PreviousTrack",
                            "SeekRelative", "SeekTo", "SkipChapter", "SkipCM", "SetCMSkipMode",
                            "EnableTemporaryNHKHide", "VolumeUp", "VolumeDown", "VolumeMute", "SetVolume",
                            "SelectSource", "CycleAudioTrack", "ToggleSubtitle",
                            "CycleSubtitleLanguage", "SetPlaybackSpeed", "CyclePlaybackSpeed",
                            "ToggleKaraoke", "ToggleLCrop", "TakeCapture", "ToggleComment",
                            "ToggleScreenOff", "SetSleepTimer", "DataBroadcastKey",
                        ).forEach { add(it) }
                    })
                })
                inputSources?.let { add("input_sources", it) }
                addNHKExclusionState(this)
                add("source_command_result", sourceCommandResult)
                addProperty("content_type", contentType)
                if (contentType == "Live") displayChannelId?.let { addProperty("display_channel_id", it) }
                if (contentType == "Recorded") recordedProgramId?.let { addProperty("recorded_program_id", it) }
                title?.let { addProperty("title", it) }
                subtitle?.let { addProperty("subtitle", it) }
                artworkUrl?.let { addProperty("artwork_url", it) }
                updateArtworkCache(artworkData)?.let { addProperty("artwork_hash", it) }
                addProperty("is_playing", isPlaying)
                addProperty("is_buffering", isBuffering)
                addProperty("can_seek", canSeek)
                addProperty("can_adjust_volume", !audioManager.isVolumeFixed)
                addProperty("volume_control_mode", volumeControlMode.toRemoteValue())
                addProperty("volume_level", resolvedVolumeLevel)
                addProperty("is_muted", resolvedIsMuted)
                positionSeconds?.let { addProperty("position_seconds", it) }
                durationSeconds?.let { addProperty("duration_seconds", it) }
                playbackRate?.let { addProperty("playback_rate", it) }
                addProperty("is_chase_playback", isChasePlayback)
                cmSkipMode?.let { addProperty("cm_skip_mode", it.toRemoteValue()) }
                seriesId?.let { addProperty("series_id", it) }
                audioMode?.let { addProperty("audio_mode", it) }
                isSubtitleEnabled?.let { addProperty("is_subtitle_enabled", it) }
                subtitleLanguageId?.let { addProperty("subtitle_language_id", it) }
                if (subtitleLanguages.isNotEmpty()) {
                    add("subtitle_languages", JsonArray().apply {
                        subtitleLanguages.forEach { lang ->
                            add(JsonObject().apply {
                                addProperty("id", lang.id)
                                addProperty("display_name", lang.displayName)
                            })
                        }
                    })
                }
                addProperty("can_change_speed", canChangeSpeed)
                addProperty("is_data_broadcasting_available", isDataBroadcastingAvailable)
                addProperty("is_data_broadcasting_active", isDataBroadcastingActive)
                addProperty("is_karaoke_enabled", isKaraokeEnabled)
                addProperty("is_l_crop_enabled", isLCropEnabled)
                isCommentEnabled?.let { addProperty("is_comment_enabled", it) }
                addProperty("is_screen_off", isScreenOff)
                addProperty("sleep_timer_mode", sleepTimerMode)
                sleepTimerRemainingSeconds?.let { addProperty("sleep_timer_remaining_seconds", it) }
                addProperty("has_previous", hasPrevious)
                addProperty("has_next", hasNext)
                // チャプターが空の録画 (CM 判定なし) では、進捗バー側で「チャプターあり」と誤認しないよう配列ごと省く。
                if (chapters.isNotEmpty()) {
                    add("chapters", JsonArray().apply {
                        chapters.forEach { chapter ->
                            add(JsonObject().apply {
                                addProperty("start_seconds", chapter.startSeconds)
                                addProperty("end_seconds", chapter.endSeconds)
                                addProperty("is_cm", chapter.isCm)
                                addProperty("label", chapter.label)
                            })
                        }
                    })
                }
                // HonomiTV 側は State を受け取った時刻を基点に再生位置を補間する。
                // サーバーはデバイス一覧の変化でも同じ state を再ブロードキャストするため、
                // 「本当に新しい state か」を連番で見分けられないと進捗バーが巻き戻ってしまう。
                addProperty("state_sequence", ++stateSequence)
            }
            val stateJson = gson.toJson(state)
            latestStateJson = stateJson
            activeWebSocket?.send(stateJson)
        }
    }

    /** ルート画面の寿命に合わせて接続を開始する。同じ画面からの重複開始は無視する。 */
    fun start(scope: CoroutineScope) {
        if (connectionJob?.isActive == true) return
        connectionJob = scope.launch {
            launch {
                settingsRepository.castAccessMode.distinctUntilChanged().collect { mode ->
                    synchronized(stateLock) {
                        accessMode = mode
                    }
                    refreshNHKExclusionState()
                }
            }
            launch {
                settingsRepository.remoteVolumeControlMode.distinctUntilChanged().collect { mode ->
                    synchronized(stateLock) {
                        volumeControlMode = mode
                    }
                    refreshNHKExclusionState()
                }
            }
            val initialMode = settingsRepository.castAccessMode.first()
            val initialVolumeMode = settingsRepository.remoteVolumeControlMode.first()
            synchronized(stateLock) {
                accessMode = initialMode
                volumeControlMode = initialVolumeMode
            }
            refreshNHKExclusionState()
            combine(
                honomiAuthRepository.session,
                profileRepository.isProfileGateLocked,
                HonoLinkRoute.active,
            ) { session, isLocked, remote ->
                Triple(session, isLocked, remote)
            }
                .distinctUntilChanged()
                .collectLatest { (session, isLocked, remote) ->
                    if (isLocked || session == null) return@collectLatest
                    val viaLink = remote?.takeIf { it.session == session }
                    if (viaLink == null && session.origin.endsWith(".honolink.invalid:7000")) {
                        if (session.honoLink != null && context.getSystemService(android.os.PowerManager::class.java).isInteractive) {
                            honoLink.get().connectAutomatically(session)
                        }
                        return@collectLatest
                    }
                    while (currentCoroutineContext().isActive) {
                        try {
                            val deviceId = withContext(Dispatchers.IO) {
                                sessionStore.remoteDeviceId()
                            }

                            val completed = CompletableDeferred<Unit>()
                            val deviceName = context.honomiDeviceName()
                            val url = session.origin.toHttpUrl().newBuilder()
                                .addPathSegments("api/remote/receiver")
                                .addPathSegment(deviceId)
                                .addQueryParameter("device_name", deviceName)
                                .build()
                            val request = Request.Builder()
                                .url(url)
                                .header("Authorization", "Bearer ${session.token}")
                                .build()
                            val listener = object : WebSocketListener() {
                                override fun onOpen(webSocket: WebSocket, response: Response) {
                                    synchronized(stateLock) {
                                        activeWebSocket = webSocket
                                        // 再接続時は一時的な Idle で再生中の状態を上書きせず、直前の完全な状態を即座に再送する。
                                        latestStateJson?.let(webSocket::send) ?: sendState(contentType = "Idle")
                                    }
                                }

                                override fun onMessage(webSocket: WebSocket, text: String) {
                                    when (val event = parseHonomiRemoteServerEvent(gson, text)) {
                                        HonomiRemoteServerEvent.RequestState -> synchronized(stateLock) {
                                            latestStateJson?.let(webSocket::send)
                                        }
                                        is HonomiRemoteServerEvent.RequestArtwork -> synchronized(stateLock) {
                                            val hash = cachedArtworkHash
                                            val dataUrl = cachedArtworkDataUrl
                                            if (hash == event.artworkHash && dataUrl != null) {
                                                val payload = JsonObject().apply {
                                                    addProperty("type", "Artwork")
                                                    addProperty("artwork_hash", hash)
                                                    addProperty("artwork_data_url", dataUrl)
                                                }
                                                webSocket.send(gson.toJson(payload))
                                            }
                                        }
                                        is HonomiRemoteServerEvent.Command -> {
                                            val mode = synchronized(stateLock) { accessMode }
                                            if (mode != CastAccessMode.OFF) _commands.tryEmit(event.command)
                                        }
                                        null -> Unit
                                    }
                                }

                                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                                    if (code == 4001) scope.launch { honomiAuthRepository.expireSession(session) }
                                    webSocket.close(code, null)
                                }

                                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                                    completed.complete(Unit)
                                }

                                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                                    if (viaLink == null && session.honoLink != null && response == null && HonoLinkRoute.unavailable(t)) {
                                        scope.launch(Dispatchers.IO) { honoLink.get().connectAutomatically(session) }
                                    }
                                    Log.w(TAG, "Remote control connection failed; reconnecting.", t)
                                    completed.complete(Unit)
                                }
                            }
                            val webSocket = viaLink?.socket(request, listener) ?: webSocketClient.newWebSocket(request, listener)
                            try {
                                completed.await()
                            } finally {
                                synchronized(stateLock) {
                                    if (activeWebSocket === webSocket) activeWebSocket = null
                                }
                                webSocket.cancel()
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (t: Throwable) {
                            Log.w(TAG, "Remote control loop error; retrying.", t)
                        }
                        delay(RECONNECT_DELAY_MILLISECONDS)
                    }
                }
        }
    }

    private companion object {
        const val TAG = "HonomiRemoteControl"
        const val RECONNECT_DELAY_MILLISECONDS = 3_000L
        const val MAX_ARTWORK_DIMENSION_PX = 256
        const val ARTWORK_JPEG_QUALITY = 75
        const val MAX_ARTWORK_JPEG_BYTES = 300 * 1024
    }
}
