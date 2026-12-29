package com.beeregg2001.komorebi.ui.video.smb

import com.beeregg2001.komorebi.data.smb.SmbItem
import com.beeregg2001.komorebi.data.smb.SmbTitleFormatter
import com.beeregg2001.komorebi.data.smb.SmbTitleMode

/**
 * Local-file presentation data. It deliberately has no recorded-program identity, provider
 * relation, EPG dates, channel, history, or stream-session fields.
 */
data class SmbPlaybackMetadata(
    val stableId: String,
    val title: String,
    val location: String,
    val thumbnailUrl: String?,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
) {
    companion object {
        fun from(
            item: SmbItem,
            titleMode: SmbTitleMode = SmbTitleMode.FRIENDLY,
        ) = SmbPlaybackMetadata(
            stableId = "smb:${item.path}",
            title = SmbTitleFormatter.formatTitle(item.name, titleMode, item.path),
            location = item.path,
            thumbnailUrl = item.thumbnailUrl,
            sizeBytes = item.size,
            lastModifiedMs = item.lastModified,
        )
    }
}
