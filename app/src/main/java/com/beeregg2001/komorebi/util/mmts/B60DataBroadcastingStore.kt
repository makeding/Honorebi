package com.beeregg2001.komorebi.util.mmts

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

data class B60ApplicationStatus(
    val generation: Long = 0,
    val channelId: String? = null,
    val contextId: Long? = null,
    val application: B60ApplicationInformation? = null,
    val declaredEntryPath: String? = null,
    val transportUrls: List<String> = emptyList(),
    val entryPath: String? = null,
    val collectionState: Int = APPLICATION_STATE_DISCOVERED,
    val resourceCount: Long = 0,
    val declaredEntryReady: Boolean = false,
    val entryReady: Boolean = false,
    val lctBackgroundColorRgb: Int? = null,
    val broadcastClock: B60BroadcastClock? = null,
    val presentEvent: B60EventInfo? = null,
    val followingEvent: B60EventInfo? = null,
    val streamEvents: List<B60StreamEvent> = emptyList(),
    val captionComponentTags: List<Int> = emptyList()
) {
    companion object {
        const val APPLICATION_STATE_DISCOVERED = 0
    }
}

data class B60ApplicationInformation(
    val applicationType: Int,
    val organizationId: Int,
    val applicationId: Long,
    val controlCode: Int,
    val autostartPriority: Int
)

data class B60BroadcastClock(
    val mediaTimeValue: Long,
    val mediaTimeTimescale: Long,
    val broadcastTimeValue: Long,
    val broadcastTimeTimescale: Long,
    val inputOffset: Long,
    val discontinuity: Boolean
)

data class B60EventInfo(
    val contextId: Long,
    val tableId: Int,
    val currentNext: Boolean,
    val sectionNumber: Int,
    val serviceId: Int,
    val tlvStreamId: Int,
    val originalNetworkId: Int,
    val eventId: Int,
    val startTimeUnixMilliseconds: Long?,
    val durationSeconds: Long?,
    val runningStatus: Int,
    val freeCaMode: Boolean,
    val language: String,
    val title: String,
    val description: String
)

data class B60StreamEvent(
    val contextId: Long,
    val eventMessageTag: Int,
    val messageGroupId: Int,
    val messageId: Int,
    val messageVersion: Int,
    val privateData: String
)

data class B60ApplicationResource(
    val contextId: Long,
    val path: String,
    val contentType: String,
    val data: ByteArray,
    val version: Int
)

data class B60ResourceChange(
    val generation: Long,
    val path: String,
    val updated: Boolean
)

data class B60CaptionPacket(
    val generation: Long,
    val componentTag: Int,
    val dataType: String,
    val tmd: String,
    val data: String
)

interface B60DataBroadcastingCallback {
    fun onBroadcastClock(clock: B60BroadcastClock) = Unit
    fun onEventInfo(event: B60EventInfo) = Unit
    fun onStreamEvent(event: B60StreamEvent) = Unit
    fun onLayoutConfiguration(contextId: Long, backgroundColorRgb: Int?) = Unit
    fun onApplicationState(
        contextId: Long,
        applicationType: Int,
        organizationId: Int,
        applicationId: Long,
        controlCode: Int,
        applicationPriority: Int,
        entryPath: String,
        transportUrls: List<String>,
        collectionState: Int,
        resourceCount: Long,
        entryReady: Boolean
    ) = Unit

    fun onApplicationResource(resource: B60ApplicationResource) = Unit
    fun onApplicationResourcesReset() = Unit
    fun onCaptionTrack(componentTag: Int) = Unit
    fun onCaptionPacket(
        componentTag: Int,
        timingMode: Int,
        data: ByteArray,
        resources: List<B62SubtitleResource>
    ) = Unit
}

/**
 * Extractor スレッドと WebView の request thread の間で B60 carousel を受け渡す。
 * WebView が少し先にファイルを要求した場合は、同じ session の到着を短時間待てる。
 */
class B60DataBroadcastingStore : B60DataBroadcastingCallback {
    private data class ResourceKey(val contextId: Long, val path: String)

    private val monitor = Object()
    private val generationCounter = AtomicLong(0)
    private val resources = linkedMapOf<ResourceKey, B60ApplicationResource>()
    private var layoutContextId: Long? = null

    private val _status = MutableStateFlow(B60ApplicationStatus())
    val status: StateFlow<B60ApplicationStatus> = _status.asStateFlow()

    private val _resourceChanges = MutableSharedFlow<B60ResourceChange>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val resourceChanges: SharedFlow<B60ResourceChange> = _resourceChanges.asSharedFlow()

    private val _captionPackets = MutableSharedFlow<B60CaptionPacket>(
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val captionPackets: SharedFlow<B60CaptionPacket> = _captionPackets.asSharedFlow()

    fun beginSession(channelId: String) {
        synchronized(monitor) {
            resources.clear()
            layoutContextId = null
            _status.value = B60ApplicationStatus(
                generation = generationCounter.incrementAndGet(),
                channelId = channelId
            )
            monitor.notifyAll()
        }
    }

    override fun onBroadcastClock(clock: B60BroadcastClock) {
        _status.value = _status.value.copy(broadcastClock = clock)
    }

    override fun onEventInfo(event: B60EventInfo) {
        if (event.tableId != 0x8b || !event.currentNext) return
        _status.value = when (event.sectionNumber) {
            0 -> _status.value.copy(presentEvent = event)
            1 -> _status.value.copy(followingEvent = event)
            else -> _status.value
        }
    }

    // 同じ版の即時 EMT は一度だけ届く。d ボタンから後で起動した WebView にも最新値を渡す。
    override fun onStreamEvent(event: B60StreamEvent) {
        synchronized(monitor) {
            val current = _status.value
            val retained = current.streamEvents.filterNot {
                it.contextId == event.contextId && it.eventMessageTag == event.eventMessageTag &&
                    it.messageGroupId == event.messageGroupId && it.messageId == event.messageId
            }
            _status.value = current.copy(streamEvents = retained + event)
        }
    }

    override fun onLayoutConfiguration(contextId: Long, backgroundColorRgb: Int?) {
        synchronized(monitor) {
            val current = _status.value
            if (current.contextId != null && current.contextId != contextId) return
            layoutContextId = contextId
            _status.value = current.copy(lctBackgroundColorRgb = backgroundColorRgb)
        }
    }

    override fun onApplicationState(
        contextId: Long,
        applicationType: Int,
        organizationId: Int,
        applicationId: Long,
        controlCode: Int,
        applicationPriority: Int,
        entryPath: String,
        transportUrls: List<String>,
        collectionState: Int,
        resourceCount: Long,
        entryReady: Boolean
    ) {
        val declaredEntryPath = entryPath.normalizeBroadcastPath().takeIf { it.isNotBlank() }
        val normalizedTransportUrls = transportUrls.mapNotNull {
            it.normalizeBroadcastPath().takeIf(String::isNotBlank)
        }
        synchronized(monitor) {
            val resolvedEntryPath = if (entryReady && declaredEntryPath != null) {
                resolveEntryPathLocked(contextId, declaredEntryPath, normalizedTransportUrls)
            } else {
                null
            }
            _status.value = _status.value.copy(
                contextId = contextId,
                application = B60ApplicationInformation(
                    applicationType = applicationType,
                    organizationId = organizationId,
                    applicationId = applicationId,
                    controlCode = controlCode,
                    autostartPriority = applicationPriority
                ),
                declaredEntryPath = declaredEntryPath,
                transportUrls = normalizedTransportUrls,
                entryPath = resolvedEntryPath,
                collectionState = collectionState,
                resourceCount = resourceCount,
                declaredEntryReady = entryReady,
                entryReady = resolvedEntryPath != null,
                lctBackgroundColorRgb = _status.value.lctBackgroundColorRgb
                    .takeIf { layoutContextId == contextId }
            )
            monitor.notifyAll()
        }
    }

    override fun onApplicationResource(resource: B60ApplicationResource) {
        val normalized = resource.copy(path = resource.path.normalizeBroadcastPath())
        if (normalized.path.isBlank()) return
        val status = _status.value
        val key = ResourceKey(normalized.contextId, normalized.path)
        val updated: Boolean
        synchronized(monitor) {
            val previous = resources.put(key, normalized)
            updated = previous != null && (
                previous.version != normalized.version ||
                    !previous.data.contentEquals(normalized.data)
                )
            refreshResolvedEntryLocked(normalized.contextId)
            monitor.notifyAll()
        }
        if (updated) {
            _resourceChanges.tryEmit(
                B60ResourceChange(
                    generation = status.generation,
                    path = normalized.path,
                    updated = true
                )
            )
        }
    }

    override fun onApplicationResourcesReset() {
        val current = _status.value
        synchronized(monitor) {
            resources.clear()
            layoutContextId = null
            _status.value = B60ApplicationStatus(
                generation = generationCounter.incrementAndGet(),
                channelId = current.channelId,
                captionComponentTags = current.captionComponentTags
            )
            monitor.notifyAll()
        }
    }

    override fun onCaptionTrack(componentTag: Int) {
        if (componentTag < 0 || componentTag > 0xffff) return
        val normalizedTag = componentTag and 0xff
        synchronized(monitor) {
            val current = _status.value
            if (normalizedTag in current.captionComponentTags) return
            _status.value = current.copy(
                captionComponentTags = current.captionComponentTags + normalizedTag
            )
        }
    }

    override fun onCaptionPacket(
        componentTag: Int,
        timingMode: Int,
        data: ByteArray,
        resources: List<B62SubtitleResource>
    ) {
        if (componentTag < 0 || componentTag > 0xffff) return
        val normalizedTag = componentTag and 0xff
        val generation = _status.value.generation
        val tmd = (timingMode and 0x0f).toString(2).padStart(4, '0')
        _captionPackets.tryEmit(
            B60CaptionPacket(
                generation = generation,
                componentTag = normalizedTag,
                dataType = "0000",
                tmd = tmd,
                data = data.toString(Charsets.UTF_8)
            )
        )
        for (resource in resources) {
            val dataType = resource.dataType
            if (dataType !in 0..0x0f) continue
            val payload = if (dataType == 6) {
                resource.data.toString(Charsets.UTF_8)
            } else {
                String(resource.data, Charsets.ISO_8859_1)
            }
            _captionPackets.tryEmit(
                B60CaptionPacket(
                    generation = generation,
                    componentTag = normalizedTag,
                    dataType = (dataType and 0x0f).toString(2).padStart(4, '0'),
                    tmd = tmd,
                    data = payload
                )
            )
        }
    }

    fun waitForResource(path: String, timeoutMillis: Long = 30_000L): B60ApplicationResource? {
        val requestedPath = path.normalizeBroadcastPath()
        if (requestedPath.isBlank()) return null
        val expectedGeneration = _status.value.generation
        val deadline = System.currentTimeMillis() + timeoutMillis.coerceAtLeast(0L)
        synchronized(monitor) {
            while (true) {
                if (path.endsWith('/')) {
                    // ディレクトリの蓄積要求は同じサービスの配下のファイルが届いた時点で成立する。
                    val contextId = _status.value.contextId
                    resources.entries.firstOrNull { (key, _) ->
                        key.contextId == contextId && key.path.startsWith("$requestedPath/")
                    }?.let { return it.value }
                } else {
                    findResourceLocked(requestedPath)?.let { return it }
                }
                if (_status.value.generation != expectedGeneration) return null
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0L) return null
                monitor.wait(remaining)
            }
        }
    }

    private fun findResourceLocked(path: String): B60ApplicationResource? {
        val contextId = _status.value.contextId ?: return null
        resources[ResourceKey(contextId, path)]?.let { return it }

        val basename = path.substringAfterLast('/')
        if (basename.isBlank()) return null
        val candidates = resources
            .asSequence()
            .filter { (key, _) ->
                key.contextId == contextId &&
                    (key.path == basename || key.path.endsWith("/$basename"))
            }
            .map { it.value }
            .take(2)
            .toList()
        return candidates.singleOrNull()
    }

    private fun refreshResolvedEntryLocked(contextId: Long) {
        val current = _status.value
        val declaredEntryPath = current.declaredEntryPath ?: return
        if (current.contextId != contextId || !current.declaredEntryReady) return
        val resolvedEntryPath = resolveEntryPathLocked(
            contextId,
            declaredEntryPath,
            current.transportUrls
        )
        if (resolvedEntryPath != current.entryPath) {
            _status.value = current.copy(
                entryPath = resolvedEntryPath,
                entryReady = resolvedEntryPath != null
            )
        }
    }

    private fun resolveEntryPathLocked(
        contextId: Long,
        declaredEntryPath: String,
        transportUrls: List<String>
    ): String? {
        val candidates = buildList {
            add(declaredEntryPath)
            transportUrls.forEach { transportUrl ->
                add("$transportUrl/$declaredEntryPath".normalizeBroadcastPath())
            }
        }
        // 透明な起動画面も放送局の EMT 購読とページ遷移を担当する。
        return candidates.firstOrNull {
            resources.containsKey(ResourceKey(contextId, it))
        }
    }
}

private fun String.normalizeBroadcastPath(): String =
    replace('\\', '/').split('/').filter { it.isNotBlank() && it != "." && it != ".." }
        .joinToString("/")
