package com.beeregg2001.komorebi.ui.player

import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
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
        fun smb(metadata: SmbPlaybackMetadata, timeFormat: String): PlayerProgramPresentation {
            val formatter = if (timeFormat == "12h") smbModified12hFormat else smbModified24hFormat
            val modified = metadata.lastModifiedMs.takeIf { it > 0L }?.let {
                Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(formatter)
            } ?: "記録されていません"
            return PlayerProgramPresentation(
                channelName = "ローカルファイル",
                title = metadata.title,
                description = "ローカルファイルです。放送番組情報はありません。",
                metadata = listOf(
                    "場所" to metadata.location,
                    "サイズ" to "%,d bytes".format(Locale.JAPAN, metadata.sizeBytes.coerceAtLeast(0L)),
                    "更新日時" to modified,
                ),
            )
        }

        fun jellyfin(
            item: JellyfinVodItem,
            displayTitle: String,
            playbackInfo: JellyfinVodPlaybackInfo? = null,
        ): PlayerProgramPresentation {
            val durationMin = (item.durationMs / 60_000L).toInt()
            val metadata = buildList {
                item.seriesName?.takeIf { it.isNotBlank() && it != displayTitle }?.let {
                    add("シリーズ" to it)
                }
                if (item.isEpisode && item.indexNumber != null) {
                    val seasonPrefix = item.parentIndexNumber?.let { "シーズン$it " } ?: ""
                    add("エピソード" to "${seasonPrefix}第${item.indexNumber}話")
                }
                item.productionYear?.let { add("公開年" to "${it}年") }
                if (durationMin > 0) add("再生時間" to "${durationMin}分")
                playbackInfo?.let { add("再生方式" to it.playMethod.apiValue) }
                item.path?.takeIf { it.isNotBlank() }?.let { add("パス" to it) }
            }
            return PlayerProgramPresentation(
                channelName = item.seriesName?.takeIf { it.isNotBlank() && it != displayTitle } ?: "Jellyfin",
                title = displayTitle,
                description = item.overview.takeIf { it.isNotBlank() } ?: "概要情報はありません。",
                metadata = metadata,
            )
        }
    }
}
