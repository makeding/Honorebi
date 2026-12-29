package com.beeregg2001.komorebi.ui.home

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import com.beeregg2001.komorebi.ui.focus.StableRowFocus
import com.beeregg2001.komorebi.ui.focus.rememberStableRowFocus

/** A row owns its stable child identity independently from banner/player focus. */
internal typealias VideoRowFocus = StableRowFocus

@Composable
internal fun rememberVideoRowFocus(ids: List<String>, state: LazyListState): VideoRowFocus =
    rememberStableRowFocus(ids = ids, state = state, tag = "VideoRowEntry")
