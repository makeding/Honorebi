package com.beeregg2001.komorebi.ui.main

import com.beeregg2001.komorebi.util.UpdateState

internal fun shouldDismissAutomaticUpdateForRemotePlayback(
    updateState: UpdateState,
    remotePlaybackActive: Boolean,
): Boolean = remotePlaybackActive && updateState is UpdateState.UpdateAvailable && !updateState.userInitiated
