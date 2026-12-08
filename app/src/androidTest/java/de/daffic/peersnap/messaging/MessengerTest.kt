package de.daffic.peersnap.messaging

import de.daffic.peersnap.contacts.ContactService
import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.data.DbTestUtil
import de.daffic.peersnap.data.Direction
import de.daffic.peersnap.data.MessagePolicy
import de.daffic.peersnap.data.MessageStatus
import de.daffic.peersnap.data.MessageType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import uniffi.peersnap_core.NetworkMode
import uniffi.peersnap_core.Node
import uniffi.peersnap_core.publicKeyFromSecret
import uniffi.peersnap_core.startNodeWithTimeouts
import java.util.concurrent.atomic.AtomicLong

/** Ende-zu-Ende in einem Prozess: Alice sendet über echte Nodes (LocalOnly) an Bob. */
class MessengerTest {
    private val secretA = ByteArray(32) { 1 }
    private val secretB = ByteArray(32) { 2 }
    private val keyA = publicKeyFromSecret(secretA)
    private val keyB = publicKeyFromSecret(secretB)
    private val clockA = AtomicLong(10_000)
    private val clockB = AtomicLong(20_000)

    private lateinit var dbA: AppDatabase
    private lateinit var dbB: AppDatabase
    private lateinit var nodeA: Node
    private var nodeB: Node? = null
    private lateinit var contactsA: ContactService
    private lateinit var messenger: Messenger
    private var bobOnA = 0L

    private suspend fun startNode(secret: ByteArray, db: AppDatabase, clock: AtomicLong) =
        startNodeWithTimeouts(secret, IncomingHandler(db) { clock.incrementAndGet() }, NetworkMode.LOCAL_ONLY, 1500u, 3000u)

    private fun hint(n: Node) = "127.0.0.1:" + n.localAddrs().first { !it.startsWith("[") }.substringAfterLast(':')

    @Before fun setUp() = runBlocking {
        dbA = DbTestUtil.inMemoryDb(); dbB = DbTestUtil.inMemoryDb()
        nodeA = startNode(secretA, dbA, clockA)
        nodeB = startNode(secretB, dbB, clockB)
        contactsA = ContactService(dbA, nodeA, clock = { 1L })
        bobOnA = contactsA.add(keyB, "Bob")
        ContactService(dbB, nodeB!!, clock = { 1L }).add(keyA, "Alice")
        connect()
        messenger = Messenger(dbA, nodeA, clock = { clockA.incrementAndGet() })
    }

    private fun connect() {
        nodeA.addAddressHint(keyB, hint(nodeB!!))
        nodeB!!.addAddressHint(keyA, hint(nodeA))
    }

    @After fun tearDown() = runBlocking {
        nodeA.shutdown(); nodeB?.shutdown(); dbA.close(); dbB.close()
    }

    private suspend fun chatB() = dbB.messageDao().observeChat(dbB.contactDao().getByPublicKey(keyA)!!.id).first()
    private suspend fun chatA() = dbA.messageDao().observeChat(bobOnA).first()

    @Test fun sendText_deliversEndToEnd_andMarksDelivered() = runBlocking {
        val result = messenger.sendText(bobOnA, "Hallo Bob")
        assertTrue(result.delivered)
        val sent = chatA().single()
        assertEquals(MessageStatus.DELIVERED, sent.status)
        assertEquals(Direction.OUTGOING, sent.direction)
        assertEquals(MessageType.TEXT, sent.type)
        val received = chatB().single()
        assertEquals("Hallo Bob", received.content)
        assertEquals(Direction.INCOMING, received.direction)
        assertEquals(sent.messageId, received.messageId)
    }

    @Test fun defaultTtl_isUsed_whenChatHasNoOverride() = runBlocking {
        messenger.sendText(bobOnA, "x")
        assertEquals(MessagePolicy.DEFAULT_TTL_MILLIS, chatB().single().ttlMillis)
        assertEquals(MessagePolicy.DEFAULT_TTL_MILLIS, chatA().single().ttlMillis)
    }

    @Test fun perChatTtl_overridesDefault() = runBlocking {
        dbA.contactDao().setTtl(bobOnA, 5_000)
        messenger.sendText(bobOnA, "x")
        assertEquals(5_000L, chatB().single().ttlMillis)
    }

    @Test fun invalidInput_isRejected_andNothingQueued() = runBlocking {
        for (bad in listOf("", "   ", "a".repeat(16 * 1024 + 1))) {
            assertThrows(bad.length.toString(), IllegalArgumentException::class.java) {
                runBlocking { messenger.sendText(bobOnA, bad) }
            }
        }
        assertThrows(IllegalArgumentException::class.java) { runBlocking { messenger.sendText(999, "x") } }
        assertTrue(dbA.messageDao().getOutbox().isEmpty())
    }

    @Test fun offlinePeer_keepsMessagePending_andCountsAttempt() = runBlocking {
        nodeB!!.shutdown()
        val result = messenger.sendText(bobOnA, "später")
        assertFalse(result.delivered)
        val m = dbA.messageDao().getById(result.id)!!
        assertEquals(MessageStatus.PENDING, m.status)
        assertEquals(1, m.retryCount)
        assertNotNull(m.lastAttemptAt)
    }

    @Test fun failureStopsThatContactsQueue_toPreserveOrder() = runBlocking {
        nodeB!!.shutdown()
        val ids = (1..3).map { messenger.enqueueText(bobOnA, "m$it") }
        assertEquals(0, messenger.flush())
        val counts = ids.map { dbA.messageDao().getById(it)!!.retryCount }
        assertEquals(listOf(1, 0, 0), counts)
    }

    @Test fun afterPeerReturns_flushDeliversInOrder_exactlyOnce() = runBlocking {
        nodeB!!.shutdown()
        (1..3).forEach { messenger.enqueueText(bobOnA, "m$it") }
        messenger.flush()

        nodeB = startNode(secretB, dbB, clockB)
        nodeB!!.addContact(keyA)   // Kontakt steht in dbB schon; nur die Allow-List des neuen Nodes ist leer
        connect()

        assertEquals(3, messenger.flush())
        assertEquals(listOf("m1", "m2", "m3"), chatB().map { it.content })
        assertEquals(0, messenger.flush())
        assertEquals(3, chatB().size)
        assertTrue(chatA().all { it.status == MessageStatus.DELIVERED })
    }

    @Test fun peerThatDoesNotKnowUs_leavesMessagePending() = runBlocking {
        nodeB!!.removeContact(keyA)
        val result = messenger.sendText(bobOnA, "x")
        assertFalse(result.delivered)
        assertEquals(1, dbA.messageDao().getById(result.id)!!.retryCount)
        assertTrue(chatB().isEmpty())
    }

    @Test fun flush_doesNotTouchAlreadyDelivered_orExpiredMessages() = runBlocking {
        val delivered = messenger.sendText(bobOnA, "ok")
        assertTrue(delivered.delivered)
        val expiredId = dbA.messageDao().insert(
            DbTestUtil.message(bobOnA, createdAt = 1).copy(content = "uralt"),
        )
        clockA.set(1 + MessagePolicy.OUTBOX_MAX_AGE_MILLIS)
        assertEquals(0, messenger.flush())
        assertEquals(0, dbA.messageDao().getById(expiredId)!!.retryCount)
        assertEquals(1, chatB().size)
    }

    @Test fun receiptArrivingBeforeFlush_isNotOverwrittenByDelivery() = runBlocking {
        val id = messenger.enqueueText(bobOnA, "x")
        val m = dbA.messageDao().getById(id)!!
        // Receipt kommt an, bevor flush() das Ack verarbeitet hat.
        dbA.messageDao().update(m.copy(status = MessageStatus.DELIVERED, openedAt = 777))
        messenger.flush()
        val after = dbA.messageDao().getById(id)!!
        assertEquals(777L, after.openedAt)
        assertEquals(MessageStatus.DELIVERED, after.status)
    }

    // --- Öffnen und Receipts ---

    private suspend fun aliceOnB() = dbB.contactDao().getByPublicKey(keyA)!!.id
    private fun messengerB() = Messenger(dbB, nodeB!!, clock = { clockB.incrementAndGet() })

    @Test fun markChatOpened_startsTimer_andSenderLearnsAboutIt() = runBlocking {
        messenger.sendText(bobOnA, "Hallo Bob")
        assertNull(chatA().single().openedAt)

        assertEquals(1, messengerB().markChatOpened(aliceOnB()))

        val atBob = chatB().single()
        assertNotNull(atBob.openedAt)
        assertNotNull(atBob.receiptSentAt)
        val atAlice = chatA().single()
        assertNotNull(atAlice.openedAt)
        assertEquals(MessageStatus.DELIVERED, atAlice.status)
    }

    @Test fun markChatOpened_withNothingToOpen_returnsZero_andSendsNothing() = runBlocking {
        messenger.sendText(bobOnA, "x")
        val mB = messengerB()
        assertEquals(1, mB.markChatOpened(aliceOnB()))
        assertEquals(0, mB.markChatOpened(aliceOnB()))
        // Bobs eigene ausgehende Nachrichten werden nie "geöffnet"
        mB.sendText(aliceOnB(), "Antwort")
        assertEquals(0, mB.markChatOpened(aliceOnB()))
        assertNull(chatB().first { it.direction == Direction.OUTGOING }.openedAt)
    }

    @Test fun receipt_isRetried_whenSenderWasOffline_andNotSentTwice() = runBlocking {
        messenger.sendText(bobOnA, "Hallo")
        nodeA.shutdown()

        val mB = messengerB()
        assertEquals(1, mB.markChatOpened(aliceOnB()))
        assertNotNull(chatB().single().openedAt)          // Timer läuft lokal sofort
        assertNull(chatB().single().receiptSentAt)         // Receipt steht noch aus
        assertEquals(1, dbB.messageDao().getUnsentReceipts().size)

        nodeA = startNode(secretA, dbA, clockA)
        nodeA.addContact(keyB)
        connect()
        mB.flush()

        assertTrue(dbB.messageDao().getUnsentReceipts().isEmpty())
        assertNotNull(chatA().single().openedAt)
        val openedAtAlice = chatA().single().openedAt
        mB.flush()
        assertEquals(openedAtAlice, chatA().single().openedAt)
    }
}
