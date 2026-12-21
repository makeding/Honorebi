package com.beeregg2001.komorebi.data
import com.beeregg2001.komorebi.R

import com.beeregg2001.komorebi.util.SharedGson
import com.google.gson.reflect.TypeToken

enum class HomeQuickShortcut(
    val titleRes: Int,
    val descriptionRes: Int,
    val supportsTif: Boolean = true,
    val requiresAppsTab: Boolean = false,
    val requiresInputSource: Boolean = false,
) {
    LIVE(
        titleRes = R.string.shortcut_live_title,
        descriptionRes = R.string.shortcut_live_description,
    ),
    CHANNEL(titleRes = R.string.shortcut_channel_title, descriptionRes = R.string.shortcut_channel_description),
    ON_AIR(
        titleRes = R.string.shortcut_on_air_title,
        descriptionRes = R.string.shortcut_on_air_description,
        supportsTif = false,
    ),
    RECORDINGS(
        titleRes = R.string.shortcut_recordings_title,
        descriptionRes = R.string.shortcut_recordings_description,
        supportsTif = false,
    ),
    EPG(
        titleRes = R.string.shortcut_epg_title,
        descriptionRes = R.string.shortcut_epg_description,
    ),
    RESERVE(
        titleRes = R.string.shortcut_reserve_title,
        descriptionRes = R.string.shortcut_reserve_description,
        supportsTif = false,
    ),
    SERIES(
        titleRes = R.string.shortcut_series_title,
        descriptionRes = R.string.shortcut_series_description,
        supportsTif = false,
    ),
    VIDEO(
        titleRes = R.string.shortcut_video_title,
        descriptionRes = R.string.shortcut_video_description,
    ),
    SMB_LIBRARY(
        titleRes = R.string.shortcut_smb_library_title,
        descriptionRes = R.string.shortcut_smb_library_description,
    ),
    JELLYFIN_LIBRARY(
        titleRes = R.string.shortcut_jellyfin_library_title,
        descriptionRes = R.string.shortcut_jellyfin_library_description,
    ),
    APPS(
        titleRes = R.string.shortcut_apps_title,
        descriptionRes = R.string.shortcut_apps_description,
        requiresAppsTab = true,
    ),
    TV_INPUTS(
        titleRes = R.string.shortcut_tv_inputs_title,
        descriptionRes = R.string.shortcut_tv_inputs_description,
        requiresInputSource = true,
    ),
    NOTIFICATIONS(
        titleRes = R.string.shortcut_notifications_title,
        descriptionRes = R.string.shortcut_notifications_description,
    ),
    SCREENSAVER(
        titleRes = R.string.shortcut_screensaver_title,
        descriptionRes = R.string.shortcut_screensaver_description,
    ),
    SETTINGS(
        titleRes = R.string.shortcut_settings_title,
        descriptionRes = R.string.shortcut_settings_description,
    );

    fun isAvailable(
        isTif: Boolean,
        hideAppsTab: Boolean,
        showInputSource: Boolean,
    ): Boolean {
        if (isTif && !supportsTif) return false
        if (requiresAppsTab && hideAppsTab) return false
        if (requiresInputSource && !showInputSource) return false
        return true
    }

    companion object {
        fun fromKey(key: String?): HomeQuickShortcut? =
            if (key.isNullOrBlank() || key == "NONE") null
            else entries.firstOrNull { it.name == key }
    }
}

object HomeQuickShortcuts {
    const val SLOT_COUNT = 4
    private const val EMPTY_TOKEN = ""
    private val STRING_LIST_TYPE = object : TypeToken<List<String>>() {}.type

    fun defaultSlots(isTif: Boolean = false): List<HomeQuickShortcut?> =
        if (isTif) {
            listOf(
                HomeQuickShortcut.LIVE,
                HomeQuickShortcut.EPG,
                HomeQuickShortcut.VIDEO,
                null,
            )
        } else {
            listOf(
                HomeQuickShortcut.LIVE,
                HomeQuickShortcut.ON_AIR,
                HomeQuickShortcut.RECORDINGS,
                null,
            )
        }

    fun availableShortcuts(
        isTif: Boolean,
        hideAppsTab: Boolean,
        showInputSource: Boolean,
    ): List<HomeQuickShortcut> = HomeQuickShortcut.entries.filter {
        it.isAvailable(
            isTif = isTif,
            hideAppsTab = hideAppsTab,
            showInputSource = showInputSource,
        )
    }

    fun parseRawSlots(rawJson: String?, isTif: Boolean = false): List<HomeQuickShortcut?> {
        if (rawJson.isNullOrBlank()) return defaultSlots(isTif)
        val parsed = runCatching {
            SharedGson.instance.fromJson<List<String?>>(rawJson, STRING_LIST_TYPE)
        }.getOrNull() ?: return defaultSlots(isTif)
        if (parsed.size != SLOT_COUNT) return defaultSlots(isTif)

        val defaults = defaultSlots(isTif)
        return List(SLOT_COUNT) { index ->
            val token = parsed[index]?.trim()
            if (token == null || token == EMPTY_TOKEN || token == "NONE") {
                null
            } else {
                if (token.startsWith("CHANNEL:")) HomeQuickShortcut.CHANNEL else HomeQuickShortcut.fromKey(token) ?: defaults[index]
            }
        }
    }

    fun resolveSlots(
        rawJson: String?,
        isTif: Boolean,
        hideAppsTab: Boolean,
        showInputSource: Boolean,
    ): List<HomeQuickShortcut?> = parseRawSlots(rawJson, isTif).map { shortcut ->
        shortcut?.takeIf {
            it.isAvailable(
                isTif = isTif,
                hideAppsTab = hideAppsTab,
                showInputSource = showInputSource,
            )
        }
    }

    fun updateSlot(
        slots: List<HomeQuickShortcut?>,
        slotIndex: Int,
        shortcut: HomeQuickShortcut?,
    ): List<HomeQuickShortcut?> {
        val normalized = List(SLOT_COUNT) { index -> slots.getOrNull(index) }
        if (slotIndex !in 0 until SLOT_COUNT) return normalized
        return normalized.mapIndexed { index, existing ->
            if (index == slotIndex) shortcut else existing
        }
    }

    fun serializeSlots(slots: List<HomeQuickShortcut?>): String {
        val tokens = List(SLOT_COUNT) { index ->
            slots.getOrNull(index)?.name ?: EMPTY_TOKEN
        }
        return SharedGson.instance.toJson(tokens)
    }

    fun channelIds(rawJson: String?): List<String?> {
        val tokens = runCatching { SharedGson.instance.fromJson<List<String?>>(rawJson, STRING_LIST_TYPE) }.getOrNull()
        return List(SLOT_COUNT) { tokens?.getOrNull(it)?.takeIf { token -> token.startsWith("CHANNEL:") }?.removePrefix("CHANNEL:") }
    }

    fun updateRawSlot(rawJson: String?, slotIndex: Int, shortcut: HomeQuickShortcut?, channelId: String?, isTif: Boolean): String {
        val slots = parseRawSlots(rawJson, isTif)
        val ids = channelIds(rawJson)
        return SharedGson.instance.toJson(List(SLOT_COUNT) { index ->
            if (index == slotIndex) {
                if (shortcut == HomeQuickShortcut.CHANNEL) "CHANNEL:$channelId" else shortcut?.name ?: EMPTY_TOKEN
            } else if (slots[index] == HomeQuickShortcut.CHANNEL) "CHANNEL:${ids[index]}" else slots[index]?.name ?: EMPTY_TOKEN
        })
    }
}
