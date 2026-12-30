package moe.huggy.honorebi.data.offline

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** Cellular always requires approval, as do other networks Android marks metered. */
class OfflineNetworkPolicy(context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    fun canTransfer(allowMetered: Boolean, approvedForJob: Boolean): Boolean {
        val network = connectivity.activeNetwork ?: return false
        val capabilities = connectivity.getNetworkCapabilities(network) ?: return false
        return canTransfer(capabilities, allowMetered, approvedForJob)
    }

    fun canTransfer(capabilities: NetworkCapabilities, allowMetered: Boolean, approvedForJob: Boolean): Boolean =
        transferAllowed(true, requiresApproval(capabilities), allowMetered, approvedForJob)

    fun requiresApproval(): Boolean {
        val network = connectivity.activeNetwork ?: return false
        val capabilities = connectivity.getNetworkCapabilities(network) ?: return false
        return requiresApproval(capabilities)
    }

    companion object {
        fun requiresApproval(capabilities: NetworkCapabilities): Boolean = isRestricted(
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR),
            !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
        )
        fun isRestricted(cellular: Boolean, metered: Boolean): Boolean = cellular || metered
        fun transferAllowed(connected: Boolean, metered: Boolean, allowMetered: Boolean, approvedForJob: Boolean): Boolean =
            connected && (!metered || allowMetered || approvedForJob)
    }
}
