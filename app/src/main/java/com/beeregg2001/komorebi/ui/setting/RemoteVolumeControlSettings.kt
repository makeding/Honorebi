package com.beeregg2001.komorebi.ui.setting

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.remote.RemoteVolumeControlMode
import com.beeregg2001.komorebi.data.resolveSettingsRepository
import kotlinx.coroutines.launch

@Composable
fun RemoteVolumeControlSettings(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val repository = remember(context) { resolveSettingsRepository(context) }
    val mode by repository.remoteVolumeControlMode.collectAsStateWithLifecycle(initialValue = RemoteVolumeControlMode.DIRECT)
    val scope = rememberCoroutineScope()
    SettingItem(
        title = stringResource(R.string.setting_remote_volume_control_title),
        value = stringResource(mode.labelRes),
        icon = Icons.AutoMirrored.Filled.VolumeUp,
        modifier = modifier,
        onClick = {
            scope.launch {
                val next = RemoteVolumeControlMode.entries[(mode.ordinal + 1) % RemoteVolumeControlMode.entries.size]
                repository.saveString(SettingsRepository.REMOTE_VOLUME_CONTROL_MODE, next.name)
            }
        },
    )
    SettingSectionNote(
        when (mode) {
            RemoteVolumeControlMode.VOLUME_KEYS -> stringResource(R.string.setting_remote_volume_note_keys)
            RemoteVolumeControlMode.DIRECT -> stringResource(R.string.setting_remote_volume_note_direct)
        }
    )
}
