package com.beeregg2001.komorebi.ui.focus

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import com.beeregg2001.komorebi.common.requestFocusOnNextFrames
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Reusable stable-ID focus manager for horizontal/vertical Lazy rows on Android TV.
 *
 * Remembers the last focused item by stable ID (surviving list updates and recycling),
 * restores it on vertical/directional entry via `.focusProperties { onEnter = ... }.focusGroup()`,
 * and prunes stale [FocusRequester] entries when items leave the list.
 */
@Stable
class StableRowFocus(
    private val ids: () -> List<String>,
    private val state: LazyListState,
    private val scope: CoroutineScope,
    private val tag: String = "StableRowEntry",
) {
    private var lastFocusedId: String? = null
    private var entering = false
    private var focusGeneration = 0L
    private val requesters = mutableMapOf<String, FocusRequester>()

    internal val trackedRequesterCount: Int
        get() = requesters.size

    fun prune(activeIds: List<String>) {
        if (requesters.isEmpty()) return
        if (activeIds.isEmpty()) {
            requesters.clear()
            return
        }
        val activeSet = activeIds.toHashSet()
        val iterator = requesters.keys.iterator()
        while (iterator.hasNext()) {
            if (iterator.next() !in activeSet) {
                iterator.remove()
            }
        }
    }

    fun groupModifier(): Modifier = Modifier.focusProperties {
        onEnter = entry@{
            // Explicit restore (player/AI/FocusMemory) addresses a card directly; only directional
            // row entry should substitute the remembered child.
            if (requestedFocusDirection != FocusDirection.Down &&
                requestedFocusDirection != FocusDirection.Up
            ) return@entry
            if (requestEntryFocus()) cancelFocusChange()
        }
    }.focusGroup()

    /**
     * Handles an explicit directional boundary before spatial navigation can briefly focus a
     * geometrically nearer card. Restores the remembered stable ID when available; first entry
     * chooses [initialIndex] (the current channel in the live browser).
     */
    fun requestEntryFocus(initialIndex: Int = 0): Boolean {
        val currentIds = ids()
        if (entering || currentIds.isEmpty()) return entering
        val index = currentIds.indexOf(lastFocusedId).takeIf { it >= 0 } ?: initialIndex
        val targetId = currentIds[index]
        val requester = requesterFor(targetId)
        if (runCatching { requester.requestFocus() }.getOrDefault(false)) return true
        entering = true
        val generation = focusGeneration
        scope.launch {
            try {
                state.scrollToItem(index)
                withFrameNanos { }
                requester.requestFocusOnNextFrames(
                    tag = tag,
                    isCurrent = {
                        focusGeneration == generation && ids().getOrNull(index) == targetId
                    },
                )
            } finally {
                entering = false
            }
        }
        return true
    }

    fun requesterFor(id: String): FocusRequester = requesters.getOrPut(id) { FocusRequester() }

    fun onItemFocused(id: String) {
        focusGeneration++
        lastFocusedId = id
    }

    fun itemModifier(id: String): Modifier = Modifier
        .focusRequester(requesterFor(id))
        .onFocusChanged {
            if (it.isFocused) {
                onItemFocused(id)
            }
        }
}

@Composable
fun rememberStableRowFocus(
    ids: List<String>,
    state: LazyListState,
    tag: String = "StableRowEntry",
): StableRowFocus {
    val currentIds = rememberUpdatedState(ids)
    val scope = rememberCoroutineScope()
    val focus = remember(state, scope, tag) {
        StableRowFocus(ids = { currentIds.value }, state = state, scope = scope, tag = tag)
    }
    SideEffect {
        focus.prune(ids)
    }
    return focus
}
