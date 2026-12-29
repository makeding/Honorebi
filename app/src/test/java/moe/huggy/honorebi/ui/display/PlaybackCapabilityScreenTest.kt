package moe.huggy.honorebi.ui.display

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.ui.setting.DeviceCapabilitiesScreen
import com.beeregg2001.komorebi.ui.setting.DeviceCapabilityReport
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "ja-rJP-w1920dp-h1080dp-land-mdpi")
class PlaybackCapabilityScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun distinguishesReported8k30FromBs8kBroadcastPlayback() {
        val report = DeviceCapabilityReport(
            deviceName = "Google Pixel 9a", androidVersion = "Android 17 (API 37)",
            hevcDecoders = listOf("HEVC"), maxReportedMode = "7680x4320 @ 30fps",
            supportsHevcMain10 = true, supports4k60 = true, supports8k30 = true, supports8k60 = false,
            supportsBs4kDirect = true, supportsBs8kDirect = false, hdrTypes = emptyList(),
            maxReportedAudioChannels = 2,
        )
        compose.setContent { ExternalTvLayout { DeviceCapabilitiesScreen(report) {} } }
        val context = RuntimeEnvironment.getApplication()
        compose.onNodeWithText("BS8K (7680×4320 / 59.94p)").assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.setting_text_a861bcae2804)).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.setting_text_a14497ab107f)).assertIsDisplayed()
    }
}
