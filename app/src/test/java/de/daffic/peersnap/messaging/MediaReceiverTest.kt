package de.daffic.peersnap.messaging

import de.daffic.peersnap.media.EncryptedMediaStore
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import uniffi.peersnap_core.MediaKind
import uniffi.peersnap_core.MediaSource

class MediaReceiverTest {
    @get:Rule val tmp = TemporaryFolder()
    private val dir by lazy { File(tmp.root, "media") }
    private val store by lazy { EncryptedMediaStore(dir) }

    private val completed = mutableListOf<CompletedMedia>()
    private val stored = mutableSetOf<Pair<Long, String>>()
    private var completeResult = true
    private var completeThrows = false
    private val receiver by lazy {
        MediaReceiver(
            store,
            alreadyStored = { c, id -> (c to id) in stored },
            complete = { m -> if (completeThrows) error("DB kaputt"); if (completeResult) { completed += m; stored += m.contactId to m.mediaId }; completeResult },
        )
    }

    private val id1 = ByteArray(16) { 1 }
    private val id2 = ByteArray(16) { 2 }
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    private fun data(n: Int) = ByteArray(n).also { SecureRandom().nextBytes(it) }
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b)
    private fun offer(plain: ByteArray, sha: ByteArray = sha(plain)) =
        MediaOfferInfo(MediaKind.IMAGE, MediaSource.CAMERA, plain.size.toLong(), sha, 1000)
    private fun parts() = dir.listFiles()?.filter { it.name.endsWith(".part") } ?: emptyList()
    private fun readBack(m: CompletedMedia) = store.openStream(m.stored).use { it.readBytes() }

    private suspend fun sendAll(contact: Long, id: ByteArray, plain: ByteArray, chunk: Int = 100): ChunkResult {
        var last = ChunkResult.REJECTED
        var pos = 0
        while (pos < plain.size) {
            val n = minOf(chunk, plain.size - pos)
            last = receiver.onChunk(contact, id, pos.toLong(), plain.copyOfRange(pos, pos + n))
            pos += n
        }
        return last
    }

    @Test fun fullTransfer_completesOnce_withIntactContent() = runBlocking {
        val plain = data(1050)
        assertTrue(receiver.onOffer(1, id1, offer(plain)))
        assertEquals(ChunkResult.COMPLETED, sendAll(1, id1, plain))
        val m = completed.single()
        assertEquals(1L, m.contactId)
        assertEquals(hex(id1), m.mediaId)
        assertEquals(MediaKind.IMAGE, m.offer.kind)
        assertArrayEquals(plain, readBack(m))
        assertTrue(parts().isEmpty())
    }

    @Test fun onlyTheLastChunkCompletes() = runBlocking {
        val plain = data(300)
        receiver.onOffer(1, id1, offer(plain))
        assertEquals(ChunkResult.ACCEPTED, receiver.onChunk(1, id1, 0, plain.copyOfRange(0, 100)))
        assertEquals(ChunkResult.ACCEPTED, receiver.onChunk(1, id1, 100, plain.copyOfRange(100, 200)))
        assertEquals(ChunkResult.COMPLETED, receiver.onChunk(1, id1, 200, plain.copyOfRange(200, 300)))
    }

    @Test fun singleChunkMediumCompletes() = runBlocking {
        val plain = data(10)
        receiver.onOffer(1, id1, offer(plain))
        assertEquals(ChunkResult.COMPLETED, receiver.onChunk(1, id1, 0, plain))
    }

    @Test fun chunkWithoutOffer_isRejected() = runBlocking {
        assertEquals(ChunkResult.REJECTED, receiver.onChunk(1, id1, 0, data(10)))
        assertTrue(completed.isEmpty())
    }

    @Test fun gap_isRejected_andTransferContinuesWithCorrectOffset() = runBlocking {
        val plain = data(300)
        receiver.onOffer(1, id1, offer(plain))
        receiver.onChunk(1, id1, 0, plain.copyOfRange(0, 100))
        assertEquals(ChunkResult.REJECTED, receiver.onChunk(1, id1, 200, plain.copyOfRange(200, 300)))
        assertEquals(ChunkResult.ACCEPTED, receiver.onChunk(1, id1, 100, plain.copyOfRange(100, 200)))
        assertEquals(ChunkResult.COMPLETED, receiver.onChunk(1, id1, 200, plain.copyOfRange(200, 300)))
        assertArrayEquals(plain, readBack(completed.single()))
    }

    @Test fun duplicateChunk_isAccepted_butWrittenOnlyOnce() = runBlocking {
        val plain = data(300)
        receiver.onOffer(1, id1, offer(plain))
        val c0 = plain.copyOfRange(0, 100)
        assertEquals(ChunkResult.ACCEPTED, receiver.onChunk(1, id1, 0, c0))
        assertEquals(ChunkResult.ACCEPTED, receiver.onChunk(1, id1, 0, c0)) // Ack verloren, Sender wiederholt
        assertEquals(ChunkResult.ACCEPTED, receiver.onChunk(1, id1, 100, plain.copyOfRange(100, 200)))
        assertEquals(ChunkResult.COMPLETED, receiver.onChunk(1, id1, 200, plain.copyOfRange(200, 300)))
        assertArrayEquals(plain, readBack(completed.single()))
    }

    @Test fun partialOverlap_isRejected() = runBlocking {
        val plain = data(300)
        receiver.onOffer(1, id1, offer(plain))
        receiver.onChunk(1, id1, 0, plain.copyOfRange(0, 100))
        assertEquals(ChunkResult.REJECTED, receiver.onChunk(1, id1, 50, plain.copyOfRange(50, 150)))
        assertEquals(ChunkResult.ACCEPTED, receiver.onChunk(1, id1, 100, plain.copyOfRange(100, 200)))
    }

    @Test fun wrongHash_isRejected_andLeavesNothingBehind() = runBlocking {
        val plain = data(250)
        receiver.onOffer(1, id1, offer(plain, sha = sha(data(5))))
        assertEquals(ChunkResult.REJECTED, sendAll(1, id1, plain))
        assertTrue(completed.isEmpty())
        assertTrue(dir.listFiles().isNullOrEmpty())
        // Ein neuer, korrekter Versuch funktioniert
        receiver.onOffer(1, id1, offer(plain))
        assertEquals(ChunkResult.COMPLETED, sendAll(1, id1, plain))
    }

    @Test fun overflowBeyondAnnouncedSize_isRejected_andAbortsTransfer() = runBlocking {
        val plain = data(100)
        receiver.onOffer(1, id1, offer(plain))
        assertEquals(ChunkResult.REJECTED, receiver.onChunk(1, id1, 0, data(101)))
        assertTrue(parts().isEmpty())
        assertEquals(ChunkResult.REJECTED, receiver.onChunk(1, id1, 0, plain)) // Übertragung gibt es nicht mehr
    }

    @Test fun repeatedIdenticalOffer_keepsProgress() = runBlocking {
        val plain = data(300)
        receiver.onOffer(1, id1, offer(plain))
        receiver.onChunk(1, id1, 0, plain.copyOfRange(0, 100))
        assertTrue(receiver.onOffer(1, id1, offer(plain)))
        assertEquals(ChunkResult.ACCEPTED, receiver.onChunk(1, id1, 100, plain.copyOfRange(100, 200)))
    }

    @Test fun offerWithDifferentParameters_restartsTheTransfer() = runBlocking {
        val a = data(300)
        val b = data(400)
        receiver.onOffer(1, id1, offer(a))
        receiver.onChunk(1, id1, 0, a.copyOfRange(0, 100))
        assertTrue(receiver.onOffer(1, id1, offer(b)))
        assertEquals(ChunkResult.REJECTED, receiver.onChunk(1, id1, 100, b.copyOfRange(100, 200)))
        assertEquals(ChunkResult.COMPLETED, sendAll(1, id1, b))
        assertEquals(1, parts().size + completed.size) // keine Reste der ersten Übertragung
    }

    @Test fun newMediaFromSameContact_replacesTheRunningOne() = runBlocking {
        val a = data(300)
        val b = data(200)
        receiver.onOffer(1, id1, offer(a))
        receiver.onChunk(1, id1, 0, a.copyOfRange(0, 100))
        receiver.onOffer(1, id2, offer(b))
        assertEquals(ChunkResult.REJECTED, receiver.onChunk(1, id1, 100, a.copyOfRange(100, 200)))
        assertEquals(ChunkResult.COMPLETED, sendAll(1, id2, b))
        assertTrue(parts().isEmpty())
    }

    @Test fun contactsAreIndependent_evenWithTheSameMediaId() = runBlocking {
        val a = data(200)
        val b = data(200)
        receiver.onOffer(1, id1, offer(a))
        receiver.onOffer(2, id1, offer(b))
        receiver.onChunk(1, id1, 0, a.copyOfRange(0, 100))
        receiver.onChunk(2, id1, 0, b.copyOfRange(0, 100))
        assertEquals(ChunkResult.COMPLETED, receiver.onChunk(2, id1, 100, b.copyOfRange(100, 200)))
        assertEquals(ChunkResult.COMPLETED, receiver.onChunk(1, id1, 100, a.copyOfRange(100, 200)))
        assertArrayEquals(a, readBack(completed.first { it.contactId == 1L }))
        assertArrayEquals(b, readBack(completed.first { it.contactId == 2L }))
    }

    @Test fun alreadyStoredMedium_isAcknowledgedWithoutNewWork() = runBlocking {
        val plain = data(200)
        receiver.onOffer(1, id1, offer(plain))
        sendAll(1, id1, plain)
        assertEquals(1, completed.size)
        // Letztes Ack ging verloren: Sender wiederholt Offer und Chunks
        assertTrue(receiver.onOffer(1, id1, offer(plain)))
        assertEquals(ChunkResult.ACCEPTED, receiver.onChunk(1, id1, 100, plain.copyOfRange(100, 200)))
        assertEquals(1, completed.size)
        assertTrue(parts().isEmpty())
    }

    @Test fun failedCompletion_isRejected_andFileIsDeleted() = runBlocking {
        val plain = data(120)
        completeResult = false
        receiver.onOffer(1, id1, offer(plain))
        assertEquals(ChunkResult.REJECTED, sendAll(1, id1, plain))
        assertTrue(dir.listFiles().isNullOrEmpty())
    }

    @Test fun abortAll_discardsRunningTransfers() = runBlocking {
        val plain = data(300)
        receiver.onOffer(1, id1, offer(plain))
        receiver.onChunk(1, id1, 0, plain.copyOfRange(0, 100))
        receiver.abortAll()
        assertTrue(parts().isEmpty())
        assertEquals(ChunkResult.REJECTED, receiver.onChunk(1, id1, 100, plain.copyOfRange(100, 200)))
    }

    @Test fun invalidMediaIdLength_isRejected() = runBlocking {
        assertTrue(!receiver.onOffer(1, ByteArray(3), offer(data(10))))
        assertEquals(ChunkResult.REJECTED, receiver.onChunk(1, ByteArray(3), 0, data(10)))
    }

    @Test fun negativeOffsetAndEmptyChunk_areRejected() = runBlocking {
        val plain = data(100)
        receiver.onOffer(1, id1, offer(plain))
        assertEquals(ChunkResult.REJECTED, receiver.onChunk(1, id1, -1, data(10)))
        assertEquals(ChunkResult.REJECTED, receiver.onChunk(1, id1, 0, ByteArray(0)))
    }

    @Test fun completionThatThrows_propagates_andDeletesTheFinishedFile(): Unit = runBlocking {
        val plain = data(120)
        completeThrows = true
        receiver.onOffer(1, id1, offer(plain))
        var thrown: Throwable? = null
        try { sendAll(1, id1, plain) } catch (e: IllegalStateException) { thrown = e }
        assertTrue(thrown != null)
        assertTrue(dir.listFiles().isNullOrEmpty())
        // Danach ist der Empfänger wieder nutzbar
        completeThrows = false
        receiver.onOffer(1, id1, offer(plain))
        assertEquals(ChunkResult.COMPLETED, sendAll(1, id1, plain))
    }
}
