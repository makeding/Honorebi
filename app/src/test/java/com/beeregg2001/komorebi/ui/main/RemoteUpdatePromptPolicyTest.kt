package com.beeregg2001.komorebi.ui.main

import com.beeregg2001.komorebi.util.UpdateState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteUpdatePromptPolicyTest {
    @Test fun automaticUpdateIsDismissedOnlyForRemotePlayback() {
        val available = UpdateState.UpdateAvailable("1", "notes", "url")
        assertTrue(shouldDismissAutomaticUpdateForRemotePlayback(available, true))
        assertFalse(shouldDismissAutomaticUpdateForRemotePlayback(available, false))
        assertFalse(shouldDismissAutomaticUpdateForRemotePlayback(available.copy(userInitiated = true), true))
        assertFalse(shouldDismissAutomaticUpdateForRemotePlayback(UpdateState.Checking, true))
        assertFalse(shouldDismissAutomaticUpdateForRemotePlayback(UpdateState.Downloading(10), true))
        assertFalse(shouldDismissAutomaticUpdateForRemotePlayback(UpdateState.Installing, true))
        assertFalse(shouldDismissAutomaticUpdateForRemotePlayback(UpdateState.Error("failed"), true))
    }
}
