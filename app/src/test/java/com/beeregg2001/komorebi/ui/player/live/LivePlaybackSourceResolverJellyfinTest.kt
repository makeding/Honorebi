package com.beeregg2001.komorebi.ui.player.live

import com.beeregg2001.komorebi.media.live.LivePlaybackSourceResolver

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.api.jellyfin.JellyfinAuthHeader
import com.beeregg2001.komorebi.data.model.BackendConfig
import com.beeregg2001.komorebi.data.model.Channel
import com.beeregg2001.komorebi.data.model.ChannelApiResponse
import com.beeregg2001.komorebi.data.model.ChannelCapabilities
import com.beeregg2001.komorebi.data.model.LiveStreamSessionResponse
import com.beeregg2001.komorebi.data.model.StreamQuality
import com.beeregg2001.komorebi.data.model.StreamSource
import com.beeregg2001.komorebi.data.repository.LiveProvider
import com.beeregg2001.komorebi.data.repository.LiveStreamSessionLease
import com.beeregg2001.komorebi.util.TsReadExDataSourceFactory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class LivePlaybackSourceResolverJellyfinTest {

    private class FakeSessionLiveProvider(
        private val streamUrl: String,
        private val streamType: String = "hls",
    ) : LiveProvider {
        override suspend fun getChannels(): ChannelApiResponse = ChannelApiResponse()
        override suspend fun getLiveStreamUrl(channelId: String, quality: String, streamNumber: Int): String = ""
        override suspend fun getChannelLogoUrl(channelId: String): String = ""
        override suspend fun createLiveStreamSession(channelId: String, config: BackendConfig): LiveStreamSessionLease {
            return LiveStreamSessionLease(
                response = LiveStreamSessionResponse(
                    id = "lease-$channelId",
                    streamUrl = streamUrl,
                    streamType = streamType,
                ),
                release = {},
            )
        }
    }

    private fun jellyfinChannel(id: String = "jellyfin-ch1") = Channel(
        id = id,
        displayChannelId = id,
        name = "CCTV-1",
        type = "IPTV",
        channelNumber = "1",
        isWatchable = true,
        isDisplay = true,
        programPresent = null,
        programFollowing = null,
        source = "Jellyfin",
        capabilities = ChannelCapabilities(liveStream = true, liveStreamSession = true),
    )

    private fun dummyFactory(): TsReadExDataSourceFactory {
        val unsafeClass = Class.forName("sun.misc.Unsafe")
        val field = unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }
        val unsafe = field.get(null)
        val allocateInstance = unsafeClass.getMethod("allocateInstance", Class::class.java)
        return allocateInstance.invoke(unsafe, TsReadExDataSourceFactory::class.java) as TsReadExDataSourceFactory
    }

    @Test
    fun resolve_allowsDirectJellyfinWithoutKonomiConfigAndPopulatesAuthHeaders() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val settings = SettingsRepository(context)
        settings.saveString(SettingsRepository.KONOMI_IP, "")
        settings.saveJellyfinCredentials(
            url = "https://jf.example.com",
            username = "alice",
            userId = "user-1",
            accessToken = "tok-xyz",
            deviceId = "dev-1",
            enabled = true,
        )

        val resolver = LivePlaybackSourceResolver(
            context = context,
            liveProvider = FakeSessionLiveProvider("/videos/ch1/live.m3u8", "hls"),
            settingsRepository = settings,
        )

        val request = resolver.resolve(
            channel = jellyfinChannel(),
            requestedSource = StreamSource.KONOMITV,
            requestedIsEdcbDirect = false,
            requestedQuality = StreamQuality("1080p", "1080p"),
            streamNumber = 0,
            factory = dummyFactory(),
        )

        assertEquals("https://jf.example.com/videos/ch1/live.m3u8", request.url)
        assertEquals("hls", request.streamType)
        val auth = request.requestHeaders[JellyfinAuthHeader.HEADER_NAME].orEmpty()
        assertTrue(auth.contains("DeviceId=\"dev-1\""))
        assertTrue(auth.contains("Token=\"tok-xyz\""))
    }

    @Test(expected = IOException::class)
    fun resolve_throwsWhenNeitherKonomiNorJellyfinIsConfigured() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val settings = SettingsRepository(context)
        settings.saveString(SettingsRepository.KONOMI_IP, "")
        settings.clearJellyfinCredentials()
        val resolver = LivePlaybackSourceResolver(
            context = context,
            liveProvider = FakeSessionLiveProvider("https://example.com/live.m3u8", "hls"),
            settingsRepository = settings,
        )

        resolver.resolve(
            channel = jellyfinChannel(),
            requestedSource = StreamSource.KONOMITV,
            requestedIsEdcbDirect = false,
            requestedQuality = StreamQuality("1080p", "1080p"),
            streamNumber = 0,
            factory = dummyFactory(),
        )
        Unit
    }
}
