package moe.huggy.honorebi.ui.display

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import moe.huggy.honorebi.ui.input.RemoteDialog
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "w2560dp-h1600dp-land-mdpi")
class ExternalTvLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun tvAndDialogScaleTogetherWhileVideoRetainsItsPixelBounds() {
        val width = mutableIntStateOf(2560)
        compose.setContent {
            Box(Modifier.size(width.intValue.dp, (width.intValue * 9 / 16).dp)) {
                val fontScale = LocalDensity.current.fontScale
                ExternalTvLayout {
                    val config = LocalConfiguration.current
                    assertEquals(960, config.screenWidthDp)
                    assertEquals(540, config.screenHeightDp)
                    assertEquals(fontScale, LocalDensity.current.fontScale)
                    Box(Modifier.fillMaxSize().testTag("video")) {
                        Box(Modifier.size(216.dp, 122.dp).testTag("card"))
                    }
                    RemoteDialog(onDismissRequest = {}) {
                        Box(Modifier.size(216.dp, 122.dp).testTag("dialog"))
                    }
                }
            }
        }
        for (pixels in listOf(2560, 1920, 1280)) {
            compose.runOnIdle { width.intValue = pixels }
            fun measured(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().size
            assertEquals(pixels, measured("video").width)
            assertEquals(pixels * 9 / 16, measured("video").height)
            assertEquals(pixels * 216 / 960, measured("card").width)
            assertEquals(measured("card"), measured("dialog"))
        }
    }
}
