package com.beeregg2001.komorebi.data.watchnext

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchNextPrivacyPolicyTest {

    @Test
    fun shouldPublishWatchNext_allowsUnlockedNoPinEnabledNonTifBackend() {
        assertTrue(
            shouldPublishWatchNext(
                watchNextEnabled = true,
                backendType = "KONOMITV",
                isProfileGateLocked = false,
                activeProfileHasPin = false,
            ),
        )
        assertTrue(
            shouldPublishWatchNext(
                watchNextEnabled = true,
                backendType = "EDCB",
                isProfileGateLocked = false,
                activeProfileHasPin = false,
            ),
        )
        assertTrue(
            shouldPublishWatchNext(
                watchNextEnabled = true,
                backendType = "MIRAKURUN_ONLY",
                isProfileGateLocked = false,
                activeProfileHasPin = false,
            ),
        )
    }

    @Test
    fun shouldPublishWatchNext_blocksWhenGateLockedOrPinEnabled() {
        assertFalse(
            shouldPublishWatchNext(
                watchNextEnabled = true,
                backendType = "KONOMITV",
                isProfileGateLocked = true,
                activeProfileHasPin = false,
            ),
        )
        assertFalse(
            shouldPublishWatchNext(
                watchNextEnabled = true,
                backendType = "KONOMITV",
                isProfileGateLocked = false,
                activeProfileHasPin = true,
            ),
        )
        assertFalse(
            shouldPublishWatchNext(
                watchNextEnabled = true,
                backendType = "KONOMITV",
                isProfileGateLocked = true,
                activeProfileHasPin = true,
            ),
        )
    }

    @Test
    fun shouldPublishWatchNext_blocksWhenDisabledOrTifOrBlankBackend() {
        assertFalse(
            shouldPublishWatchNext(
                watchNextEnabled = false,
                backendType = "KONOMITV",
                isProfileGateLocked = false,
                activeProfileHasPin = false,
            ),
        )
        assertFalse(
            shouldPublishWatchNext(
                watchNextEnabled = true,
                backendType = "TIF",
                isProfileGateLocked = false,
                activeProfileHasPin = false,
            ),
        )
        assertFalse(
            shouldPublishWatchNext(
                watchNextEnabled = true,
                backendType = "",
                isProfileGateLocked = false,
                activeProfileHasPin = false,
            ),
        )
    }
}
