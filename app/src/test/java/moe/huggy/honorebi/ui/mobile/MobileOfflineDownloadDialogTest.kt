package moe.huggy.honorebi.ui.mobile

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.model.RecordedProgram
import com.beeregg2001.komorebi.data.model.RecordedVideo
import moe.huggy.honorebi.data.offline.OfflineDownload
import moe.huggy.honorebi.data.offline.OfflineDownloadState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "en-rUS-w360dp-h800dp-mdpi")
class MobileOfflineDownloadDialogTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = RuntimeEnvironment.getApplication()
    private val program = RecordedProgram(
        id = 42, title = "Example", description = "", startTime = "", endTime = "",
        duration = 1800.0, isPartiallyRecorded = false,
        recordedVideo = RecordedVideo(id = 42, status = "Recorded", filePath = "", duration = 1800.0,
            containerFormat = "MPEG-TS", videoCodec = "H.264", audioCodec = "AAC"),
    )

    @Test fun mobileNetworkRequiresExplicitConfirmation() {
        var started: Pair<String, Boolean>? = null
        compose.setContent {
            MaterialTheme {
                MobileOfflineDownloadDialog(program, isMetered = true, allowMetered = false,
                    onDismiss = {}, onStart = { quality, approved -> started = quality to approved })
            }
        }
        compose.onAllNodes(hasText(context.getString(R.string.mobile_offline_download)) and hasClickAction())[0].performClick()
        compose.onNodeWithText(context.getString(R.string.mobile_offline_metered_title)).assertIsDisplayed()
        assertNull(started)
        compose.onNodeWithText(context.getString(R.string.mobile_offline_continue)).performClick()
        compose.runOnIdle { assertEquals("720p-hevc-24fps" to true, started) }
    }

    @Test fun activeDownloadCannotBeSubmittedAgain() {
        val item = OfflineDownload("job", "https://example", "profile", 42, "hash", "720p", "Example", "generation", OfflineDownloadState.DOWNLOADING)
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalOfflineItems provides listOf(item)) {
                    MobileOfflineDownloadDialog(program, isMetered = false, allowMetered = false,
                        onDismiss = {}, onStart = { _, _ -> })
                }
            }
        }
        compose.onNodeWithText(context.getString(R.string.mobile_offline_downloading)).assertIsDisplayed()
        compose.onAllNodes(hasText(context.getString(R.string.mobile_offline_download)) and hasClickAction())[0].assertIsNotEnabled()
    }

    @Test fun offlineListShowsStorageManagementChannelInfoAndSeriesGrouping() {
        val ep1Json = """
            {"id":101,"title":"Series Show #1","series_id":7,"series_name":"Series Show","start_time":"2026-01-01T19:00:00+09:00","duration":1800.0,"recorded_video":{"duration":1800.0},"channel":{"id":"gr1","display_channel_id":"gr1","type":"GR","name":"NHK","channel_number":"011"}}
        """.trimIndent()
        val ep2Json = """
            {"id":102,"title":"Series Show #2","series_id":7,"series_name":"Series Show","start_time":"2026-01-08T19:00:00+09:00","duration":1800.0,"recorded_video":{"duration":1800.0},"channel":{"id":"gr1","display_channel_id":"gr1","type":"GR","name":"NHK","channel_number":"011"}}
        """.trimIndent()
        val standaloneJson = """
            {"id":201,"title":"Special Movie","start_time":"2026-01-02T21:00:00+09:00","duration":7200.0,"recorded_video":{"duration":7200.0},"channel":{"id":"bs1","display_channel_id":"bs1","type":"BS","name":"BS TV","channel_number":"171"}}
        """.trimIndent()
        val d1 = OfflineDownload("a", "https://s", "p", 101, "h1", "720p-hevc", "Series Show #1", "00000000-0000-0000-0000-000000000001", OfflineDownloadState.COMPLETED, bytes = 150L * 1024 * 1024, programJson = ep1Json)
        val d2 = OfflineDownload("b", "https://s", "p", 102, "h2", "720p-hevc", "Series Show #2", "00000000-0000-0000-0000-000000000002", OfflineDownloadState.DOWNLOADING, bytes = 20L * 1024 * 1024, programJson = ep2Json)
        val d3 = OfflineDownload("c", "https://s", "p", 201, "h3", "720p-hevc", "Special Movie", "00000000-0000-0000-0000-000000000003", OfflineDownloadState.COMPLETED, bytes = 300L * 1024 * 1024, programJson = standaloneJson)

        val entries = listOf(d1, d2, d3).map { OfflineDownloadEntry(it, parseOfflineProgramMeta(it.programJson)) }
        val grouped = groupOfflineDownloadsBySeries(entries)
        assertEquals(1, grouped.seriesGroups.size)
        assertEquals("Series Show", grouped.seriesGroups.single().title)
        assertEquals(2, grouped.seriesGroups.single().entries.size)
        assertEquals(1, grouped.standalone.size)

        compose.setContent {
            MaterialTheme {
                MobileOfflineList(
                    downloads = listOf(d1, d2, d3),
                    onPlay = {},
                    onDelete = {},
                    onCancel = {},
                    onPause = {},
                    onContinue = {},
                    allowMetered = false,
                    onAllowMetered = {},
                )
            }
        }
        compose.onNodeWithText(context.getString(R.string.mobile_offline_storage_title)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.mobile_offline_tab_series, 1)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.mobile_offline_tab_series, 1)).performClick()
        compose.onNodeWithText("Series Show").assertIsDisplayed()
    }
}
