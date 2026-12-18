package com.beeregg2001.komorebi.data

import com.beeregg2001.komorebi.util.SharedGson
import com.google.gson.reflect.TypeToken

enum class HomeQuickShortcut(
    val title: String,
    val description: String,
    val supportsTif: Boolean = true,
    val requiresAppsTab: Boolean = false,
    val requiresInputSource: Boolean = false,
) {
    LIVE(
        title = "ライブ",
        description = "ライブ視聴タブを開く",
    ),
    CHANNEL(title = "チャンネル", description = "チャンネルを直接開く"),
    ON_AIR(
        title = "放送中",
        description = "現在放送中の番組一覧",
        supportsTif = false,
    ),
    RECORDINGS(
        title = "録画リスト",
        description = "録画済み番組の一覧",
        supportsTif = false,
    ),
    EPG(
        title = "番組表",
        description = "テレビ番組表を開く",
    ),
    RESERVE(
        title = "録画予約",
        description = "録画予約・自動予約を確認",
        supportsTif = false,
    ),
    SERIES(
        title = "シリーズ",
        description = "録画番組のシリーズ一覧",
        supportsTif = false,
    ),
    VIDEO(
        title = "ビデオ",
        description = "ビデオタブを開く",
    ),
    SMB_LIBRARY(
        title = "ファイル",
        description = "SMB 共有フォルダを開く",
    ),
    JELLYFIN_LIBRARY(
        title = "Jellyfin",
        description = "Jellyfin ビデオライブラリを開く",
    ),
    APPS(
        title = "アプリ",
        description = "アプリランチャーを開く",
        requiresAppsTab = true,
    ),
    TV_INPUTS(
        title = "入力切替",
        description = "HDMI・外部入力へ切り替える",
        requiresInputSource = true,
    ),
    NOTIFICATIONS(
        title = "通知センター",
        description = "メディア・通知ドロワーを開く",
    ),
    SCREENSAVER(
        title = "スクリーンセーバー",
        description = "スクリーンセーバーを起動",
    ),
    SETTINGS(
        title = "設定",
        description = "Komorebi の設定を開く",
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
