package com.beeregg2001.komorebi.ui.setting

import com.beeregg2001.komorebi.R
import androidx.compose.ui.res.stringResource
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.beeregg2001.komorebi.data.remote.CastAccessMode

@Composable
fun CastAccessSettings(mode: CastAccessMode, onChange: (CastAccessMode) -> Unit, modifier: Modifier = Modifier) {
    SettingItem(
        title = stringResource(R.string.setting_text_b719364c4aee),
        value = mode.label,
        icon = Icons.Default.SettingsRemote,
        modifier = modifier,
        onClick = {
            val modes = CastAccessMode.entries
            onChange(modes[(mode.ordinal + 1) % modes.size])
        },
    )
}
