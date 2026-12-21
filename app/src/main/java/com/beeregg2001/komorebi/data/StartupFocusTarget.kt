package com.beeregg2001.komorebi.data

import androidx.annotation.StringRes
import com.beeregg2001.komorebi.R

enum class StartupFocusTarget(@StringRes val labelRes: Int) {
    SIDEBAR(R.string.setting_startup_focus_sidebar),
    CONTENT(R.string.setting_startup_focus_content);

    companion object {
        fun fromPreference(value: String?): StartupFocusTarget =
            entries.firstOrNull { it.name == value } ?: SIDEBAR
    }
}
