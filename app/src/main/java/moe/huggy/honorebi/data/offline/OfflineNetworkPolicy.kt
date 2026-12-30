package moe.huggy.honorebi.data.offline

import android.content.Context
import android.net.ConnectivityManager

/** Metered includes cellular, hotspots and any other network Android marks chargeable. */
class OfflineNetworkPolicy(context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    fun canTransfer(allowMetered: Boolean, approvedForJob: Boolean): Boolean {
        val network = connectivity.activeNetwork ?: return false
        connectivity.getNetworkCapabilities(network) ?: return false
        return transferAllowed(true, connectivity.isActiveNetworkMetered, allowMetered, approvedForJob)
    }

    fun isMetered(): Boolean = connectivity.activeNetwork != null && connectivity.isActiveNetworkMetered

    companion object {
        fun transferAllowed(connected: Boolean, metered: Boolean, allowMetered: Boolean, approvedForJob: Boolean): Boolean =
            connected && (!metered || allowMetered || approvedForJob)
    }
}
