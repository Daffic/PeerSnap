package de.daffic.peersnap.messaging

import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.data.DbTestUtil
import de.daffic.peersnap.data.Direction
import de.daffic.peersnap.data.MessageStatus
import de.daffic.peersnap.data.MessageType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import uniffi.peersnap_core.Envelope
import uniffi.peersnap_core.EnvelopeBody
import uniffi.peersnap_core.ReceiptKind
import uniffi.peersnap_core.encodeEnvelope
import kotlin.concurrent.thread

class IncomingHandlerTest {
    private lateinit var db: AppDatabase
    private lateinit var handler: IncomingHandler
    private var now = 5_000L
    private var aliceId = 0L
    private var bobId = 0L
    private val alice = "a".repeat(64)
    private val bob = "b".repeat(64)

    @Before fun setUp() = runBlocking {
        db = DbTestUtil.inMemoryDb()
        aliceId = db.contactDao().insert(DbTestUtil.contact(key = alice, alias = "Alice"))
        bobId = db.contactDao().insert(DbTestUtil.contact(key = bob, alias = "Bob"))
        handler = IncomingHandler(db, clock = { now })
    }

    @After fun tearDown() { if (db.isOpen) db.close() }

    private fun text(id: ByteArray, t: String = "hi", ttl: ULong = 1000u) =
        encodeEnvelope(Envelope(id, EnvelopeBody.Text(t, ttl)))

    private fun receipt(target: ByteArray) =
        encodeEnvelope(Envelope(MessageId.random(), EnvelopeBody.Receipt(target, ReceiptKind.OPENED)))

    private suspend fun chat(contact: Long) = db.messageDao().observeChat(contact).first()

    private suspend fun insertOutgoing(contact: Long, id: ByteArray, status: MessageStatus = MessageStatus.DELIVERED) =
        db.messageDao().insert(
            DbTestUtil.message(contact, Direction.OUTGOING, status).copy(messageId = MessageId.toHex(id)),
        )

    // --- Text ---

    @Test fun text_isStored_withAllFields() = runBlocking {
        val id = MessageId.random()
        assertTrue(handler.handle(alice, text(id, "Hallo 😀", 5000u)))
        val m = chat(aliceId).single()
        assertEquals(Direction.INCOMING, m.direction)
        assertEquals(MessageType.TEXT, m.type)
        assertEquals(MessageStatus.RECEIVED, m.status)
        assertEquals("Hallo 😀", m.content)
        assertEquals(5000L, m.ttlMillis)
        assertEquals(5_000L, m.createdAt)
        assertNull(m.openedAt)
        assertEquals(0, m.viewCount)
        assertEquals(MessageId.toHex(id), m.messageId)
    }

    @Test fun duplicate_isAcked_butStoredOnce() = runBlocking {
        val bytes = text(MessageId.random())
        assertTrue(handler.handle(alice, bytes))
        assertTrue(handler.handle(alice, bytes))
        assertEquals(1, chat(aliceId).size)
    }

    @Test fun sameMessageId_fromDifferentContacts_isStoredForBoth() = runBlocking {
        val bytes = text(MessageId.random())
        assertTrue(handler.handle(alice, bytes))
        assertTrue(handler.handle(bob, bytes))
        assertEquals(1, chat(aliceId).size)
        assertEquals(1, chat(bobId).size)
    }

    @Test fun unknownPeer_isRefused_andNothingStored() = runBlocking {
        assertFalse(handler.handle("c".repeat(64), text(MessageId.random())))
        assertEquals(0, chat(aliceId).size + chat(bobId).size)
    }

    @Test fun malformedPayload_isRefused() = runBlocking {
        assertFalse(handler.handle(alice, byteArrayOf(1, 2, 3)))
        assertFalse(handler.handle(alice, ByteArray(0)))
        assertEquals(0, chat(aliceId).size)
    }

    @Test fun databaseFailure_isRefused_soSenderRetries() = runBlocking {
        db.close()
        assertFalse(handler.handle(alice, text(MessageId.random())))
    }

    @Test fun concurrentDeliveryOfSameMessage_isStoredOnce() = runBlocking {
        val bytes = text(MessageId.random())
        val results = List(8) { async(Dispatchers.Default) { handler.handle(alice, bytes) } }.awaitAll()
        assertTrue(results.all { it })
        assertEquals(1, chat(aliceId).size)
    }

    @Test fun onMessage_worksFromPlainThread() {
        var result: Boolean? = null
        thread { result = handler.onMessage(alice, text(MessageId.random())) }.join()
        assertEquals(true, result)
    }

    // --- Receipts ---

    @Test fun openedReceipt_setsOpenedAt_andDelivered() = runBlocking {
        val id = MessageId.random()
        val rowId = insertOutgoing(aliceId, id, MessageStatus.PENDING)
        assertTrue(handler.handle(alice, receipt(id)))
        val m = db.messageDao().getById(rowId)!!
        assertEquals(5_000L, m.openedAt)
        assertEquals(MessageStatus.DELIVERED, m.status)
    }

    @Test fun duplicateReceipt_keepsFirstOpenedAt() = runBlocking {
        val id = MessageId.random()
        val rowId = insertOutgoing(aliceId, id)
        handler.handle(alice, receipt(id))
        now = 9_000L
        assertTrue(handler.handle(alice, receipt(id)))
        assertEquals(5_000L, db.messageDao().getById(rowId)!!.openedAt)
    }

    @Test fun receiptForUnknownMessage_isAcked_andIgnored() = runBlocking {
        assertTrue(handler.handle(alice, receipt(MessageId.random())))
    }

    @Test fun receiptTargetingIncomingMessage_isIgnored() = runBlocking {
        val id = MessageId.random()
        handler.handle(alice, text(id))
        assertTrue(handler.handle(alice, receipt(id)))
        assertNull(chat(aliceId).single().openedAt)
    }

    @Test fun receiptFromOtherContact_isIgnored() = runBlocking {
        val id = MessageId.random()
        val rowId = insertOutgoing(aliceId, id)
        assertTrue(handler.handle(bob, receipt(id)))
        assertNull(db.messageDao().getById(rowId)!!.openedAt)
    }

    // --- Callback für neue Texte ---

    private fun handlerWithCallback(seen: MutableList<String>) =
        IncomingHandler(db, onNewMessage = { seen += it.alias }, clock = { now })

    @Test fun onNewText_isCalledOncePerNewText() = runBlocking {
        val seen = mutableListOf<String>()
        val h = handlerWithCallback(seen)
        val id = MessageId.random()
        assertTrue(h.handle(alice, text(id)))
        assertEquals(listOf("Alice"), seen)
        assertTrue(h.handle(alice, text(id))) // Duplikat
        assertEquals(listOf("Alice"), seen)
        assertTrue(h.handle(bob, text(MessageId.random())))
        assertEquals(listOf("Alice", "Bob"), seen)
    }

    @Test fun onNewText_isNotCalledForReceiptsUnknownPeersOrGarbage() = runBlocking {
        val seen = mutableListOf<String>()
        val h = handlerWithCallback(seen)
        val id = MessageId.random()
        insertOutgoing(aliceId, id)
        assertTrue(h.handle(alice, receipt(id)))
        assertFalse(h.handle("c".repeat(64), text(MessageId.random())))
        assertFalse(h.handle(alice, byteArrayOf(1, 2, 3)))
        assertTrue(seen.isEmpty())
    }

    @Test fun onNewText_notCalled_whenStoringFails() = runBlocking {
        val seen = mutableListOf<String>()
        val h = handlerWithCallback(seen)
        db.close()
        assertFalse(h.handle(alice, text(MessageId.random())))
        assertTrue(seen.isEmpty())
    }

    @Test fun throwingCallback_doesNotLoseTheMessage() = runBlocking {
        val h = IncomingHandler(db, onNewMessage = { error("notification kaputt") }, clock = { now })
        assertTrue(h.handle(alice, text(MessageId.random())))
        assertEquals(1, chat(aliceId).size)
    }

    // --- Medien ---

    private val mediaDir by lazy { java.io.File(DbTestUtil.context.cacheDir, "media-test-${System.nanoTime()}") }
    private val mediaStore by lazy { de.daffic.peersnap.media.EncryptedMediaStore(mediaDir) }
    private val notified = mutableListOf<String>()
    private fun mediaHandler() = IncomingHandler(db, onNewMessage = { notified += it.alias }, mediaStore = mediaStore, clock = { now })

    @After fun cleanMedia() { mediaDir.deleteRecursively() }

    private fun sha(b: ByteArray) = java.security.MessageDigest.getInstance("SHA-256").digest(b)
    private fun payload(n: Int) = ByteArray(n) { (it * 31).toByte() }

    private fun offerEnv(
        id: ByteArray, plain: ByteArray,
        kind: uniffi.peersnap_core.MediaKind = uniffi.peersnap_core.MediaKind.IMAGE,
        source: uniffi.peersnap_core.MediaSource = uniffi.peersnap_core.MediaSource.CAMERA,
        hash: ByteArray = sha(plain),
    ) = encodeEnvelope(Envelope(id, EnvelopeBody.MediaOffer(kind, source, plain.size.toULong(), hash, 5000u)))

    private fun chunkEnv(id: ByteArray, offset: Int, data: ByteArray) =
        encodeEnvelope(Envelope(MessageId.random(), EnvelopeBody.MediaChunk(id, offset.toULong(), data)))

    private suspend fun transfer(h: IncomingHandler, from: String, id: ByteArray, plain: ByteArray, chunk: Int = 200): List<Boolean> {
        val results = mutableListOf(h.handle(from, offerEnv(id, plain)))
        var pos = 0
        while (pos < plain.size) {
            val n = minOf(chunk, plain.size - pos)
            results += h.handle(from, chunkEnv(id, pos, plain.copyOfRange(pos, pos + n)))
            pos += n
        }
        return results
    }

    @Test fun media_isStoredEncrypted_withMetadata_andAllChunksAreAcked() = runBlocking {
        val h = mediaHandler()
        val id = MessageId.random()
        val plain = payload(1000)
        assertTrue(transfer(h, alice, id, plain).all { it })
        val m = chat(aliceId).single()
        assertEquals(MessageType.IMAGE, m.type)
        assertEquals(de.daffic.peersnap.data.MediaSource.CAMERA, m.source)
        assertEquals(Direction.INCOMING, m.direction)
        assertEquals(MessageStatus.RECEIVED, m.status)
        assertEquals(5000L, m.ttlMillis)
        assertEquals(MessageId.toHex(id), m.messageId)
        assertNull(m.openedAt)
        val back = mediaStore.openStream(de.daffic.peersnap.media.StoredMedia(m.content, m.fileKey!!)).use { it.readBytes() }
        assertTrue(plain.contentEquals(back))
        assertEquals(listOf("Alice"), notified) // genau einmal, erst bei Vollständigkeit
    }

    @Test fun videoFromGallery_keepsKindAndSource() = runBlocking {
        val h = mediaHandler()
        val plain = payload(300)
        val id = MessageId.random()
        assertTrue(h.handle(alice, offerEnv(id, plain, uniffi.peersnap_core.MediaKind.VIDEO, uniffi.peersnap_core.MediaSource.GALLERY)))
        assertTrue(h.handle(alice, chunkEnv(id, 0, plain)))
        val m = chat(aliceId).single()
        assertEquals(MessageType.VIDEO, m.type)
        assertEquals(de.daffic.peersnap.data.MediaSource.GALLERY, m.source)
    }

    @Test fun nothingIsStoredOrNotified_beforeTheMediumIsComplete() = runBlocking {
        val h = mediaHandler()
        val id = MessageId.random()
        val plain = payload(500)
        assertTrue(h.handle(alice, offerEnv(id, plain)))
        assertTrue(h.handle(alice, chunkEnv(id, 0, plain.copyOfRange(0, 200))))
        assertTrue(chat(aliceId).isEmpty())
        assertTrue(notified.isEmpty())
    }

    @Test fun gapInChunks_isNacked() = runBlocking {
        val h = mediaHandler()
        val id = MessageId.random()
        val plain = payload(500)
        h.handle(alice, offerEnv(id, plain))
        assertFalse(h.handle(alice, chunkEnv(id, 200, plain.copyOfRange(200, 400))))
    }

    @Test fun wrongHash_isNacked_andLeavesNoMessageOrFile() = runBlocking {
        val h = mediaHandler()
        val id = MessageId.random()
        val plain = payload(300)
        assertTrue(h.handle(alice, offerEnv(id, plain, hash = sha(byteArrayOf(1)))))
        assertFalse(h.handle(alice, chunkEnv(id, 0, plain)))
        assertTrue(chat(aliceId).isEmpty())
        assertTrue(mediaDir.listFiles().isNullOrEmpty())
        assertTrue(notified.isEmpty())
    }

    @Test fun resendAfterLostFinalAck_isAcked_withoutDuplicate() = runBlocking {
        val h = mediaHandler()
        val id = MessageId.random()
        val plain = payload(400)
        assertTrue(transfer(h, alice, id, plain).all { it })
        assertTrue(transfer(h, alice, id, plain).all { it }) // Sender wiederholt alles
        assertEquals(1, chat(aliceId).size)
        assertEquals(1, notified.size)
        assertEquals(1, mediaDir.listFiles()!!.size)
    }

    @Test fun mediaFromUnknownPeer_isNacked() = runBlocking {
        val h = mediaHandler()
        val id = MessageId.random()
        val plain = payload(100)
        assertFalse(h.handle("c".repeat(64), offerEnv(id, plain)))
        assertFalse(h.handle("c".repeat(64), chunkEnv(id, 0, plain)))
    }

    @Test fun withoutMediaStore_mediaIsNacked() = runBlocking {
        val id = MessageId.random()
        assertFalse(handler.handle(alice, offerEnv(id, payload(10))))
        assertFalse(handler.handle(alice, chunkEnv(id, 0, payload(10))))
    }

    @Test fun sameMediaIdFromTwoContacts_areKeptApart() = runBlocking {
        val h = mediaHandler()
        val id = MessageId.random()
        val a = payload(150)
        val b = ByteArray(150) { 7 }
        assertTrue(transfer(h, alice, id, a).all { it })
        assertTrue(transfer(h, bob, id, b).all { it })
        assertEquals(1, chat(aliceId).size)
        assertEquals(1, chat(bobId).size)
    }

    @Test fun incomingMedium_getsReceiptRetryLikeText() = runBlocking {
        val h = mediaHandler()
        transfer(h, alice, MessageId.random(), payload(100))
        val m = chat(aliceId).single()
        db.messageDao().update(m.copy(openedAt = 50)) // wie nach der Ansicht
        assertEquals(1, db.messageDao().getUnsentReceipts().size)
    }
}
