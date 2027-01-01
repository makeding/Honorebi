package com.beeregg2001.komorebi.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import moe.huggy.honorebi.data.honolink.HonoLinkInstaller
import javax.inject.Inject

@AndroidEntryPoint
class UpdateInstallReceiver : BroadcastReceiver() {
    @Inject lateinit var updater: AppUpdater
    @Inject lateinit var honoLinkInstaller: HonoLinkInstaller

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            AppUpdater.INSTALL_RESULT_ACTION -> updater.handleInstallResult(intent)
            HonoLinkInstaller.INSTALL_RESULT_ACTION -> honoLinkInstaller.handleInstallResult(intent)
        }
    }
}
