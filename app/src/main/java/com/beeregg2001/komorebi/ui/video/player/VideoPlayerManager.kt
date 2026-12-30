@file:OptIn(UnstableApi::class)

package com.beeregg2001.komorebi.ui.video.player

import moe.huggy.honorebi.media.session.PlaybackSessionController
import moe.huggy.honorebi.media.session.OnDemandPlaybackSession
import moe.huggy.honorebi.media.session.RecordedPlaybackLifecycle
import com.beeregg2001.komorebi.media.session.PlayerErrorRecovery

import com.beeregg2001.komorebi.ui.subtitle.AssTrackRenderer
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.Tracks
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import com.beeregg2001.komorebi.util.playbackHttpDataSourceFactory
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.metadata.id3.PrivFrame
import com.beeregg2001.komorebi.NativeLib
import com.beeregg2001.komorebi.media.subtitle.NativeCaptionCue
import com.beeregg2001.komorebi.media.subtitle.NativeCaptionDecoder
import com.beeregg2001.komorebi.media.subtitle.NativeCaptionLanguage
import com.beeregg2001.komorebi.media.subtitle.AribId3PrivPayloadRouter
import com.beeregg2001.komorebi.media.subtitle.CaptionDecodeRouter
import com.beeregg2001.komorebi.media.subtitle.CaptionGenerationFence
import com.beeregg2001.komorebi.media.runtime.PlayerBufferProfile
import com.beeregg2001.komorebi.media.runtime.PlayerProfile
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedLoadDataType
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedLoadRetryDecision
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedLoadRetryPolicy
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedPlayerBufferProfile
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedPlayerConstructionKey
import com.beeregg2001.komorebi.ui.video.player.policy.RecordedMpegTsPassthroughPolicy
import com.beeregg2001.komorebi.data.model.AudioMode
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.util.mmts.B60DataBroadcastingCallback
import com.beeregg2001.komorebi.viewmodel.SettingsViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.OffsetDateTime
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

private const val TAG = "VideoPlayerManager"

private fun RecordedProgram.epgDurationUs(): Long {
    return runCatching {
        val startMs = OffsetDateTime.parse(startTime).toInstant().toEpochMilli()
        val endMs = OffsetDateTime.parse(endTime).toInstant().toEpochMilli()
        (endMs - startMs).coerceAtLeast(0L) * 1_000L
    }.getOrDefault(C.TIME_UNSET)
}

private class HonomiLikeHlsLoadErrorHandlingPolicy(
    private val isNetworkAvailable: () -> Boolean,
) : DefaultLoadErrorHandlingPolicy() {
    override fun getMinimumLoadableRetryCount(dataType: Int): Int {
        return RecordedLoadRetryPolicy.minimumLoadableRetryCount(
            when (dataType) {
                C.DATA_TYPE_MANIFEST -> RecordedLoadDataType.Manifest
                C.DATA_TYPE_MEDIA -> RecordedLoadDataType.Media
                C.DATA_TYPE_MEDIA_INITIALIZATION -> RecordedLoadDataType.MediaInitialization
                else -> RecordedLoadDataType.Other
            },
            super.getMinimumLoadableRetryCount(dataType),
        )
    }

    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val networkAvailable = isNetworkAvailable()
        val isHttp422 = loadErrorInfo.exception.isHttpResponseCode(422)
        val defaultDelayMs = if (networkAvailable && !isHttp422) {
            super.getRetryDelayMsFor(loadErrorInfo)
        } else {
            C.TIME_UNSET
        }
        return when (val decision = RecordedLoadRetryPolicy.retryDecision(
            networkAvailable = networkAvailable,
            isHttp422 = isHttp422,
            errorCount = loadErrorInfo.errorCount,
            media3CanRetry = defaultDelayMs != C.TIME_UNSET,
        )) {
            RecordedLoadRetryDecision.DoNotRetry -> C.TIME_UNSET
            is RecordedLoadRetryDecision.RetryAfter -> decision.delayMs
        }
    }
}

private fun IOException.isHttpResponseCode(responseCode: Int): Boolean {
    var cause: Throwable? = this
    while (cause != null) {
        if (cause is HttpDataSource.InvalidResponseCodeException && cause.responseCode == responseCode) {
            return true
        }
        cause = cause.cause
    }
    return false
}

@Composable
@androidx.annotation.OptIn(UnstableApi::class)
fun rememberManagedExoPlayer(
    controller: PlaybackSessionController,
    program: RecordedProgram?,
    recordedPlaybackFence: RecordedPlaybackFence,
    isLiveStream: Boolean,
    vs: VideoPlayerState,
    scope: CoroutineScope,
    onSubtitleCue: (NativeCaptionCue) -> Unit,
    subtitleLanguageId: Int,
    subtitleResetSerial: Int,
    onSubtitleLanguagesChanged: (List<NativeCaptionLanguage>) -> Unit,
    onVideoSizeChanged: (Int, Int, Float) -> Unit,
    onBufferingChanged: (Boolean) -> Unit,
    onVideoTracksChanged: (Tracks) -> Unit = {},
    onDurationChanged: (Long) -> Unit = {},
    onPlaybackEnded: () -> Unit = {},
    dataBroadcastingCallback: B60DataBroadcastingCallback? = null,
    seekResolutionRef: AtomicReference<RecordedSeekResolution?>? = null,
    sourceBytesRead: AtomicLong? = null,
    enableHdrToSdrToneMapping: Boolean = false,
    isNetworkAvailable: () -> Boolean = { true },
    onStreamSessionExpired: suspend (ExoPlayer) -> Boolean = { false },
    onPlayerErrorRecovery: suspend (ExoPlayer, PlaybackException) -> PlayerErrorRecovery = { _, _ ->
        PlayerErrorRecovery.UseDefault
    },
    onStopOrDispose: (ExoPlayer) -> Unit,
    onPausedAfterStandby: () -> Unit = {},
    settingsViewModel: SettingsViewModel,
    localRecording: moe.huggy.honorebi.media.local.LocalRecording? = null,
    assController: com.beeregg2001.komorebi.ui.subtitle.AssTrackController? = null,
): ExoPlayer {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val backendType by settingsViewModel.backendType.collectAsStateWithLifecycle()
    val edcbPlayMethod by settingsViewModel.edcbRecordPlayMethod.collectAsStateWithLifecycle()
    val isEdcbDirect = localRecording == null && backendType == "EDCB" && edcbPlayMethod == "DIRECT"
    val isRecordingChasePlayback =
        program?.isRecording == true || program?.recordedVideo?.status.equals("Recording", ignoreCase = true)
    val isRawMmtsPlayback = (localRecording != null && !localRecording.isOfflineHls) ||
        (program?.requiresRawMmtsPlayback == true && vs.currentQuality.isRawMmts)
    val isOriginalMpegTsPlayback = RecordedMpegTsPassthroughPolicy.shouldUseTsReadEx(
        containerFormat = program?.recordedVideo?.containerFormat,
        qualityValue = vs.currentQuality.value,
    )
    val programDurationUs = ((program?.recordedVideo?.duration ?: 0.0) * 1_000_000.0).toLong()
    val epgDurationUs = program?.epgDurationUs() ?: C.TIME_UNSET
    val tsreadexServiceId = program?.channel?.serviceId ?: -1
    val smbServerList = if (localRecording == null) {
        settingsViewModel.smbServerList.collectAsStateWithLifecycle().value
    } else emptyList()
    val programRef = remember(program?.id) { AtomicReference(program) }
    val programDurationUsRef = remember(program?.id) { AtomicLong(programDurationUs) }
    SideEffect {
        programRef.set(program)
        if (programDurationUs > 0L) programDurationUsRef.set(programDurationUs)
    }
    val fileSizeBytesRef = remember(program?.id, isOriginalMpegTsPlayback, isRawMmtsPlayback) {
        AtomicLong(0L)
    }
    val fileSizeReferenceDurationUsRef = remember(
        program?.id,
        isOriginalMpegTsPlayback,
        isRecordingChasePlayback
    ) {
        AtomicLong(if (isRecordingChasePlayback) 0L else programDurationUs)
    }
    val constructionKey = RecordedPlayerConstructionKey(
        programId = program?.id,
        isRecordingChasePlayback = isRecordingChasePlayback,
        isRawMmtsPlayback = isRawMmtsPlayback,
        isOriginalMpegTsPlayback = isOriginalMpegTsPlayback,
        isEdcbDirect = isEdcbDirect,
        tsreadexServiceId = tsreadexServiceId,
        chaseProgramWindowDurationUs = if (
            isRecordingChasePlayback && (isRawMmtsPlayback || isOriginalMpegTsPlayback)
        ) epgDurationUs else C.TIME_UNSET,
        enableHdrToSdrToneMapping = enableHdrToSdrToneMapping,
    )

    val captionQuality = vs.currentQuality.value
    val subtitleFontId by settingsViewModel.subtitleFont.collectAsStateWithLifecycle()
    val captionDecoder = remember(recordedPlaybackFence.identity, captionQuality, constructionKey) {
        NativeCaptionDecoder(context, fontId = subtitleFontId)
    }
    val superimposeDecoder = remember(recordedPlaybackFence.identity, captionQuality, constructionKey) {
        NativeCaptionDecoder(
            captionType = NativeCaptionDecoder.TYPE_SUPERIMPOSE,
            context = context,
            fontId = subtitleFontId
        )
    }
    val b62SubtitleSamples = remember(recordedPlaybackFence.identity, captionQuality, constructionKey) {
        Channel<FencedB62SubtitleSample>(
            capacity = 4,
            onBufferOverflow = BufferOverflow.DROP_OLDEST
        )
    }
    val captionFence = remember(captionDecoder) {
        CaptionGenerationFence {
            captionQuality == vs.currentQuality.value && recordedPlaybackFence.accepts()
        }
    }
    val currentSubtitleLanguageId = rememberUpdatedState(subtitleLanguageId)
    val currentOnSubtitleLanguagesChanged = rememberUpdatedState(onSubtitleLanguagesChanged)
    val currentOnVideoTracksChanged = rememberUpdatedState(onVideoTracksChanged)
    val currentOnVideoSizeChanged = rememberUpdatedState(onVideoSizeChanged)
    val currentOnBufferingChanged = rememberUpdatedState(onBufferingChanged)
    val currentOnDurationChanged = rememberUpdatedState(onDurationChanged)
    val currentOnPlaybackEnded = rememberUpdatedState(onPlaybackEnded)
    val currentOnStreamSessionExpired = rememberUpdatedState(onStreamSessionExpired)
    val currentOnPlayerErrorRecovery = rememberUpdatedState(onPlayerErrorRecovery)
    val currentOnStopOrDispose = rememberUpdatedState(onStopOrDispose)
    val currentOnPausedAfterStandby = rememberUpdatedState(onPausedAfterStandby)
    LaunchedEffect(captionDecoder, superimposeDecoder, subtitleFontId) {
        withContext(Dispatchers.IO) {
            captionDecoder.setFontId(subtitleFontId)
            superimposeDecoder.setFontId(subtitleFontId)
        }
    }
    LaunchedEffect(captionFence, subtitleResetSerial) {
        captionFence.reset()
        captionDecoder.reset(currentSubtitleLanguageId.value)
        superimposeDecoder.reset()
        currentOnSubtitleLanguagesChanged.value(emptyList())
    }
    LaunchedEffect(captionDecoder, b62SubtitleSamples, recordedPlaybackFence.identity) {
        for (fencedSample in b62SubtitleSamples) {
            if (!(captionFence.accepts(fencedSample.epoch) && recordedPlaybackFence.accepts(fencedSample.token))) continue
            val decoded = withContext(Dispatchers.Default) {
                CaptionDecodeRouter.decodeB62(
                    sample = fencedSample.sample,
                    captionDecoder = captionDecoder,
                    superimposeDecoder = superimposeDecoder,
                    captionsEnabled = vs.isSubtitleEnabled,
                )
            } ?: continue
            if (!(captionFence.accepts(fencedSample.epoch) && recordedPlaybackFence.accepts(fencedSample.token))) continue
            if (decoded.type == NativeCaptionDecoder.TYPE_CAPTION) {
                currentOnSubtitleLanguagesChanged.value(decoded.languages)
            }
            if (decoded.render) decoded.cues.forEach(onSubtitleCue)
        }
    }
    LaunchedEffect(subtitleLanguageId, recordedPlaybackFence.identity) {
        if (recordedPlaybackFence.accepts()) {
            captionDecoder.switchLanguage(subtitleLanguageId)
        }
    }
    DisposableEffect(captionDecoder, b62SubtitleSamples) {
        onDispose {
            captionFence.retire()
            b62SubtitleSamples.close()
            captionDecoder.close()
            superimposeDecoder.close()
        }
    }

    val applyAudioSelectionAndMatrix = { mode: AudioMode, player: ExoPlayer ->
        val audioGroups = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }

        if (audioGroups.isNotEmpty()) {
            val sortedAudioGroups = audioGroups.sortedBy { group ->
                group.mediaTrackGroup.getFormat(0).id?.toIntOrNull() ?: Int.MAX_VALUE
            }

            val isSub = mode == AudioMode.SUB
            val builder = player.trackSelectionParameters.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)

            if (sortedAudioGroups.size > 1) {
                val targetGroupIndex = if (isSub) 1 else 0
                val targetGroup = sortedAudioGroups[targetGroupIndex.coerceAtMost(sortedAudioGroups.size - 1)]
                builder.addOverride(TrackSelectionOverride(targetGroup.mediaTrackGroup, 0))
            } else {
                val targetGroup = sortedAudioGroups.firstOrNull()
                if ((targetGroup?.mediaTrackGroup?.length ?: 0) > 1) {
                    val targetTrackIndex = if (isSub) 1 else 0
                    builder.addOverride(
                        TrackSelectionOverride(targetGroup!!.mediaTrackGroup, targetTrackIndex)
                    )
                }
            }
            player.trackSelectionParameters = builder.build()
        }
    }

    val currentKeepPlayingInBackground by rememberUpdatedState(
        com.beeregg2001.komorebi.media.LocalBackgroundAudioPlaybackEnabled.current
    )
    val currentLifecycle by rememberUpdatedState(lifecycleOwner.lifecycle)
    val isDeviceInteractive = com.beeregg2001.komorebi.media.LocalDeviceInteractive.current
    val powerAllowed = rememberPlaybackPowerAllowed()
    val playback = remember(
        scope,
        recordedPlaybackFence.identity,
        constructionKey,
        captionQuality,
        smbServerList,
        dataBroadcastingCallback,
        assController,
    ) {
        Log.i(TAG, "Building recorded ExoPlayer: $constructionKey")
        val originalDataSourceFactory = if (localRecording != null) {
            androidx.media3.datasource.DefaultDataSource.Factory(context)
        } else {
            val httpDataSourceFactory = playbackHttpDataSourceFactory(context)
            val accessSettings = dagger.hilt.android.EntryPointAccessors.fromApplication(
                context.applicationContext, com.beeregg2001.komorebi.util.PlaybackHttpEntryPoint::class.java
            ).settingsRepository()

            val nativeLib = NativeLib()

            buildRecordedDataSourceFactory(
                nativeLib = nativeLib,
                httpDataSourceFactory = httpDataSourceFactory,
                accessConfiguration = { accessSettings.awaitCloudflareAccessConfigurationBlocking() },
                constructionKey = constructionKey,
                smbServerList = smbServerList,
                scope = scope,
                fileSizeBytesRef = fileSizeBytesRef,
                fileSizeReferenceDurationUsRef = fileSizeReferenceDurationUsRef,
                programRef = programRef,
                programDurationUsRef = programDurationUsRef,
            )
        }
        val dataSourceFactory = DataSource.Factory {
            originalDataSourceFactory.createDataSource().apply {
                if (sourceBytesRead != null) addTransferListener(object : TransferListener {
                    override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
                    override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
                    override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) = Unit
                    override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
                        sourceBytesRead.addAndGet(bytesTransferred.toLong())
                    }
                })
            }
        }
        val customExtractorsFactory = buildRecordedExtractorsFactory(
            constructionKey = constructionKey,
            epgDurationUs = epgDurationUs,
            programRef = programRef,
            programDurationUsRef = programDurationUsRef,
            fileSizeBytesRef = fileSizeBytesRef,
            fileSizeReferenceDurationUsRef = fileSizeReferenceDurationUsRef,
            onRawMmtsSubtitleData = { sample ->
                if (captionFence.accepts()) {
                    b62SubtitleSamples.trySend(
                        FencedB62SubtitleSample(recordedPlaybackFence.tokenOrNull(), sample, captionFence.token())
                    )
                }
            },
            dataBroadcastingCallback = dataBroadcastingCallback,
            onTlvTracksChanged = { localRecording?.events?.tracksChanged(it) },
            seekResolutionRef = seekResolutionRef,
            assController = assController,
        )

        val mediaSourceFactory = if (localRecording != null && !localRecording.isOfflineHls) {
            androidx.media3.exoplayer.source.ProgressiveMediaSource.Factory(dataSourceFactory, customExtractorsFactory)
        } else if (localRecording?.isOfflineHls == true) {
            DefaultMediaSourceFactory(dataSourceFactory)
        } else {
            DefaultMediaSourceFactory(dataSourceFactory, customExtractorsFactory)
                .setLoadErrorHandlingPolicy(HonomiLikeHlsLoadErrorHandlingPolicy(isNetworkAvailable))
        }

        val bufferProfile = RecordedPlayerBufferProfile.select(
            isRawMmtsPlayback = isRawMmtsPlayback,
            isRecordingChasePlayback = isRecordingChasePlayback,
        )
        val session = OnDemandPlaybackSession(
            context = context,
            profile = PlayerProfile(
                buffer = PlayerBufferProfile(
                    minBufferMs = bufferProfile.minBufferMs,
                    maxBufferMs = bufferProfile.maxBufferMs,
                    bufferForPlaybackMs = bufferProfile.bufferForPlaybackMs,
                    bufferForPlaybackAfterRebufferMs = bufferProfile.bufferForPlaybackAfterRebufferMs,
                    targetBufferBytes = bufferProfile.targetBufferBytes,
                ),
                enableHdrToSdrToneMapping = enableHdrToSdrToneMapping,
                recoverLateVideoFrames = isOriginalMpegTsPlayback,
                boostOriginalTsAudio = isOriginalMpegTsPlayback,
                subtitleRenderer = assController?.let { controller -> { AssTrackRenderer(controller) } },
            ),
            mediaSourceFactory = mediaSourceFactory,
        )
        val playback = RecordedPlaybackLifecycle(
            session = session,
            scope = scope,
            powerAllowed = powerAllowed,
            started = { currentLifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) },
            keepPlaying = { currentKeepPlayingInBackground },
            isCurrent = recordedPlaybackFence::accepts,
            acceptsCaptions = { captionFence.accepts() },
            onRecovery = { player, error -> currentOnPlayerErrorRecovery.value(player, error) },
            onExpired = { currentOnStreamSessionExpired.value(it) },
            onBuffering = { currentOnBufferingChanged.value(it) },
            onStop = { currentOnStopOrDispose.value(it) },
            onPausedAfterStandby = { currentOnPausedAfterStandby.value() },
        )
        val managedPlayer = playback.exoPlayer
        session.runtime.addListener(object : Player.Listener {
            private var wasBuffering = false

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (!recordedPlaybackFence.accepts()) return
                currentOnVideoSizeChanged.value(
                    videoSize.width,
                    videoSize.height,
                    videoSize.pixelWidthHeightRatio,
                )
            }

            override fun onIsPlayingChanged(playing: Boolean) {
                if (!recordedPlaybackFence.accepts()) return
                vs.isPlayerPlaying = playing
            }

            override fun onTracksChanged(tracks: Tracks) {
                if (!recordedPlaybackFence.accepts()) return
                currentOnVideoTracksChanged.value(tracks)
                applyAudioSelectionAndMatrix(vs.currentAudioMode, managedPlayer)
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                if (!recordedPlaybackFence.accepts() ||
                    !AribId3PrivPayloadRouter.shouldResetForPositionDiscontinuity(reason)
                ) return
                if (!captionFence.accepts()) return
                captionFence.reset()
                captionDecoder.reset(currentSubtitleLanguageId.value)
                superimposeDecoder.reset()
                currentOnSubtitleLanguagesChanged.value(emptyList())
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (!recordedPlaybackFence.accepts()) return
                val isBuffering = playbackState == Player.STATE_BUFFERING
                currentOnBufferingChanged.value(isBuffering)
                if (isBuffering && !wasBuffering) {
                    Log.i(
                        TAG,
                        "Video buffering started. [recording_chase=$isRecordingChasePlayback, position_ms=${managedPlayer.currentPosition}, buffered_ms=${managedPlayer.bufferedPosition}, duration_ms=${managedPlayer.duration}]"
                    )
                }
                if (playbackState == Player.STATE_READY) {
                    currentOnDurationChanged.value(managedPlayer.duration)
                    if (wasBuffering) {
                        Log.i(
                            TAG,
                            "Video buffering ended. [recording_chase=$isRecordingChasePlayback, position_ms=${managedPlayer.currentPosition}, buffered_ms=${managedPlayer.bufferedPosition}, duration_ms=${managedPlayer.duration}]"
                        )
                    }
                }
                wasBuffering = isBuffering
                if (playbackState == Player.STATE_ENDED) currentOnPlaybackEnded.value()
            }

            override fun onMetadata(metadata: Metadata) {
                if (!captionFence.accepts()) return
                for (i in 0 until metadata.length()) {
                    val entry = metadata.get(i)
                    if (entry !is PrivFrame) continue
                    if (!entry.owner.equals("aribb24.js", ignoreCase = true)) continue
                    val decoded = CaptionDecodeRouter.decodeB24(
                        privateData = entry.privateData,
                        captionsEnabled = vs.isSubtitleEnabled,
                        captionDecoder = captionDecoder,
                        superimposeDecoder = superimposeDecoder,
                        ptsMs = managedPlayer.currentPosition,
                    ) ?: continue
                    if (!captionFence.accepts()) continue
                    if (decoded.type == NativeCaptionDecoder.TYPE_CAPTION) {
                        currentOnSubtitleLanguagesChanged.value(decoded.languages)
                    }
                    if (decoded.render) decoded.cues.forEach { cue ->
                        Log.i(TAG, "ARIB metadata cue: quality=$captionQuality, pts_ms=${cue.ptsMs}, duration_ms=${cue.durationMs}, clear=${cue.clearScreen}, images=${cue.images.size}")
                        onSubtitleCue(cue)
                    }
                }
            }
        })
        playback
    }
    val exoPlayer = playback.exoPlayer
    EnforcePlaybackLifecycle(exoPlayer, pauseOnStandby = false)
    LaunchedEffect(playback, vs.currentAudioMode) {
        applyAudioSelectionAndMatrix(vs.currentAudioMode, exoPlayer)
    }
    LaunchedEffect(playback, isDeviceInteractive) {
        playback.onInteractiveChanged(isDeviceInteractive)
    }
    DisposableEffect(controller, playback) {
        onDispose(playback.bind(controller))
    }
    DisposableEffect(lifecycleOwner, playback) {
        lifecycleOwner.lifecycle.addObserver(playback)
        onDispose { lifecycleOwner.lifecycle.removeObserver(playback) }
    }
    return exoPlayer
}
