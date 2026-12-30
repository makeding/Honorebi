package moe.huggy.honorebi.data.offline

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.io.FilterInputStream
import java.io.InputStream
import java.util.concurrent.atomic.AtomicReference

internal class OfflineNetworkCallback(
    private val deniedState: (NetworkCapabilities?) -> OfflineDownloadState?,
    private val cancelRequest: () -> Unit,
) : ConnectivityManager.NetworkCallback() {
    private val reason = AtomicReference<OfflineDownloadState?>(null)
    val interruption: OfflineDownloadState? get() = reason.get()

    private fun onChange(capabilities: NetworkCapabilities?) {
        val denied = deniedState(capabilities) ?: return
        if (denied == OfflineDownloadState.PAUSED_METERED) reason.set(denied)
        else reason.compareAndSet(null, denied)
        cancelRequest()
    }

    override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) = onChange(capabilities)
    override fun onLost(network: Network) = onChange(null)
}

internal class OfflineTransferInputStream(
    source: InputStream,
    private val checkNetwork: () -> Unit,
    private val onBytesRead: (Int) -> Unit,
) : FilterInputStream(source) {
    override fun read(): Int {
        checkNetwork()
        val value = super.read()
        if (value >= 0) onBytesRead(1)
        return value
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        checkNetwork()
        val count = `in`.read(b, off, len)
        if (count > 0) onBytesRead(count)
        return count
    }
}
