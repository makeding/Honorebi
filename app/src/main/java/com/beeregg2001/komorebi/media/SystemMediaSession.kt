package com.beeregg2001.komorebi.media

import androidx.compose.runtime.LaunchedEffect
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.media.MediaMetadata as PlatformMediaMetadata
import android.media.session.MediaSession as PlatformMediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import moe.huggy.honorebi.data.honolink.HonoLinkRoute
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.beeregg2001.komorebi.R
import moe.huggy.honorebi.media.ApplyPlaybackAudioOutput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Publishes the player that is currently visible to Android's system media controls.
 *
 * Playback continues to be owned by the existing screen/ViewModel. This layer only
 * advertises its state and forwards commands, so releasing the session never releases
 * the underlying ExoPlayer.
 */
@Composable
fun SystemMediaSession(
    player: Player?,
    title: String,
    subtitle: String? = null,
    albumTitle: String? = null,
    artworkUrl: String? = null,
    artworkHeaders: Map<String, String> = emptyMap(),
    mediaType: Int = MediaMetadata.MEDIA_TYPE_VIDEO,
    isLoading: Boolean = player == null,
    onPrevious: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    onSeekRelative: ((Long) -> Unit)? = null,
    onStop: (() -> Unit)? = null,
    remoteCapabilities: RemotePlaybackCapabilities? = null
) {
    ApplyPlaybackAudioOutput(player)
    val context = LocalContext.current.applicationContext
    val controller = LocalSystemMediaSessionController.current
    val epoch = LocalSystemMediaSessionEpoch.current
    val currentOnPrevious = rememberUpdatedState(onPrevious)
    val currentOnNext = rememberUpdatedState(onNext)
    val currentOnSeekRelative = rememberUpdatedState(onSeekRelative)
    val currentOnStop = rememberUpdatedState(onStop)
    val currentRemoteCapabilities = rememberUpdatedState(remoteCapabilities)
    val hasPrevious = onPrevious != null
    val hasNext = onNext != null
    val canSeekRelative = onSeekRelative != null
    val artworkDataState = androidx.compose.runtime.remember(artworkUrl, artworkHeaders) {
        androidx.compose.runtime.mutableStateOf<ByteArray?>(null)
    }
    val artworkPeer by HonoLinkRoute.active.collectAsStateWithLifecycle()
    LaunchedEffect(artworkUrl, artworkHeaders, artworkPeer?.takeIf { artworkUrl?.startsWith(it.session.origin + "/") == true }) {
        if (artworkDataState.value == null) artworkDataState.value = loadArtworkData(context, artworkUrl, artworkHeaders)
    }
    val artworkData = artworkDataState.value
    val metadata = remember(title, subtitle, albumTitle, artworkUrl, artworkData, mediaType) {
        MediaMetadata.Builder()
            .setTitle(title)
            .setDisplayTitle(title)
            .setSubtitle(subtitle?.takeIf { it.isNotBlank() })
            .setArtist(subtitle?.takeIf { it.isNotBlank() })
            .setAlbumTitle(albumTitle?.takeIf { it.isNotBlank() })
            .setMediaType(mediaType)
            .setIsPlayable(true)
            .apply {
                setArtworkUri(artworkUrl.toArtworkUriOrNull())
                if (artworkData != null) {
                    setArtworkData(artworkData!!, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                }
            }
            .build()
    }

    DisposableEffect(controller, epoch, player, metadata, hasPrevious, hasNext, canSeekRelative, isLoading) {
        // A null player is an expected handoff/preparing state. The root-owned
        // controller intentionally retains its previous MediaSession instead
        // of replacing it with a short-lived platform session.
        val attachment = if (controller != null && epoch != null) controller.attach(
            epoch = epoch,
            player = player,
            metadata = metadata,
            isLoading = isLoading,
            onPrevious = { currentOnPrevious.value?.invoke() },
            onNext = { currentOnNext.value?.invoke() },
            onSeekRelative = { deltaMilliseconds -> currentOnSeekRelative.value?.invoke(deltaMilliseconds) },
            canSeekRelative = canSeekRelative,
            onStop = { currentOnStop.value?.invoke() },
            hasPrevious = hasPrevious,
            hasNext = hasNext,
            // チャプターや追いかけ再生の長さは再生中に変わり続けるため、値ではなく参照を渡して
            // MediaSession を attach し直さずに最新の内容を読めるようにする。
            remoteCapabilitiesProvider = { currentRemoteCapabilities.value },
        ) else null
        onDispose { controller?.detach(attachment) }
    }
}

/**
 * Keeps media buttons useful while no playback screen is open. Both skip directions
 * intentionally start the default live channel; navigation becomes relative only
 * after live playback has started.
 */
@Composable
fun IdleSystemMediaSession(
    enabled: Boolean,
    onStartDefaultChannel: () -> Unit
) {
    val context = LocalContext.current.applicationContext
    val currentOnStart = rememberUpdatedState(onStartDefaultChannel)
    val appArtwork = remember(context) {
        ContextCompat.getDrawable(context, R.mipmap.ic_launcher)
            ?.toBitmap(width = 256, height = 256, config = Bitmap.Config.ARGB_8888)
    }

    DisposableEffect(context, enabled) {
        if (!enabled) {
            return@DisposableEffect onDispose { }
        }

        val session = PlatformMediaSession(context, "HonorebiIdle").apply {
            setCallback(object : PlatformMediaSession.Callback() {
                override fun onPlay() = currentOnStart.value.invoke()

                override fun onSkipToPrevious() = currentOnStart.value.invoke()

                override fun onSkipToNext() = currentOnStart.value.invoke()
            })
            setPlaybackState(
                PlaybackState.Builder()
                    .setActions(
                        PlaybackState.ACTION_PLAY or
                            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                            PlaybackState.ACTION_SKIP_TO_NEXT
                    )
                    .setState(PlaybackState.STATE_STOPPED, 0L, 0f)
                    .build()
            )
            setMetadata(
                PlatformMediaMetadata.Builder()
                    .putString(PlatformMediaMetadata.METADATA_KEY_TITLE, "Honorebi")
                    .putString(PlatformMediaMetadata.METADATA_KEY_DISPLAY_TITLE, "Honorebi")
                    .apply {
                        if (appArtwork != null) {
                            putBitmap(PlatformMediaMetadata.METADATA_KEY_ART, appArtwork)
                            putBitmap(PlatformMediaMetadata.METADATA_KEY_ALBUM_ART, appArtwork)
                        }
                    }
                    .build()
            )
            isActive = true
        }
        onDispose { session.release() }
    }
}

private val artworkByteCache = LruCache<String, ByteArray>(8)

private fun String?.toArtworkUriOrNull(): Uri? =
    this?.trim()?.takeIf { it.isNotEmpty() }?.let(Uri::parse)
        // Only the app's image loader can route this origin. Publish its bytes, not a DNS URL.
        ?.takeUnless { it.host?.endsWith(".honolink.invalid", ignoreCase = true) == true }

private suspend fun loadArtworkData(
    context: Context,
    artworkUrl: String?,
    artworkHeaders: Map<String, String> = emptyMap(),
): ByteArray? {
    val url = artworkUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val cacheKey = if (artworkHeaders.isEmpty()) url else "$url#${artworkHeaders.hashCode()}"
    artworkByteCache.get(cacheKey)?.let { return it }
    val result = context.imageLoader.execute(
        ImageRequest.Builder(context)
            .data(url)
            .apply {
                artworkHeaders.forEach { (key, value) ->
                    if (key.isNotBlank() && value.isNotBlank()) {
                        addHeader(key, value)
                    }
                }
            }
            .size(320, 320)
            .allowHardware(false)
            .build()
    ) as? SuccessResult ?: return null
    return withContext(Dispatchers.Default) {
        val drawable = result.drawable
        val existingBitmap = (drawable as? BitmapDrawable)?.bitmap?.takeIf {
            !it.isRecycled && (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || it.config != Bitmap.Config.HARDWARE)
        }
        val ownedBitmap = existingBitmap == null
        val bitmap = existingBitmap ?: drawable.toBitmap(config = Bitmap.Config.ARGB_8888)
        try {
            ByteArrayOutputStream().use { output ->
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 85, output)) return@withContext null
                output.toByteArray().also { bytes ->
                    if (bytes.isNotEmpty()) artworkByteCache.put(cacheKey, bytes)
                }
            }
        } finally {
            if (ownedBitmap && !bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }
}

internal class SystemSessionPlayer(
    player: Player,
    private val metadata: MediaMetadata,
    private val forceLoading: Boolean,
    private val onPrevious: () -> Unit,
    private val onNext: () -> Unit,
    private val onSeekRelative: (Long) -> Unit,
    internal val canSeekRelative: Boolean,
    private val onStop: () -> Unit,
    private val hasPrevious: Boolean,
    private val hasNext: Boolean,
    private val isDeviceInteractive: () -> Boolean = { true },
) : ForwardingPlayer(player) {

    internal fun seekRelative(deltaMilliseconds: Long) = onSeekRelative(deltaMilliseconds)

    override fun getMediaMetadata(): MediaMetadata = metadata

    override fun getPlaybackState(): Int =
        if (forceLoading) Player.STATE_BUFFERING else super.getPlaybackState()

    override fun getAvailableCommands(): Player.Commands =
        super.getAvailableCommands().buildUpon()
            .addIf(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM, hasPrevious)
            .addIf(Player.COMMAND_SEEK_TO_PREVIOUS, hasPrevious)
            .addIf(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, hasNext)
            .addIf(Player.COMMAND_SEEK_TO_NEXT, hasNext)
            .build()

    override fun isCommandAvailable(command: Int): Boolean = when (command) {
        Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
        Player.COMMAND_SEEK_TO_PREVIOUS -> hasPrevious

        Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
        Player.COMMAND_SEEK_TO_NEXT -> hasNext
        else -> super.isCommandAvailable(command)
    }

    override fun hasPreviousMediaItem(): Boolean = hasPrevious

    override fun hasNextMediaItem(): Boolean = hasNext

    override fun seekToPreviousMediaItem() = onPrevious()

    override fun seekToPrevious() = onPrevious()

    override fun seekToNextMediaItem() = onNext()

    override fun seekToNext() = onNext()

    override fun stop() {
        val interactive = isDeviceInteractive()
        android.util.Log.i(
            "SystemMediaSession",
            "SystemSessionPlayer.stop() called: interactive=$interactive, playWhenReady=$playWhenReady",
        )
        if (!interactive) {
            pause()
            return
        }
        super.stop()
        onStop()
    }
}
