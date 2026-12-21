package com.beeregg2001.komorebi.ui.home.components

import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinVodItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JellyfinCardStatusBadgeTest {
    @Test fun watchedBadgeIsHiddenInContinueWatchingButRemainsElsewhere() {
        val item = JellyfinVodItem(id = "episode", name = "Episode", type = "Episode", played = true)
        assertNull(jellyfinCardStatusBadge(item, showWatchedBadge = false))
        assertEquals(JellyfinCardBadge.Watched, jellyfinCardStatusBadge(item, showWatchedBadge = true))
    }
}
