package com.beeregg2001.komorebi.ui.video.components

import com.beeregg2001.komorebi.data.model.RecordCategory
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.vector.ImageVector
import com.beeregg2001.komorebi.R

internal val RecordCategory.label: Int
    get() = when (this) {
        RecordCategory.ALL -> R.string.video_category_all
        RecordCategory.UNWATCHED -> R.string.video_category_unwatched
        RecordCategory.MYLIST -> R.string.video_category_mylist
        RecordCategory.CAPTURES -> R.string.video_category_captures
        RecordCategory.SERIES -> R.string.video_category_series
        RecordCategory.GENRE -> R.string.video_category_genre
        RecordCategory.CHANNEL -> R.string.video_category_channel
        RecordCategory.TIME -> R.string.video_category_time
    }

internal val RecordCategory.icon: ImageVector
    get() = when (this) {
        RecordCategory.ALL -> Icons.Default.AllInclusive
        RecordCategory.UNWATCHED -> Icons.Default.NewReleases
        RecordCategory.MYLIST -> Icons.Default.Bookmark
        RecordCategory.CAPTURES -> Icons.Default.PhotoLibrary
        RecordCategory.SERIES -> Icons.Default.VideoLibrary
        RecordCategory.GENRE -> Icons.Default.Category
        RecordCategory.CHANNEL -> Icons.Default.Tv
        RecordCategory.TIME -> Icons.Default.Schedule
    }
