package moe.huggy.honorebi.ui.mobile

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.beeregg2001.komorebi.R
import com.beeregg2001.komorebi.data.auth.HonomiSession
import moe.huggy.honorebi.data.honolink.LinkState
import moe.huggy.honorebi.ui.setting.HonoLinkDialogContent
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34], qualifiers = "ja-rJP-w360dp-h800dp-mdpi")
class MobileHonoLinkPairingTest {
    @get:Rule val compose = createComposeRule()

    @Test fun normalPairingIsSeparateFromRemotePinAndExistingLoginUpgrade() {
        val context = RuntimeEnvironment.getApplication()
        val login = mutableStateOf<HonomiSession?>(null)
        val actions = mutableListOf<String>()
        compose.setContent {
            MaterialTheme {
                HonoLinkDialogContent(
                    current = LinkState.Idle, login = login.value, tv = false,
                    localSignIn = { actions.add("local") }, dismiss = {},
                    start = { pair, upgrade -> actions.add(if (upgrade) "upgrade" else if (pair) "pin" else "resume") },
                    installPlugin = {}, disconnect = {},
                )
            }
        }
        val local = compose.onNode(hasText(context.getString(R.string.honolink_normal_pairing)) and hasClickAction())
        val remote = compose.onNode(hasText(context.getString(R.string.honolink_via)) and hasClickAction())
        compose.onNodeWithText(context.getString(R.string.honolink_disclaimer)).assertDoesNotExist()
        local.assertIsDisplayed().performClick()
        remote.assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(listOf("local", "pin"), actions)
            login.value = HonomiSession("https://home.example:443", "test", 1, "home")
        }
        remote.assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(listOf("local", "pin", "upgrade"), actions) }
    }
}
