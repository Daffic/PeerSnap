package de.daffic.peersnap.p2p

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import uniffi.peersnap_core.CoreException
import uniffi.peersnap_core.MessageListener
import uniffi.peersnap_core.NetworkMode
import uniffi.peersnap_core.Node
import uniffi.peersnap_core.publicKeyFromSecret
import uniffi.peersnap_core.startNode
import java.util.concurrent.CopyOnWriteArrayList

/** Zwei Nodes im selben Prozess (LocalOnly): beweist Kotlin -> Rust -> Kotlin inklusive Callback. */
class NodeRoundtripTest {
    private class Recorder(var accept: Boolean = true) : MessageListener {
        val received = CopyOnWriteArrayList<Pair<String, ByteArray>>()
        override fun onMessage(peer: String, payload: ByteArray): Boolean {
            received.add(peer to payload)
            return accept
        }
    }

    private val nodes = mutableListOf<Node>()

    @After fun tearDown() = runBlocking { nodes.forEach { it.shutdown() } }

    private suspend fun node(byte: Int, listener: MessageListener): Node =
        startNode(ByteArray(32) { byte.toByte() }, listener, NetworkMode.LOCAL_ONLY).also { nodes += it }

    private fun hint(n: Node) = n.localAddrs().first { !it.startsWith("[") }.substringAfterLast(':').let { "127.0.0.1:$it" }

    private fun pair(a: Node, b: Node) {
        a.addContact(b.publicKey()); b.addContact(a.publicKey())
        a.addAddressHint(b.publicKey(), hint(b)); b.addAddressHint(a.publicKey(), hint(a))
    }

    @Test fun publicKey_matchesIdentityOfSecret() = runBlocking {
        val n = node(5, Recorder())
        assertEquals(publicKeyFromSecret(ByteArray(32) { 5 }), n.publicKey())
    }

    @Test fun message_arrivesInKotlinCallback_andSendReturnsAfterAck() = runBlocking {
        val ra = Recorder(); val rb = Recorder()
        val a = node(1, ra); val b = node(2, rb)
        pair(a, b)
        a.send(b.publicKey(), "hallo".toByteArray())
        assertEquals(1, rb.received.size)
        assertEquals(a.publicKey(), rb.received[0].first)
        assertArrayEquals("hallo".toByteArray(), rb.received[0].second)
        b.send(a.publicKey(), byteArrayOf(1, 2, 3))
        assertArrayEquals(byteArrayOf(1, 2, 3), ra.received[0].second)
    }

    @Test fun callbackReturningFalse_becomesRejectedException(): Unit = runBlocking {
        val rb = Recorder(accept = false)
        val a = node(1, Recorder()); val b = node(2, rb)
        pair(a, b)
        assertThrows(CoreException.Rejected::class.java) { runBlocking { a.send(b.publicKey(), byteArrayOf(1)) } }
    }

    @Test fun unknownSender_isRejected_andCallbackNotInvoked() = runBlocking {
        val rb = Recorder()
        val a = node(1, Recorder()); val b = node(2, rb)
        a.addContact(b.publicKey()); a.addAddressHint(b.publicKey(), hint(b))   // B kennt A nicht
        assertThrows(CoreException.Rejected::class.java) { runBlocking { a.send(b.publicKey(), byteArrayOf(1)) } }
        assertTrue(rb.received.isEmpty())
    }

    @Test fun sendingToNonContact_throwsNotAContact(): Unit = runBlocking {
        val a = node(1, Recorder())
        val stranger = publicKeyFromSecret(ByteArray(32) { 9 })
        assertThrows(CoreException.NotAContact::class.java) { runBlocking { a.send(stranger, byteArrayOf(1)) } }
    }

    @Test fun invalidSecret_throwsInvalidSecret() {
        assertThrows(CoreException.InvalidSecret::class.java) {
            runBlocking { startNode(ByteArray(5), Recorder(), NetworkMode.LOCAL_ONLY) }
        }
    }

    @Test fun largeMessage_arrivesIntact() = runBlocking {
        val rb = Recorder()
        val a = node(1, Recorder()); val b = node(2, rb)
        pair(a, b)
        val payload = ByteArray(3 * 1024 * 1024) { (it % 251).toByte() }
        a.send(b.publicKey(), payload)
        assertTrue(payload.contentEquals(rb.received[0].second))
    }
}
