package com.beeregg2001.komorebi.data.repository

import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.model.Channel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ChannelLogoCache @Inject constructor(
    private val liveProvider: LiveProvider,
    private val settingsRepository: SettingsRepository
) {
    private val logoCache = ConcurrentHashMap<String, String>()
    private val inFlightLogoIds = ConcurrentHashMap.newKeySet<String>()
    private val generation = AtomicLong(0L)
    private val _channelLogoUrls = MutableStateFlow<Map<String, String>>(emptyMap())
    val channelLogoUrls: StateFlow<Map<String, String>> = _channelLogoUrls.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        // URL はバックエンド種別ごとに決まるため、切替時に古い URL を引きずらないよう全消しする。
        scope.launch {
            settingsRepository.backendType.distinctUntilChanged().collect {
                clear()
            }
        }
        scope.launch {
            settingsRepository.jellyfinSettings
                .map { listOf(it.enabled, it.url, it.userId, it.accessToken) }
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    clear()
                }
        }
    }

    /** メモリ上のロゴ URL と解決中フラグをすべて破棄する */
    fun clear() {
        generation.incrementAndGet()
        logoCache.clear()
        inFlightLogoIds.clear()
        _channelLogoUrls.value = emptyMap()
    }

    /**
     * Compose の初回フレームから同期で参照するための覗き見。
     * 解決済みなら URL、未解決なら null を返す。`"" -> URL` の2段階再コンポーズ（ちらつき）を避ける。
     */
    fun peek(channelId: String): String? =
        logoCache[channelId]?.takeUnless { it.isBlank() }

    fun peek(channel: Channel): String? =
        peek(channel.id) ?: channel.displayChannelId.takeIf { it.isNotBlank() }?.let(::peek)

    suspend fun prefetchChannelLogoUrls(channels: Collection<Channel>) {
        val requestGeneration = generation.get()
        val backend = settingsRepository.backendType.first()
        val pendingChannels = channels.filter { channel ->
            val candidateIds = channelLogoCandidateIds(channel, backend)
            val preferredId = candidateIds.firstOrNull()
            if (preferredId != null && logoCache.containsKey(preferredId)) {
                return@filter false
            }

            val keys = channel.logoKeys()
            keys.map { inFlightLogoIds.add(it) }.any { it }
        }
        if (pendingChannels.isEmpty()) return

        val resolvedLogoUrls = LinkedHashMap<String, String>()
        try {
            pendingChannels.forEach { channel ->
                if (generation.get() != requestGeneration) return@forEach
                try {
                    val logoUrl = resolveChannelLogoUrl(channel, publish = false)
                    if (generation.get() == requestGeneration && logoUrl.isNotBlank()) {
                        channel.logoKeys().forEach { resolvedLogoUrls[it] = logoUrl }
                        channelLogoCandidateIds(channel, backend)
                            .forEach { resolvedLogoUrls[it] = logoUrl }
                    }
                } finally {
                    channel.logoKeys().forEach { inFlightLogoIds.remove(it) }
                }
            }
            if (generation.get() == requestGeneration) {
                publishLogoUrls(resolvedLogoUrls)
            }
        } finally {
            pendingChannels.forEach { channel ->
                channel.logoKeys().forEach { inFlightLogoIds.remove(it) }
            }
        }
    }

    suspend fun getChannelLogoUrl(channel: Channel): String {
        return resolveChannelLogoUrl(channel, publish = true)
    }

    private suspend fun resolveChannelLogoUrl(channel: Channel, publish: Boolean): String {
        val requestGeneration = generation.get()
        val keys = channel.logoKeys()
        val candidateIds = channelLogoCandidateIds(channel, settingsRepository.backendType.first())
        for (candidateId in candidateIds) {
            val logoUrl = resolveChannelLogoUrl(candidateId, publish)
            if (generation.get() != requestGeneration) return ""
            if (logoUrl.isNotBlank()) {
                rememberLogoUrl(keys + candidateIds, logoUrl, publish)
                return logoUrl
            }
        }
        return ""
    }

    suspend fun getChannelLogoUrl(channelId: String): String {
        return resolveChannelLogoUrl(channelId, publish = true)
    }

    private suspend fun resolveChannelLogoUrl(channelId: String, publish: Boolean): String {
        logoCache[channelId]?.let { return it }
        val requestGeneration = generation.get()
        val logoUrl = liveProvider.getChannelLogoUrl(channelId)
        if (generation.get() != requestGeneration) return ""
        rememberLogoUrl(listOf(channelId), logoUrl, publish)
        return logoUrl
    }

    private fun Channel.logoKeys(): List<String> =
        listOf(id, displayChannelId).filter { it.isNotBlank() }.distinct()

    private fun channelLogoCandidateIds(channel: Channel, backend: String): List<String> {
        val preferId = backend == "MIRAKURUN_ONLY" ||
            channel.isJellyfin ||
            channel.id.startsWith("jellyfin-", ignoreCase = true)
        val primary =
            if (preferId) channel.id else channel.displayChannelId
        val secondary =
            if (preferId) channel.displayChannelId else channel.id
        return listOf(primary, secondary).filter { it.isNotBlank() }.distinct()
    }

    private fun rememberLogoUrl(
        keys: Collection<String>,
        logoUrl: String,
        publish: Boolean
    ) {
        if (logoUrl.isBlank()) return
        val cleanKeys = keys.filter { it.isNotBlank() }.distinct()
        cleanKeys.forEach { logoCache[it] = logoUrl }
        if (publish) {
            publishLogoUrls(cleanKeys.associateWith { logoUrl })
        }
    }

    private fun publishLogoUrls(resolvedLogoUrls: Map<String, String>) {
        if (resolvedLogoUrls.isEmpty()) return
        _channelLogoUrls.update { current ->
            val additions = resolvedLogoUrls.filter { (key, value) -> current[key] != value }
            if (additions.isEmpty()) current else current + additions
        }
    }
}
