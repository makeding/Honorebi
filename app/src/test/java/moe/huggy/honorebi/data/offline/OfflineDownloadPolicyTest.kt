package moe.huggy.honorebi.data.offline

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import android.net.NetworkCapabilities
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities

@RunWith(RobolectricTestRunner::class)
class OfflineDownloadPolicyTest {
    private lateinit var store: OfflineDownloadStore

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("offline_downloads", Context.MODE_PRIVATE).edit().clear().commit()
        store = OfflineDownloadStore(context)
    }

    private fun item(id: String, state: OfflineDownloadState) = OfflineDownload(
        id, "http://server", "profile", 42, "hash", "720p", "title", id, state,
    )

    @Test fun meteredRequiresApprovalAndDisconnectedNeverTransfers() {
        assertFalse(store.allowMetered)
        assertTrue(OfflineNetworkPolicy.isRestricted(cellular = true, metered = false))
        assertTrue(OfflineNetworkPolicy.isRestricted(cellular = false, metered = true))
        assertFalse(OfflineNetworkPolicy.isRestricted(cellular = false, metered = false))
        assertFalse(OfflineNetworkPolicy.transferAllowed(true, true, false, false))
        assertTrue(OfflineNetworkPolicy.transferAllowed(true, true, false, true))
        assertTrue(OfflineNetworkPolicy.transferAllowed(true, true, true, false))
        assertTrue(OfflineNetworkPolicy.transferAllowed(true, false, false, false))
        assertFalse(OfflineNetworkPolicy.transferAllowed(false, false, true, true))
        store.allowMetered = true
        assertTrue(store.allowMeteredFlow.value)
    }

    @Test fun pausedJobPreventsDuplicateButOtherProfileDoesNot() {
        val paused = item("one", OfflineDownloadState.PAUSED_METERED)
        assertFalse(OfflineDownloadManager.canEnqueue(listOf(paused), "http://server/", "profile", 42))
        assertTrue(OfflineDownloadManager.canEnqueue(listOf(paused), "http://server", "other", 42))
    }

    @Test fun callbackUsesNewCapabilitiesWhenNetworkChanges() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val policy = OfflineNetworkPolicy(context)
        var cancelled = false
        val callback = OfflineNetworkCallback(deniedState = { capabilities ->
            if (capabilities != null && !policy.canTransfer(capabilities, false, false)) OfflineDownloadState.PAUSED_METERED else null
        }, cancelRequest = { cancelled = true })
        val cellular = ShadowNetworkCapabilities.newInstance()
        val shadow = Shadow.extract<ShadowNetworkCapabilities>(cellular)
        shadow.addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
        shadow.addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)

        callback.onCapabilitiesChanged(ShadowNetwork.newInstance(1), cellular)

        assertTrue(cancelled)
        assertEquals(OfflineDownloadState.PAUSED_METERED, callback.interruption)
        callback.onLost(ShadowNetwork.newInstance(1))
        assertEquals(OfflineDownloadState.PAUSED_METERED, callback.interruption)
        assertTrue(policy.canTransfer(cellular, false, true))
    }

    @Test fun oldGenerationRemainsUntilFinalization() {
        val old = item("old", OfflineDownloadState.COMPLETED)
        val incoming = item("new", OfflineDownloadState.DOWNLOADING)
        store.put(old)
        store.put(incoming)
        store.update("new") { it.copy(state = OfflineDownloadState.PAUSED_METERED) }
        assertTrue(store.items.value.contains(old))
        store.update("new") { it.copy(state = OfflineDownloadState.FINALIZING) }
        assertEquals(listOf(old), store.complete("new", 12))
        assertEquals(OfflineDownloadState.COMPLETED, store.items.value.single().state)
        assertEquals(12L, store.items.value.single().bytes)
    }
}
