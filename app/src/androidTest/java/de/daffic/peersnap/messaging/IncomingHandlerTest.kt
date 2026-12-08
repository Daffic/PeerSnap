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
        IncomingHandler(db, onNewText = { seen += it.alias }, clock = { now })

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
        val h = IncomingHandler(db, onNewText = { error("notification kaputt") }, clock = { now })
        assertTrue(h.handle(alice, text(MessageId.random())))
        assertEquals(1, chat(aliceId).size)
    }
}
