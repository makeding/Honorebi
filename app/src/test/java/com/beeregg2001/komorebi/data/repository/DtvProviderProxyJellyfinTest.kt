package com.beeregg2001.komorebi.data.repository

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.beeregg2001.komorebi.data.SettingsRepository
import com.beeregg2001.komorebi.data.api.KonomiApi
import com.beeregg2001.komorebi.data.auth.HonomiSessionStore
import com.beeregg2001.komorebi.data.model.BackendConfig
import com.beeregg2001.komorebi.data.repository.edcb.EdcbEpgRepository
import com.beeregg2001.komorebi.data.repository.edcb.EdcbLiveRepository
import com.beeregg2001.komorebi.data.repository.edcb.EdcbRecordRepository
import com.beeregg2001.komorebi.data.repository.edcb.EdcbReserveRepository
import com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinChannelOwnership
import com.beeregg2001.komorebi.data.repository.jellyfin.JellyfinClientRepository
import com.beeregg2001.komorebi.data.repository.mirakurun.MirakurunEpgRepository
import com.beeregg2001.komorebi.data.repository.tif.TifRepository
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class DtvProviderProxyJellyfinTest {

    private lateinit var konomiServer: MockWebServer
    private lateinit var jellyfinServer: MockWebServer
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var jellyfinRepository: JellyfinClientRepository
    private lateinit var konomiRepository: KonomiRepository
    private lateinit var proxy: DtvProviderProxy

    private fun <T> unusedLazy(): dagger.Lazy<T> = dagger.Lazy { error("unused in test") }

    @Before
    fun setUp() {
        konomiServer = MockWebServer().apply { start() }
        jellyfinServer = MockWebServer().apply { start() }

        val context = ApplicationProvider.getApplicationContext<Application>()
        settingsRepository = SettingsRepository(context)
        runBlocking {
            settingsRepository.saveString(SettingsRepository.KONOMI_IP, "")
            settingsRepository.saveString(SettingsRepository.EDCB_IP, "")
            settingsRepository.saveString(SettingsRepository.MIRAKURUN_IP, "")
            settingsRepository.saveString(SettingsRepository.EPGSTATION_IP, "")
            settingsRepository.saveString(SettingsRepository.BACKEND_TYPE, "KONOMITV")
            settingsRepository.clearJellyfinCredentials()
        }
        val gson = Gson()
        val okHttp = OkHttpClient()

        val konomiApi = Retrofit.Builder()
            .baseUrl(konomiServer.url("/"))
            .client(okHttp)
            .addConverterFactory(GsonConverterFactory.create(gson))
            .build()
            .create(KonomiApi::class.java)

        konomiRepository = KonomiRepository(
            apiService = konomiApi,
            settingsRepository = settingsRepository,
            sessionStore = HonomiSessionStore(context),
            context = context,
        )
        jellyfinRepository = JellyfinClientRepository(
            context = androidx.test.core.app.ApplicationProvider.getApplicationContext(),
            okHttpClient = okHttp,
            gson = gson,
        )

        proxy = DtvProviderProxy(
            settingsRepository = settingsRepository,
            konomiRepository = dagger.Lazy { konomiRepository },
            mirakurunLiveRepository = unusedLazy<MirakurunLiveRepository>(),
            mirakurunEpgRepository = unusedLazy<MirakurunEpgRepository>(),
            epgStationRepository = unusedLazy<EpgStationRepository>(),
            edcbLiveRepository = unusedLazy<EdcbLiveRepository>(),
            edcbRecordRepository = unusedLazy<EdcbRecordRepository>(),
            edcbReserveRepository = unusedLazy<EdcbReserveRepository>(),
            edcbEpgRepository = unusedLazy<EdcbEpgRepository>(),
            tifRepository = unusedLazy<TifRepository>(),
            jellyfinClientRepository = dagger.Lazy { jellyfinRepository },
        )
    }

    @After
    fun tearDown() {
        konomiServer.shutdown()
        jellyfinServer.shutdown()
    }

    private suspend fun configureKonomi() {
        settingsRepository.saveString(SettingsRepository.KONOMI_IP, "127.0.0.1")
        settingsRepository.saveString(SettingsRepository.KONOMI_PORT, konomiServer.port.toString())
        settingsRepository.saveString(SettingsRepository.BACKEND_TYPE, "KONOMITV")
    }

    private suspend fun configureJellyfin() {
        settingsRepository.saveJellyfinCredentials(
            url = jellyfinServer.url("/").toString().trimEnd('/'),
            username = "alice",
            userId = "user-1",
            accessToken = "token-1",
            deviceId = "device-1",
            enabled = true,
        )
    }

    @Test
    fun getChannels_mergesDirectJellyfinWithHonomiAndRoutesSessionsAndLogos() = runBlocking {
        configureKonomi()
        configureJellyfin()

        konomiServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "GR": [
                        {
                          "id": "gr011",
                          "display_channel_id": "gr011",
                          "name": "NHK総合",
                          "type": "GR",
                          "channel_number": "011",
                          "is_watchable": true,
                          "is_display": true
                        }
                      ],
                      "IPTV": [
                        {
                          "id": "jellyfin-ch1",
                          "display_channel_id": "jellyfin-ch1",
                          "name": "CCTV-1 Proxy",
                          "type": "IPTV",
                          "channel_number": "1",
                          "source": "Jellyfin",
                          "is_watchable": true,
                          "is_display": true,
                          "capabilities": {"live_stream": true, "live_stream_session": true}
                        },
                        {
                          "id": "jellyfin-ch3",
                          "display_channel_id": "jellyfin-ch3",
                          "name": "CCTV-3 ProxyOnly",
                          "type": "IPTV",
                          "channel_number": "3",
                          "source": "Jellyfin",
                          "is_watchable": true,
                          "is_display": true,
                          "capabilities": {"live_stream": true, "live_stream_session": true}
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )
        jellyfinServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "Items": [
                        {
                          "Id": "ch1",
                          "Name": "CCTV-1 Direct",
                          "Number": "1"
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val merged = proxy.getChannels()
        assertEquals(listOf("gr011"), merged.terrestrial.orEmpty().map { it.id })
        val iptv = merged.iptv.orEmpty()
        assertEquals(listOf("jellyfin-ch1", "jellyfin-ch3"), iptv.map { it.id })
        assertEquals("CCTV-1 Direct", iptv[0].name)
        assertEquals(JellyfinChannelOwnership.DIRECT_JELLYFIN, proxy.ownershipFor("jellyfin-ch1"))
        assertEquals(JellyfinChannelOwnership.HONOMITV_PROXY, proxy.ownershipFor("jellyfin-ch3"))

        // Logo routing
        val directLogoUrl = proxy.getChannelLogoUrl("jellyfin-ch1")
        assertEquals(
            "${jellyfinServer.url("/").toString().trimEnd('/')}/Items/ch1/Images/Primary?maxHeight=256&maxWidth=256",
            directLogoUrl,
        )
        val proxyLogoUrl = proxy.getChannelLogoUrl("jellyfin-ch3")
        assertEquals(
            "https://127.0.0.1:${konomiServer.port}/api/channels/jellyfin-ch3/logo",
            proxyLogoUrl,
        )

        // Session routing: direct Jellyfin
        jellyfinServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "PlaySessionId": "ps-1",
                      "MediaSources": [
                        {
                          "Id": "ms-1",
                          "LiveStreamId": "ls-1",
                          "TranscodingUrl": "/videos/ch1/live.m3u8"
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )
        jellyfinServer.enqueue(MockResponse().setResponseCode(204))
        val directLease = proxy.createLiveStreamSession("jellyfin-ch1", BackendConfig.KonomiTv("127.0.0.1", konomiServer.port.toString()))
        assertEquals("ls-1", directLease.id)
        assertTrue(directLease.response.streamUrl.startsWith(jellyfinServer.url("/").toString().trimEnd('/')))
        directLease.close()

        // Session routing: HonomiTV proxy fallback
        konomiServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"id":"konomi-sess-3","stream_url":"/api/streams/live/jellyfin-ch3/hls/playlist.m3u8","stream_type":"hls"}"""),
        )
        konomiServer.enqueue(MockResponse().setResponseCode(204))
        val proxyLease = proxy.createLiveStreamSession("jellyfin-ch3", BackendConfig.KonomiTv("127.0.0.1", konomiServer.port.toString()))
        assertEquals("konomi-sess-3", proxyLease.id)
        proxyLease.close()
    }

    @Test
    fun getChannels_worksWhenPrimaryBackendUnconfiguredAndJellyfinReady() = runBlocking {
        configureJellyfin()
        jellyfinServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"Items":[{"Id":"ch9","Name":"CCTV-9","Number":"9"}]}"""),
        )

        val response = proxy.getChannels()
        assertEquals(listOf("jellyfin-ch9"), response.iptv.orEmpty().map { it.id })
        assertEquals(0, konomiServer.requestCount)
    }

    @Test
    fun getChannels_timesOutSlowDirectJellyfinAndReturnsPrimaryChannels() = runBlocking {
        configureKonomi()
        configureJellyfin()
        proxy.directJellyfinChannelsTimeoutMs = 200L

        konomiServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "GR": [
                        {
                          "id": "gr011",
                          "display_channel_id": "gr011",
                          "name": "NHK総合",
                          "type": "GR",
                          "channel_number": "011",
                          "is_watchable": true,
                          "is_display": true
                        }
                      ],
                      "IPTV": [
                        {
                          "id": "jellyfin-ch3",
                          "display_channel_id": "jellyfin-ch3",
                          "name": "CCTV-3 Proxy",
                          "type": "IPTV",
                          "channel_number": "3",
                          "source": "Jellyfin",
                          "is_watchable": true,
                          "is_display": true
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )
        jellyfinServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeadersDelay(2, TimeUnit.SECONDS)
                .setBody("""{"Items":[{"Id":"ch1","Name":"Slow Direct","Number":"1"}]}"""),
        )

        val startMs = System.currentTimeMillis()
        val response = proxy.getChannels()
        val elapsedMs = System.currentTimeMillis() - startMs

        assertTrue("Expected fast degradation on Jellyfin timeout, took ${elapsedMs}ms", elapsedMs < 1_500L)
        assertEquals(listOf("gr011"), response.terrestrial.orEmpty().map { it.id })
        assertEquals(listOf("jellyfin-ch3"), response.iptv.orEmpty().map { it.id })
        assertEquals(JellyfinChannelOwnership.HONOMITV_PROXY, proxy.ownershipFor("jellyfin-ch3"))
        assertTrue(response.sourceErrors["IPTV"]?.contains("タイムアウト") == true)
    }

    @Test
    fun getEpgPrograms_mergesDirectJellyfinForNullOrIptvAndSkipsForGr() = runBlocking {
        configureKonomi()
        configureJellyfin()

        // 1) channelType = null -> merges primary + direct (direct wins on jellyfin-ch1, preserving name if blank)
        konomiServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "channels": [
                        {
                          "channel": {
                            "id": "gr011",
                            "display_channel_id": "gr011",
                            "type": "GR",
                            "name": "NHK総合",
                            "channel_number": "011"
                          },
                          "programs": []
                        },
                        {
                          "channel": {
                            "id": "jellyfin-ch1",
                            "display_channel_id": "jellyfin-ch1",
                            "type": "IPTV",
                            "name": "CCTV-1",
                            "channel_number": "1",
                            "source": "Jellyfin"
                          },
                          "programs": [
                            {
                              "id": "proxy-p1",
                              "channel_id": "jellyfin-ch1",
                              "title": "Proxy Program",
                              "description": "",
                              "detail": null,
                              "start_time": "2026-12-17T07:00:00Z",
                              "end_time": "2026-12-17T08:00:00Z",
                              "duration": 3600,
                              "is_free": true,
                              "genres": [],
                              "video_type": null,
                              "audio_type": null,
                              "audio_sampling_rate": null,
                              "source": "Jellyfin"
                            }
                          ]
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )
        jellyfinServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "TotalRecordCount": 1,
                      "Items": [
                        {
                          "Id": "direct-p1",
                          "ChannelId": "ch1",
                          "Name": "Direct Program",
                          "Overview": "Direct Desc",
                          "StartDate": "2026-12-17T07:00:00Z",
                          "EndDate": "2026-12-17T08:00:00Z"
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val merged = proxy.getEpgPrograms(startTime = "2026-12-17T07:00:00Z", endTime = "2026-12-17T09:00:00Z", channelType = null)
        assertEquals(listOf("gr011", "jellyfin-ch1"), merged.map { it.channel.id })
        assertEquals("CCTV-1", merged[1].channel.name)
        assertEquals(listOf("jellyfin-direct-p1"), merged[1].programs.map { it.id })

        // 2) channelType = "GR" -> skips Jellyfin
        konomiServer.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"channels":[]}"""),
        )
        val grOnly = proxy.getEpgPrograms(startTime = "2026-12-17T07:00:00Z", endTime = "2026-12-17T09:00:00Z", channelType = "GR")
        assertTrue(grOnly.isEmpty())
        assertEquals(1, jellyfinServer.requestCount)
    }
}
