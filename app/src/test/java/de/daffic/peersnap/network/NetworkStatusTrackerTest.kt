package de.daffic.peersnap.network

import org.junit.Assert.assertEquals
import org.junit.Test

class NetworkStatusTrackerTest {
    @Test
    fun `initial state is offline`() {
        assertEquals(NetworkStatus.OFFLINE, NetworkStatusTracker().status.value)
    }

    @Test
    fun `available and not blocked is online`() {
        val t = NetworkStatusTracker()
        t.onAvailable()
        assertEquals(NetworkStatus.ONLINE, t.status.value)
    }

    @Test
    fun `available but blocked is blocked`() {
        val t = NetworkStatusTracker()
        t.onAvailable()
        t.onBlockedChanged(true)
        assertEquals(NetworkStatus.BLOCKED, t.status.value)
    }

    @Test
    fun `block can be lifted`() {
        val t = NetworkStatusTracker()
        t.onAvailable()
        t.onBlockedChanged(true)
        t.onBlockedChanged(false)
        assertEquals(NetworkStatus.ONLINE, t.status.value)
    }

    @Test
    fun `blocked callback before available is applied once available`() {
        val t = NetworkStatusTracker()
        t.onBlockedChanged(true)
        assertEquals(NetworkStatus.OFFLINE, t.status.value)
        t.onAvailable()
        assertEquals(NetworkStatus.BLOCKED, t.status.value)
    }

    @Test
    fun `lost network is offline even if blocked`() {
        val t = NetworkStatusTracker()
        t.onAvailable()
        t.onBlockedChanged(true)
        t.onLost()
        assertEquals(NetworkStatus.OFFLINE, t.status.value)
    }

    @Test
    fun `new network after loss resets block state`() {
        val t = NetworkStatusTracker()
        t.onAvailable()
        t.onBlockedChanged(true)
        t.onLost()
        t.onAvailable()
        // Android meldet den Block-Status für jedes neue Netz erneut; bis dahin gilt "nicht blockiert".
        assertEquals(NetworkStatus.ONLINE, t.status.value)
    }
}
