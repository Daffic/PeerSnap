package de.daffic.peersnap.messaging

import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.data.DbTestUtil
import de.daffic.peersnap.data.Direction
import de.daffic.peersnap.data.MediaSource
import de.daffic.peersnap.data.MessageStatus
import de.daffic.peersnap.data.MessageType
import de.daffic.peersnap.media.EncryptedMediaStore
import de.daffic.peersnap.media.StoredMedia
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import uniffi.peersnap_core.CoreException
import uniffi.peersnap_core.EnvelopeBody
import uniffi.peersnap_core.decodeEnvelope

/**
 * Sender-Logik für Medien ohne Netzwerk: Der "Draht" ruft direkt Bobs [IncomingHandler] auf und kann gezielt
 * ausfallen (Offline), ein Ack verlieren oder ablehnen. So sind Resume-Fälle deterministisch prüfbar.
 */
class MediaMessengerTest {
    private val keyA = "a".repeat(64)
    private val keyB = "b".repeat(64)
    private val chunk = 100

    private lateinit var dbA: AppDatabase
    private lateinit var dbB: AppDatabase
    private lateinit var dirA: File
    private lateinit var dirB: File
    private lateinit var storeA: EncryptedMediaStore
    private lateinit var storeB: EncryptedMediaStore
    private lateinit var incomingB: IncomingHandler
    private lateinit var messenger: Messenger
    private var bobOnA = 0L
    private var aliceOnB = 0L
    private val clock = AtomicLong(1000)

    // Fehlerinjektion, Zähler über alle Sends seit dem letzten reset()
    private var sends = 0
    private var failBefore = -1      // n-tes Send scheitert, ohne den Empfänger zu erreichen
    private var failAfterDeliver = -1 // n-tes Send erreicht den Empfänger, das Ack geht verloren
    private var rejectAll = false
    private val payloads = mutableListOf<ByteArray>()

    private fun reset() { sends = 0; failBefore = -1; failAfterDeliver = -1; rejectAll = false; payloads.clear() }

    @Before fun setUp() = runBlocking {
        dbA = DbTestUtil.inMemoryDb(); dbB = DbTestUtil.inMemoryDb()
        val base = File(DbTestUtil.context.cacheDir, "mm-${System.nanoTime()}")
        dirA = File(base, "a"); dirB = File(base, "b")
        storeA = EncryptedMediaStore(dirA); storeB = EncryptedMediaStore(dirB)
        bobOnA = dbA.contactDao().insert(DbTestUtil.contact(keyB, "Bob"))
        aliceOnB = dbB.contactDao().insert(DbTestUtil.contact(keyA, "Alice"))
        incomingB = IncomingHandler(dbB, mediaStore = storeB, clock = { clock.incrementAndGet() })
        messenger = Messenger(
            dbA,
            MessageSender { _, payload ->
                val n = sends++
                payloads += payload
                if (n == failBefore) throw CoreException.Offline()
                if (rejectAll) throw CoreException.Rejected()
                val ok = incomingB.handle(keyA, payload)
                if (n == failAfterDeliver) throw CoreException.Offline()
                if (!ok) throw CoreException.Rejected()
            },
            storeA,
            clock = { clock.incrementAndGet() },
            chunkSize = chunk,
        )
    }

    @After fun tearDown() { dbA.close(); dbB.close(); dirA.parentFile?.deleteRecursively() }

    private fun payload(n: Int) = ByteArray(n) { (it * 17 + 3).toByte() }
    private suspend fun enqueue(plain: ByteArray, type: MessageType = MessageType.IMAGE, source: MediaSource = MediaSource.CAMERA) =
        messenger.enqueueMedia(bobOnA, type, source, ByteArrayInputStream(plain))
    private suspend fun rowA(id: Long) = dbA.messageDao().getById(id)!!
    private suspend fun chatB() = dbB.messageDao().observeChat(aliceOnB).first()
    private fun bobContent(m: de.daffic.peersnap.data.Message) =
        storeB.openStream(StoredMedia(m.content, m.fileKey!!)).use { it.readBytes() }
    private fun filesA() = dirA.listFiles()?.toList() ?: emptyList()

    // --- Normalfall ---

    @Test fun delivers_inChunks_withIdenticalContent_andSenderFileIsGone() = runBlocking {
        val plain = payload(1050) // 11 Chunks à 100
        val id = enqueue(plain)
        messenger.flush()
        assertEquals(1 + 11, sends)
        val a = rowA(id)
        assertEquals(MessageStatus.DELIVERED, a.status)
        assertEquals("", a.content)
        assertNull(a.fileKey)
        assertTrue(filesA().isEmpty())
        val b = chatB().single()
        assertEquals(MessageType.IMAGE, b.type)
        assertEquals(a.messageId, b.messageId)
        assertArrayEquals(plain, bobContent(b))
    }

    @Test fun offer_carriesMetadataAndTheMessageId() = runBlocking {
        val plain = payload(250)
        val id = enqueue(plain, MessageType.VIDEO, MediaSource.GALLERY)
        val m = rowA(id)
        messenger.flush()
        val envelope = decodeEnvelope(payloads.first())
        assertEquals(m.messageId, MessageId.toHex(envelope.messageId))
        val offer = envelope.body as EnvelopeBody.MediaOffer
        assertEquals(uniffi.peersnap_core.MediaKind.VIDEO, offer.kind)
        assertEquals(uniffi.peersnap_core.MediaSource.GALLERY, offer.source)
        assertEquals(250uL, offer.totalSize)
        assertArrayEquals(MessageDigest.getInstance("SHA-256").digest(plain), offer.sha256)
        assertEquals(m.ttlMillis.toULong(), offer.ttlMillis)
    }

    @Test fun storedRow_keepsSizeAndHashBeforeSending() = runBlocking {
        val plain = payload(333)
        val m = rowA(enqueue(plain))
        assertEquals(333L, m.mediaSize)
        assertEquals(MessageDigest.getInstance("SHA-256").digest(plain).joinToString("") { "%02x".format(it) }, m.mediaSha256)
        assertEquals(MessageStatus.PENDING, m.status)
        assertEquals(0L, m.sentOffset)
        assertNotNull(m.fileKey)
        assertEquals(1, filesA().size)
    }

    @Test fun chunkBoundaries_areHandled() = runBlocking {
        for (size in listOf(1, 99, 100, 101, 200, 1000)) {
            reset()
            val plain = payload(size)
            enqueue(plain)
            messenger.flush()
            val expectedChunks = (size + chunk - 1) / chunk
            assertEquals("size $size", 1 + expectedChunks, sends)
        }
        val all = chatB()
        assertEquals(6, all.size)
        for (m in all) assertEquals(MessageStatus.RECEIVED, m.status)
    }

    // --- Resume ---

    @Test fun offline_keepsPending_atOffsetZero_andLaterFlushCompletes() = runBlocking {
        val plain = payload(450)
        val id = enqueue(plain)
        failBefore = 0
        assertEquals(0, messenger.flush())
        val a = rowA(id)
        assertEquals(MessageStatus.PENDING, a.status)
        assertEquals(0L, a.sentOffset)
        assertEquals(1, a.retryCount)
        assertEquals(1, filesA().size)
        reset()
        assertEquals(1, messenger.flush())
        assertArrayEquals(plain, bobContent(chatB().single()))
    }

    @Test fun interrupted_resumesFromLastAckedChunk_withoutResendingEarlierOnes() = runBlocking {
        val plain = payload(1050)
        val id = enqueue(plain)
        failBefore = 4 // Offer + 3 Chunks gehen durch, der 4. Chunk fällt aus
        messenger.flush()
        assertEquals(300L, rowA(id).sentOffset)
        assertEquals(1, rowA(id).retryCount)
        reset()
        messenger.flush()
        assertEquals(1 + 8, sends) // Offer + restliche 8 Chunks
        assertEquals(MessageStatus.DELIVERED, rowA(id).status)
        val b = chatB().single()
        assertArrayEquals(plain, bobContent(b))
    }

    @Test fun lostAck_resendsThatChunk_andStillEndsUpIntact() = runBlocking {
        val plain = payload(500)
        val id = enqueue(plain)
        failAfterDeliver = 3 // Offer, Chunk 1, Chunk 2 bestätigt; Chunk 3 kam an, Ack verloren
        messenger.flush()
        assertEquals(200L, rowA(id).sentOffset)
        reset()
        messenger.flush()
        assertEquals(1, chatB().size)
        assertArrayEquals(plain, bobContent(chatB().single()))
        assertEquals(MessageStatus.DELIVERED, rowA(id).status)
    }

    @Test fun receiverLostItsState_senderRestartsFromZero_onNextAttempt() = runBlocking {
        val plain = payload(600)
        val id = enqueue(plain)
        failBefore = 4
        messenger.flush()
        assertEquals(300L, rowA(id).sentOffset)
        // Prozess-Tod beim Empfänger: neue Instanz ohne laufende Übertragung
        incomingB = IncomingHandler(dbB, mediaStore = storeB, clock = { clock.incrementAndGet() })
        reset()
        assertEquals(0, messenger.flush()) // Chunk bei 300 wird wegen der Lücke abgelehnt
        assertEquals(0L, rowA(id).sentOffset)
        assertEquals(MessageStatus.PENDING, rowA(id).status)
        reset()
        assertEquals(1, messenger.flush())
        assertArrayEquals(plain, bobContent(chatB().single()))
    }

    @Test fun rejectedOffer_keepsPending_andCountsAttempt() = runBlocking {
        val id = enqueue(payload(300))
        rejectAll = true
        assertEquals(0, messenger.flush())
        val a = rowA(id)
        assertEquals(MessageStatus.PENDING, a.status)
        assertEquals(1, a.retryCount)
        assertEquals(0L, a.sentOffset)
        assertEquals(1, filesA().size)
    }

    // --- Reihenfolge und Mehrfachsendung ---

    @Test fun textAfterMedia_waitsForTheMedium() = runBlocking {
        enqueue(payload(250))
        val textId = messenger.enqueueText(bobOnA, "danach")
        failBefore = 0
        assertEquals(0, messenger.flush())
        assertEquals(MessageStatus.PENDING, rowA(textId).status)
        assertEquals(0, rowA(textId).retryCount) // Text wurde gar nicht erst versucht
        reset()
        assertEquals(2, messenger.flush())
        val chat = chatB()
        assertEquals(listOf(MessageType.IMAGE, MessageType.TEXT), chat.map { it.type })
    }

    @Test fun twoMedia_areDeliveredInOrder_eachIntact() = runBlocking {
        val p1 = payload(250)
        val p2 = ByteArray(250) { 9 }
        enqueue(p1); enqueue(p2)
        assertEquals(2, messenger.flush())
        val chat = chatB()
        assertArrayEquals(p1, bobContent(chat[0]))
        assertArrayEquals(p2, bobContent(chat[1]))
    }

    @Test fun deliveredMedium_isNotSentAgain() = runBlocking {
        enqueue(payload(250))
        messenger.flush()
        reset()
        assertEquals(0, messenger.flush())
        assertEquals(0, sends)
    }

    @Test fun sendMedia_reportsDelivery() = runBlocking {
        val r = messenger.sendMedia(bobOnA, MessageType.IMAGE, MediaSource.CAMERA, ByteArrayInputStream(payload(120)))
        assertTrue(r.delivered)
        failBefore = 0
        sends = 0
        val r2 = messenger.sendMedia(bobOnA, MessageType.IMAGE, MediaSource.CAMERA, ByteArrayInputStream(payload(120)))
        assertFalse(r2.delivered)
    }

    // --- Eingabe prüfen ---

    @Test fun invalidInput_isRejected_andLeavesNothingBehind(): Unit = runBlocking {
        assertThrows(IllegalArgumentException::class.java) { runBlocking { enqueue(payload(10), type = MessageType.TEXT) } }
        assertThrows(IllegalArgumentException::class.java) { runBlocking { enqueue(ByteArray(0)) } }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { messenger.enqueueMedia(999, MessageType.IMAGE, MediaSource.CAMERA, ByteArrayInputStream(payload(5))) }
        }
        assertTrue(dbA.messageDao().getOutbox().isEmpty())
        assertTrue(filesA().isEmpty())
    }

    @Test fun tooLargeMedium_isRejected_andNoFileRemains(): Unit = runBlocking {
        val endless = object : InputStream() {
            override fun read() = 0
            override fun read(b: ByteArray, off: Int, len: Int): Int { java.util.Arrays.fill(b, off, off + len, 0); return len }
        }
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { messenger.enqueueMedia(bobOnA, MessageType.VIDEO, MediaSource.CAMERA, endless) }
        }
        assertTrue(dbA.messageDao().getOutbox().isEmpty())
        assertTrue(filesA().isEmpty())
    }

    @Test fun mediumExactlyAtTheLimit_isAccepted() = runBlocking {
        // Grenzwert ohne 64 MiB Speicher: Stream liefert exakt MAX_MEDIA_BYTES Nullen
        var left = Messenger.MAX_MEDIA_BYTES
        val exact = object : InputStream() {
            override fun read() = if (left-- > 0) 0 else -1
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (left <= 0) return -1
                val n = minOf(len.toLong(), left).toInt()
                java.util.Arrays.fill(b, off, off + n, 0)
                left -= n
                return n
            }
        }
        val id = messenger.enqueueMedia(bobOnA, MessageType.VIDEO, MediaSource.CAMERA, exact)
        assertEquals(Messenger.MAX_MEDIA_BYTES, rowA(id).mediaSize)
    }

    @Test fun mediaSurvivesAppRestart_viaDatabaseState() = runBlocking {
        val plain = payload(450)
        val id = enqueue(plain)
        failBefore = 3
        messenger.flush()
        assertEquals(200L, rowA(id).sentOffset)
        // Neuer Messenger (Prozess-Neustart): Stand kommt allein aus der DB
        val fresh = Messenger(
            dbA,
            MessageSender { _, p -> if (!incomingB.handle(keyA, p)) throw CoreException.Rejected() },
            storeA, clock = { clock.incrementAndGet() }, chunkSize = chunk,
        )
        assertEquals(1, fresh.flush())
        assertArrayEquals(plain, bobContent(chatB().single()))
    }
}
