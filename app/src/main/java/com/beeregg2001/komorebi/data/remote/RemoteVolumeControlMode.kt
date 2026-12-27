package com.beeregg2001.komorebi.data.remote

import androidx.annotation.StringRes
import com.beeregg2001.komorebi.R

enum class RemoteVolumeControlMode(@StringRes val labelRes: Int) {
    /** 音量キー (+/-) による段階調整。HDMI-CEC 機器と併用しても音量が破綻しにくい。 */
    VOLUME_KEYS(R.string.setting_remote_volume_mode_keys),

    /** システム音量の直接指定 (0〜100%)。対応環境ではスライダーで即座に目標音量へ移動できる。 */
    DIRECT(R.string.setting_remote_volume_mode_direct),
    ;

    fun toRemoteValue(): String = when (this) {
        VOLUME_KEYS -> "VolumeKeys"
        DIRECT -> "Direct"
    }

    companion object {
        fun fromPreference(value: String?): RemoteVolumeControlMode = when (value) {
            DIRECT.name -> DIRECT
            VOLUME_KEYS.name -> VOLUME_KEYS
            else -> VOLUME_KEYS
        }
    }
}
