package com.beeregg2001.komorebi.data.previewchannels

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PreviewChannelPolicyTest {

    @Test
    fun `publishes only for supported backend with unlocked pinless profile`() {
        assertTrue(
            shouldPublishPreviewChannels(
                backendType = "KONOMITV",
                isProfileGateLocked = false,
                activeProfileHasPin = false,
            ),
        )
        assertFalse(
            shouldPublishPreviewChannels(
                backendType = "KONOMITV",
                isProfileGateLocked = true,
                activeProfileHasPin = false,
            ),
        )
        assertFalse(
            shouldPublishPreviewChannels(
                backendType = "KONOMITV",
                isProfileGateLocked = false,
                activeProfileHasPin = true,
            ),
        )
        assertFalse(
            shouldPublishPreviewChannels(
                backendType = "TIF",
                isProfileGateLocked = false,
                activeProfileHasPin = false,
            ),
        )
        assertFalse(
            shouldPublishPreviewChannels(
                backendType = "",
                isProfileGateLocked = false,
                activeProfileHasPin = false,
            ),
        )
    }
}
