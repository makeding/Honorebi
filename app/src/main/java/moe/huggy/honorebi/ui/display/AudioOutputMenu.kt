package moe.huggy.honorebi.ui.display

import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.beeregg2001.komorebi.R
import moe.huggy.honorebi.media.PlaybackAudioOutput

// Media sinks only: phone calls, recording loopbacks and Bluetooth SCO are not playback routes.
private fun AudioManager.mediaOutputs() = getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter {
    when (it.type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY, AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC,
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLE_BROADCAST,
        AudioDeviceInfo.TYPE_HEARING_AID, AudioDeviceInfo.TYPE_DOCK,
        AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL -> true
        else -> false
    }
}

@Composable
private fun deviceName(device: AudioDeviceInfo?): String = when (device?.type) {
    null -> stringResource(R.string.output_audio_default)
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> stringResource(R.string.output_audio_phone)
    AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC ->
        stringResource(R.string.output_audio_display)
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET ->
        stringResource(R.string.output_audio_wired)
    else -> device.productName.toString()
}

@Composable
internal fun rememberMediaOutputs(output: PlaybackAudioOutput): List<AudioDeviceInfo> {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(AudioManager::class.java) }
    var devices by remember(manager) { mutableStateOf(manager.mediaOutputs()) }
    DisposableEffect(manager, output) {
        fun refresh() {
            devices = manager.mediaOutputs()
            val preferred = output.preferred ?: return
            if (devices.none { it.id == preferred.id }) output.preferred = null
        }
        val callback = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
        }
        manager.registerAudioDeviceCallback(callback, null)
        refresh()
        onDispose { manager.unregisterAudioDeviceCallback(callback) }
    }
    return devices
}

@Composable
internal fun AudioOutputMenu(
    output: PlaybackAudioOutput,
    devices: List<AudioDeviceInfo>,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
) {
    val title = stringResource(R.string.output_audio)
    IconButton(onClick = { onExpandedChange(true) }) {
        Icon(Icons.Default.VolumeUp, contentDescription = title)
    }
    if (expanded) {
        AlertDialog(
            onDismissRequest = { onExpandedChange(false) },
            title = { Text(title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                    for (device in listOf(null) + devices) {
                        val selected = output.preferred?.id == device?.id
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 52.dp)
                                .selectable(selected, role = Role.RadioButton) {
                                    output.preferred = device
                                    onExpandedChange(false)
                                },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RadioButton(selected, onClick = null)
                            Text(deviceName(device))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { onExpandedChange(false) }) { Text(stringResource(R.string.components_cancel)) }
            },
        )
    }
}
