package moe.huggy.honorebi.media.local

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.beeregg2001.komorebi.MainActivity
import com.beeregg2001.komorebi.media.session.PlaybackTarget
import com.beeregg2001.komorebi.navigation.DeepLinkDispatcher
import com.beeregg2001.komorebi.navigation.PlaybackOpenRequest
import com.beeregg2001.komorebi.util.mmts.B60EventInfo
import com.beeregg2001.komorebi.util.mmts.TlvTrackInfo
import com.beeregg2001.komorebi.util.mmts.TlvTrackKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import moe.huggy.honorebi.ui.player.PlayerPresentationState
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class LocalRecordingTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val uri = Uri.parse("content://samples/recordings/BS.4K.mmts")

    @Test
    @Config(sdk = [28, 34])
    fun androidOpenWithMatchesOnlyLocalBroadcastFiles() {
        fun matches(path: String, mime: String?): Boolean {
            val view = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(path), mime)
            return context.packageManager.queryIntentActivities(view, PackageManager.MATCH_DEFAULT_ONLY)
                .any { it.activityInfo.name == MainActivity::class.java.name }
        }
        assertTrue(matches(uri.toString(), "application/octet-stream"))
        assertTrue(matches("content://samples/番組.tlv", null))
        assertTrue(matches("content://samples/recording.MMTS", "video/mp2t"))
        assertTrue(matches("content://samples/934", "application/x-arib-mmts"))
        assertTrue(matches("file:///storage/emulated/0/test.tlv", "application/octet-stream"))
        assertFalse(matches("content://samples/recording.m2ts", "video/mp2t"))
        assertFalse(matches("content://samples/file.bin", "application/octet-stream"))
        assertFalse(matches("https://example.com/test.mmts", "application/x-arib-mmts"))
    }

    @Test fun viewIntentKeepsOriginalUriAndNeverBecomesACastRequest() = runTest {
        val dispatcher = DeepLinkDispatcher()
        assertTrue(dispatcher.dispatch(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/octet-stream")))
        val request = dispatcher.requests.first()
        assertFalse(request is PlaybackOpenRequest.Castable)
        assertEquals(uri, (request as PlaybackOpenRequest.LocalFile).uri)
        assertFalse(dispatcher.dispatch(Intent(Intent.ACTION_SEND, uri)))
        assertTrue(isLocalRecording("番組.TLV", null))
        assertFalse(isLocalRecording("wrong.m2ts", null))
    }

    @Test fun currentEventMatchesTheVideoContextEvenWhenFollowingIsReceivedFirst() {
        val recording = LocalRecording(uri, "BS.4K.mmts")
        val event = B60EventInfo(1, 0x8b, true, 0, 101, 1, 11, 4038, 1782493200000,
            3540, 4, false, "jpn", "空からクルージング", "ベルゲン急行")
        val reader = recording.events
        reader.onEventInfo(event.copy(sectionNumber = 1, title = "次番組"))
        reader.onEventInfo(event.copy(contextId = 2, title = "別サービス"))
        reader.onEventInfo(event)
        assertNull(recording.program.value)
        reader.tracksChanged(listOf(TlvTrackInfo(0xf300, TlvTrackKind.VIDEO, emptyList(), contextId = 1)))
        reader.onEventInfo(event.copy(tableId = 0x8d, title = "週間番組表"))
        reader.onEventInfo(event.copy(currentNext = false, title = "未適用"))
        assertEquals(event, recording.program.value)
        val next = event.copy(eventId = 4039, title = "空の島旅")
        reader.onEventInfo(next)
        assertEquals(next, recording.program.value)
        val playback = PlayerPresentationState()
        playback.enterLocalFile(recording)
        playback.enterMiniPlayer()
        val other = LocalRecording(uri, recording.name)
        playback.enterLocalFile(other)
        reader.onEventInfo(event)
        assertSame(other, (playback.playbackTarget as PlaybackTarget.LocalFile).recording)
        assertNull(other.program.value)
        assertFalse(playback.isMiniPlayerMode)
        assertNull(playback.recordedPlayback)
        assertNull(playback.smbPlayback)
    }
}
