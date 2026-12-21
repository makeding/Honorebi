package com.beeregg2001.komorebi.ui.player

import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import android.content.Context
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodPlaybackInfo
import com.beeregg2001.komorebi.ui.video.smb.SmbPlaybackMetadata
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val smbModified12hFormat = DateTimeFormatter.ofPattern("yyyy/MM/dd a h:mm", Locale.JAPAN)
private val smbModified24hFormat = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm", Locale.JAPAN)

/**
 * Content for the fixed [PlayerProgramPanel].  Sources supply only facts they own;
 * in particular SMB never invents an EPG programme or broadcast schedule.
 */
data class PlayerProgramPresentation(
    val channelName: String,
    val logoUrl: String = "",
    val shouldCropLogo: Boolean = false,
    val title: String,
    val description: String?,
    val detail: Map<String, String>? = null,
    val metadata: List<Pair<String, String>>,
) {
    companion object {
        fun smb(context: Context, metadata: SmbPlaybackMetadata, timeFormat: String): PlayerProgramPresentation {
            val formatter = if (timeFormat == "12h") smbModified12hFormat else smbModified24hFormat
            val modified = metadata.lastModifiedMs.takeIf { it > 0L }?.let {
                Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(formatter)
            } ?: context.getString(R.string.player_not_recorded)
            return PlayerProgramPresentation(
                channelName = context.getString(R.string.player_local_file),
                title = metadata.title,
                description = context.getString(R.string.player_local_description),
                metadata = listOf(
                    context.getString(R.string.player_location) to metadata.location,
                    context.getString(R.string.player_size) to "%,d bytes".format(Locale.JAPAN, metadata.sizeBytes.coerceAtLeast(0L)),
                    context.getString(R.string.player_modified) to modified,
                ),
            )
        }

        fun jellyfin(
            context: Context,
            item: JellyfinVodItem,
            displayTitle: String,
            playbackInfo: JellyfinVodPlaybackInfo? = null,
        ): PlayerProgramPresentation {
            val durationMin = (item.durationMs / 60_000L).toInt()
            val summaryMeta = buildList {
                if (item.isEpisode && item.parentIndexNumber != null) {
                    add(context.getString(R.string.player_season, item.parentIndexNumber))
                }
                item.productionYear?.let { add(context.getString(R.string.player_year, it)) }
                if (durationMin > 0) add(context.getString(R.string.player_minutes, durationMin))
            }.joinToString(" · ")
            return PlayerProgramPresentation(
                channelName = item.seriesName?.takeIf { it.isNotBlank() && it != displayTitle } ?: "Jellyfin",
                title = displayTitle,
                description = item.overview.takeIf { it.isNotBlank() } ?: context.getString(R.string.player_no_overview),
                metadata = if (summaryMeta.isNotBlank()) listOf(context.getString(R.string.player_information) to summaryMeta) else emptyList(),
            )
        }
    }
}
