package com.beeregg2001.komorebi.ui.focus

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal val LocalVerticalRows = compositionLocalOf<VerticalRowNavigation?> { null }

/** A column item can contain more than one stop, e.g. cards and a link below them. */
internal class VerticalRowNavigation(
    private val state: LazyListState,
    private val rows: List<Pair<String, Int>>,
    private val scope: CoroutineScope,
) {
    private val entries = mutableMapOf<String, () -> Boolean>()
    private var scrolling = false

    @Composable
    fun button(id: String, requester: FocusRequester): Modifier =
        row(id) { requester.requestFocus() }.focusRequester(requester)

    @Composable
    fun row(id: String, enter: () -> Boolean): Modifier {
        val current = rememberUpdatedState(enter)
        DisposableEffect(this, id) {
            entries[id] = { current.value() }
            onDispose { entries.remove(id) }
        }
        return Modifier.onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val step = when (event.key) {
                Key.DirectionUp -> -1
                Key.DirectionDown -> 1
                else -> return@onPreviewKeyEvent false
            }
            if (scrolling) return@onPreviewKeyEvent true
            val index = rows.indexOfFirst { it.first == id }
            if (index < 0) return@onPreviewKeyEvent false
            val (target, item) = rows.getOrNull(index + step) ?: return@onPreviewKeyEvent false
            val request = entries[target]
            if (request != null && state.layoutInfo.visibleItemsInfo.any { it.index == item }) {
                return@onPreviewKeyEvent request()
            }

            // Do not let spatial search jump to a distant mounted row while this one attaches.
            scrolling = true
            scope.launch {
                try {
                    state.scrollToItem(item)
                    withFrameNanos { }
                    entries[target]?.invoke()
                } finally {
                    scrolling = false
                }
            }
            true
        }
    }
}

@Composable
internal fun rememberVerticalRows(
    state: LazyListState,
    rows: List<Pair<String, Int>>,
): VerticalRowNavigation {
    val scope = rememberCoroutineScope()
    return remember(state, rows) { VerticalRowNavigation(state, rows, scope) }
}
