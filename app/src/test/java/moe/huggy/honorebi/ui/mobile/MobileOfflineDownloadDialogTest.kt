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
}
