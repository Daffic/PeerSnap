package de.daffic.peersnap.network

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class NetworkStatus { ONLINE, BLOCKED, OFFLINE }

/** Reine Zustandslogik, gespeist von den ConnectivityManager-Callbacks (siehe [NetworkMonitor]). */
class NetworkStatusTracker {
    private val _status = MutableStateFlow(NetworkStatus.OFFLINE)
    val status: StateFlow<NetworkStatus> = _status

    private var available = false
    private var blocked = false

    fun onAvailable() { available = true; publish() }

    fun onLost() {
        available = false
        blocked = false // Block-Status gilt pro Netz und wird für ein neues Netz neu gemeldet
        publish()
    }

    fun onBlockedChanged(blocked: Boolean) { this.blocked = blocked; publish() }

    private fun publish() {
        _status.value = when {
            !available -> NetworkStatus.OFFLINE
            blocked -> NetworkStatus.BLOCKED
            else -> NetworkStatus.ONLINE
        }
    }
}
