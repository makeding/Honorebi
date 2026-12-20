package com.beeregg2001.komorebi.data

data class HomeSectionVisibility(
    val showHistory: Boolean = true,
    val showRecentRecordings: Boolean = true,
    val showJellyfinVideos: Boolean = false,
    val showJellyfinAudio: Boolean = false,
    val showLastWatched: Boolean = true,
    val showHotChannels: Boolean = true,
    val showPickup: Boolean = true,
    val showUpcomingReserves: Boolean = true,
) {
    fun isEnabled(section: HomeSection): Boolean = when (section) {
        HomeSection.HISTORY -> showHistory
        HomeSection.RECENT_RECORDINGS -> showRecentRecordings
        HomeSection.JELLYFIN_VIDEOS -> showJellyfinVideos
        HomeSection.JELLYFIN_AUDIO -> showJellyfinAudio
        HomeSection.LAST_WATCHED -> showLastWatched
        HomeSection.HOT_CHANNELS -> showHotChannels
        HomeSection.PICKUP -> showPickup
        HomeSection.UPCOMING_RESERVES -> showUpcomingReserves
    }

    fun withSectionEnabled(section: HomeSection, enabled: Boolean): HomeSectionVisibility = when (section) {
        HomeSection.HISTORY -> copy(showHistory = enabled)
        HomeSection.RECENT_RECORDINGS -> copy(showRecentRecordings = enabled)
        HomeSection.JELLYFIN_VIDEOS -> copy(showJellyfinVideos = enabled)
        HomeSection.JELLYFIN_AUDIO -> copy(showJellyfinAudio = enabled)
        HomeSection.LAST_WATCHED -> copy(showLastWatched = enabled)
        HomeSection.HOT_CHANNELS -> copy(showHotChannels = enabled)
        HomeSection.PICKUP -> copy(showPickup = enabled)
        HomeSection.UPCOMING_RESERVES -> copy(showUpcomingReserves = enabled)
    }
}

enum class HomeSection(
    val id: String,
    val label: String,
    val defaultEnabled: Boolean,
) {
    HISTORY("history", "続きを見る", true),
    RECENT_RECORDINGS("recentRecordings", "最近の録画", true),
    JELLYFIN_VIDEOS("jellyfin", "Jellyfin 動画", false),
    JELLYFIN_AUDIO("jellyfinAudio", "Jellyfin 音楽", false),
    LAST_WATCHED("lastWatched", "最近視聴したチャンネル", true),
    HOT_CHANNELS("hot", "盛り上がっているチャンネル", true),
    PICKUP("pickup", "ジャンルピックアップ", true),
    UPCOMING_RESERVES("upcoming", "今後の録画予約", true),
}
