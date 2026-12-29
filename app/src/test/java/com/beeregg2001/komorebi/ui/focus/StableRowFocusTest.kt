package com.beeregg2001.komorebi.ui.focus

import androidx.compose.foundation.lazy.LazyListState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

class StableRowFocusTest {

    @Test
    fun prune_removesStaleIdsAndRetainsActiveRequesters() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val rowFocus = StableRowFocus(
                ids = { listOf("a", "b") },
                state = LazyListState(),
                scope = scope,
            )
            val reqA = rowFocus.requesterFor("a")
            val reqB = rowFocus.requesterFor("b")
            val reqC = rowFocus.requesterFor("c")
            assertEquals(3, rowFocus.trackedRequesterCount)

            rowFocus.prune(listOf("a", "b"))
            assertEquals(2, rowFocus.trackedRequesterCount)
            assertSame(reqA, rowFocus.requesterFor("a"))
            assertSame(reqB, rowFocus.requesterFor("b"))
            assertNotSame(reqC, rowFocus.requesterFor("c"))

            rowFocus.prune(emptyList())
            assertEquals(0, rowFocus.trackedRequesterCount)
        } finally {
            scope.cancel()
        }
    }
}
