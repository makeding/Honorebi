package com.beeregg2001.komorebi.ui.video.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector
import com.beeregg2001.komorebi.R

enum class RecordCategory(val label: Int, val icon: ImageVector) {
    ALL(R.string.video_category_all, Icons.Default.AllInclusive),
    UNWATCHED(R.string.video_category_unwatched, Icons.Default.NewReleases),
    MYLIST(R.string.video_category_mylist, Icons.Default.Bookmark),
    CAPTURES(R.string.video_category_captures, Icons.Default.PhotoLibrary),
    SERIES(R.string.video_category_series, Icons.Default.VideoLibrary),
    GENRE(R.string.video_category_genre, Icons.Default.Category),
    CHANNEL(R.string.video_category_channel, Icons.Default.Tv),
    TIME(R.string.video_category_time, Icons.Default.Schedule)
}
