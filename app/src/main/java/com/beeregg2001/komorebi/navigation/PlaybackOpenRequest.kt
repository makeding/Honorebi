package com.beeregg2001.komorebi.navigation

enum class PlaybackOpenSource {
    Remote,
    DeepLink,
}

sealed interface PlaybackOpenRequest {
    val source: PlaybackOpenSource

    class LocalFile(val uri: android.net.Uri, val mimeType: String?) : PlaybackOpenRequest {
        override val source = PlaybackOpenSource.DeepLink
    }

    sealed interface Castable : PlaybackOpenRequest

    data class Live(
        val displayChannelId: String,
        override val source: PlaybackOpenSource,
    ) : Castable

    data class Recording(
        val recordedProgramId: Int,
        val positionSeconds: Double? = null,
        override val source: PlaybackOpenSource,
    ) : Castable
}
