package com.beeregg2001.komorebi.data.account

import com.beeregg2001.komorebi.data.ConnectionSourcePolicy

data class AccountRecoverySummary(
    val userName: String? = null,
    val connectionLabels: List<String> = emptyList(),
    val profileCount: Int = 0,
) {
    val hasRecoverableData: Boolean
        get() = !userName.isNullOrBlank() || connectionLabels.isNotEmpty() || profileCount > 0
}

internal fun shouldPromptAccountRecovery(
    hasConfiguredSettingsInStore: Boolean,
    record: KomorebiAccount.Record?,
): Boolean {
    if (hasConfiguredSettingsInStore || record == null) return false
    return record.settings.isNotEmpty() ||
        record.session != null ||
        (record.profiles?.profiles?.isNotEmpty() == true)
}

internal fun summarizeRecoverableAccount(record: KomorebiAccount.Record?): AccountRecoverySummary {
    if (record == null) return AccountRecoverySummary()
    val profileCount = record.profiles?.profiles?.size ?: 0
    val userName = record.session?.userName?.takeIf { it.isNotBlank() }
        ?: record.profiles?.activeOrDefault()?.honomiAccount?.session?.userName?.takeIf { it.isNotBlank() }
        ?: record.profiles?.ownerProfile()?.name?.takeIf { it.isNotBlank() }
    val baseLabels = buildRecoverableConnectionLabels(record.settings)
    val labels = if (profileCount > 1) {
        baseLabels + "プロフィール ${profileCount} 件"
    } else {
        baseLabels
    }
    return AccountRecoverySummary(
        userName = userName,
        connectionLabels = labels,
        profileCount = profileCount,
    )
}

internal fun buildRecoverableConnectionLabels(settings: Map<String, String>): List<String> {
    if (settings.isEmpty()) return emptyList()
    val labels = mutableListOf<String>()
    if (settings["backend_type"] == "TIF") {
        labels += "本体のテレビ入力 (TIF)"
    }
    val konomiIp = settings["konomi_ip"]?.trim().orEmpty()
    if (konomiIp.isNotEmpty() && konomiIp != ConnectionSourcePolicy.KONOMI_PLACEHOLDER) {
        val port = settings["konomi_port"]?.trim()?.ifEmpty { null } ?: "7000"
        labels += "KonomiTV ($konomiIp:$port)"
    }
    val edcbIp = settings["edcb_ip"]?.trim().orEmpty()
    if (edcbIp.isNotEmpty()) {
        val port = settings["edcb_port"]?.trim()?.ifEmpty { null } ?: "4510"
        labels += "EDCB ($edcbIp:$port)"
    }
    val mirakurunIp = settings["mirakurun_ip"]?.trim().orEmpty()
    if (mirakurunIp.isNotEmpty()) {
        val port = settings["mirakurun_port"]?.trim()?.ifEmpty { null } ?: "40772"
        labels += "Mirakurun ($mirakurunIp:$port)"
    }
    val epgStationIp = settings["epgstation_ip"]?.trim().orEmpty()
    if (epgStationIp.isNotEmpty()) {
        val port = settings["epgstation_port"]?.trim()?.ifEmpty { null } ?: "8888"
        labels += "EPGStation ($epgStationIp:$port)"
    }
    val smbRaw = settings["smb_server_list"]?.trim().orEmpty()
    if (smbRaw.isNotEmpty() && smbRaw != "[]") {
        labels += "SMB サーバー設定"
    }
    settings["jellyfin_url"]?.trim()?.takeIf { it.isNotEmpty() }?.let { labels += "Jellyfin ($it)" }
    return labels
}
