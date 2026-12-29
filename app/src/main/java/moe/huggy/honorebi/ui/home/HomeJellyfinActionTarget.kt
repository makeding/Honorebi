package moe.huggy.honorebi.ui.home

import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem

internal data class HomeJellyfinActionTarget(
    val item: JellyfinVodItem,
    val section: String?,
    val focusId: String = item.id,
)
