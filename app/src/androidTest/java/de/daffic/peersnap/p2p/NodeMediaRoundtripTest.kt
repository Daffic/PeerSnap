package de.daffic.peersnap.p2p

import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.data.DbTestUtil
import de.daffic.peersnap.data.MediaSource
import de.daffic.peersnap.data.MessageStatus
import de.daffic.peersnap.data.MessageType
import de.daffic.peersnap.media.EncryptedMediaStore
import de.daffic.peersnap.media.StoredMedia
import de.daffic.peersnap.messaging.IncomingHandler
import de.daffic.peersnap.messaging.Messenger
import java.io.ByteArrayInputStream
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import uniffi.peersnap_core.NetworkMode
import uniffi.peersnap_core.Node
import uniffi.peersnap_core.publicKeyFromSecret
import uniffi.peersnap_core.startNodeWithTimeouts

/** Medienübertragung über echte Nodes (localhost) mit der Standard-Chunkgröße von 256 KiB. */
class NodeMediaRoundtripTest {
    private val secretA = ByteArray(32) { 11 }
    private val secretB = ByteArray(32) { 12 }
    private val keyA = publicKeyFromSecret(secretA)
    private val keyB = publicKeyFromSecret(secretB)

    private lateinit var dbA: AppDatabase
    private lateinit var dbB: AppDatabase
    private lateinit var base: File
    private lateinit var storeA: EncryptedMediaStore
    private lateinit var storeB: EncryptedMediaStore
    private lateinit var nodeA: Node
    private lateinit var nodeB: Node
    private var bobOnA = 0L
    private var aliceOnB = 0L

    @Before fun setUp() = runBlocking {
        dbA = DbTestUtil.inMemoryDb(); dbB = DbTestUtil.inMemoryDb()
        base = File(DbTestUtil.context.cacheDir, "nmr-${System.nanoTime()}")
        storeA = EncryptedMediaStore(File(base, "a")); storeB = EncryptedMediaStore(File(base, "b"))
        nodeA = startNodeWithTimeouts(secretA, IncomingHandler(dbA, mediaStore = storeA), NetworkMode.LOCAL_ONLY, 1500u, 5000u)
        nodeB = startNodeWithTimeouts(secretB, IncomingHandler(dbB, mediaStore = storeB), NetworkMode.LOCAL_ONLY, 1500u, 5000u)
        bobOnA = dbA.contactDao().insert(DbTestUtil.contact(keyB, "Bob"))
        aliceOnB = dbB.contactDao().insert(DbTestUtil.contact(keyA, "Alice"))
        nodeA.addContact(keyB); nodeB.addContact(keyA)
        nodeA.addAddressHint(keyB, hint(nodeB)); nodeB.addAddressHint(keyA, hint(nodeA))
    }

    private fun hint(n: Node) = "127.0.0.1:" + n.localAddrs().first { !it.startsWith("[") }.substringAfterLast(':')

    @After fun tearDown() = runBlocking {
        nodeA.shutdown(); nodeB.shutdown(); dbA.close(); dbB.close(); base.deleteRecursively(); Unit
    }

    @Test fun mediumOfSeveralChunks_arrivesIntact_overRealNodes() = runBlocking {
        val plain = ByteArray(700 * 1024 + 123) { (it * 7 + 1).toByte() } // 3 Chunks à 256 KiB
        val messenger = Messenger(dbA, nodeA, storeA)
        val result = messenger.sendMedia(bobOnA, MessageType.VIDEO, MediaSource.GALLERY, ByteArrayInputStream(plain))
        assertTrue(result.delivered)

        val received = dbB.messageDao().observeChat(aliceOnB).first().single()
        assertEquals(MessageType.VIDEO, received.type)
        assertEquals(MediaSource.GALLERY, received.source)
        assertEquals(MessageStatus.RECEIVED, received.status)
        val back = storeB.openStream(StoredMedia(received.content, received.fileKey!!)).use { it.readBytes() }
        assertArrayEquals(plain, back)

        val sent = dbA.messageDao().getById(result.id)!!
        assertEquals(MessageStatus.DELIVERED, sent.status)
        assertEquals("", sent.content)
        assertTrue(File(base, "a").listFiles().isNullOrEmpty())
    }
}
