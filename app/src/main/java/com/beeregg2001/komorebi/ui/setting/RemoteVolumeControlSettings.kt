package com.beeregg2001.komorebi.ui.setting

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.remote.RemoteVolumeControlMode

@Composable
fun RemoteVolumeControlSettings(mode: RemoteVolumeControlMode, onChange: (RemoteVolumeControlMode) -> Unit, modifier: Modifier = Modifier) {
    SettingItem(
        title = stringResource(R.string.setting_remote_volume_control_title),
        value = stringResource(mode.labelRes),
        icon = Icons.AutoMirrored.Filled.VolumeUp,
        modifier = modifier,
        onClick = {
            val modes = RemoteVolumeControlMode.entries
            onChange(modes[(mode.ordinal + 1) % modes.size])
        },
    )
    SettingSectionNote(
        when (mode) {
            RemoteVolumeControlMode.VOLUME_KEYS -> stringResource(R.string.setting_remote_volume_note_keys)
            RemoteVolumeControlMode.DIRECT -> stringResource(R.string.setting_remote_volume_note_direct)
        }
    )
}
