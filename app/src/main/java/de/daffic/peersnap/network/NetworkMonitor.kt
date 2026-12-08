package de.daffic.peersnap.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.flow.StateFlow

/**
 * Beobachtet das Standardnetz. BLOCKED = Netz vorhanden, aber der App per Systemregel
 * verboten (z. B. Xiaomi-Netzwerksteuerung, Datensparmodus).
 */
class NetworkMonitor(context: Context) {
    private val cm = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private val tracker = NetworkStatusTracker()
    val status: StateFlow<NetworkStatus> = tracker.status

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = tracker.onAvailable()
        override fun onLost(network: Network) = tracker.onLost()
        override fun onBlockedStatusChanged(network: Network, blocked: Boolean) =
            tracker.onBlockedChanged(blocked)
    }

    fun start() = cm.registerDefaultNetworkCallback(callback)

    fun stop() = cm.unregisterNetworkCallback(callback)
}
