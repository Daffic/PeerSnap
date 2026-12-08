package de.daffic.peersnap.media

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.data.DbTestUtil
import de.daffic.peersnap.data.MediaSource
import de.daffic.peersnap.data.MessageStatus
import de.daffic.peersnap.data.MessageType
import de.daffic.peersnap.messaging.MessageSender
import de.daffic.peersnap.messaging.Messenger
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import uniffi.peersnap_core.CoreException

class MediaSenderTest {
    private val instr = InstrumentationRegistry.getInstrumentation()
    private lateinit var db: AppDatabase
    private lateinit var base: File
    private lateinit var storeDir: File
    private lateinit var tempDir: File
    private lateinit var store: EncryptedMediaStore
    private lateinit var sender: MediaSender
    private var contact = 0L

    @Before fun setUp() = runBlocking {
        db = DbTestUtil.inMemoryDb()
        base = File(instr.targetContext.cacheDir, "ms-${System.nanoTime()}").apply { mkdirs() }
        storeDir = File(base, "store"); tempDir = File(base, "tmp").apply { mkdirs() }
        store = EncryptedMediaStore(storeDir)
        // Offline: Nachrichten bleiben im Postausgang, geprüft wird nur, was dort landet.
        val messenger = Messenger(db, MessageSender { _, _ -> throw CoreException.Offline() }, store)
        sender = MediaSender(instr.targetContext, messenger, tempDir)
        contact = db.contactDao().insert(DbTestUtil.contact("b".repeat(64), "Bob"))
    }

    @After fun tearDown() { db.close(); base.deleteRecursively() }

    private fun jpegFile(name: String = "cam.jpg", w: Int = 3000, h: Int = 2000): File {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        val f = File(base, name)
        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        return f
    }

    private fun videoFile(asset: String): File {
        val f = File(base, asset)
        instr.context.assets.open(asset).use { i -> f.outputStream().use { i.copyTo(it) } }
        return f
    }

    private suspend fun outbox() = db.messageDao().getOutbox()
    private fun stored(m: de.daffic.peersnap.data.Message) = store.openStream(StoredMedia(m.content, m.fileKey!!)).use { it.readBytes() }
    private fun leftovers() = tempDir.listFiles()?.toList().orEmpty()

    // --- Bilder ---

    @Test fun image_isCompressedToWebp_andQueuedWithSource() = runBlocking {
        val src = jpegFile()
        val id = sender.enqueueImage(contact, Uri.fromFile(src), MediaSource.GALLERY)
        val m = outbox().single()
        assertEquals(id, m.id)
        assertEquals(MessageType.IMAGE, m.type)
        assertEquals(MediaSource.GALLERY, m.source)
        assertEquals(MessageStatus.PENDING, m.status)
        val bytes = stored(m)
        assertEquals("WEBP", String(bytes, 8, 4, Charsets.US_ASCII))
        assertEquals(bytes.size.toLong(), m.mediaSize)
        assertTrue(src.exists()) // Galerie-Quelle bleibt unangetastet
        assertTrue(leftovers().isEmpty())
    }

    @Test fun cameraImage_sourceIsDeleted_whenRequested() = runBlocking {
        val src = jpegFile()
        sender.enqueueImage(contact, Uri.fromFile(src), MediaSource.CAMERA, deleteInput = true)
        assertEquals(MediaSource.CAMERA, outbox().single().source)
        assertFalse(src.exists())
    }

    @Test fun corruptImage_fails_leavesNoRowNoFile_butStillDeletesCameraSource() = runBlocking {
        val src = File(base, "bad.jpg").apply { writeText("kein bild") }
        assertThrows(MediaCompressionException::class.java) {
            runBlocking { sender.enqueueImage(contact, Uri.fromFile(src), MediaSource.CAMERA, deleteInput = true) }
        }
        assertTrue(outbox().isEmpty())
        assertTrue(storeDir.listFiles().isNullOrEmpty())
        assertFalse(src.exists())
    }

    @Test fun missingImageFile_failsWithCompressionException() = runBlocking {
        assertThrows(MediaCompressionException::class.java) {
            runBlocking { sender.enqueueImage(contact, Uri.fromFile(File(base, "nope.jpg")), MediaSource.GALLERY) }
        }
        assertTrue(outbox().isEmpty())
    }

    @Test fun unknownContact_isRejected_withoutLeftovers() = runBlocking {
        val src = jpegFile()
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { sender.enqueueImage(999, Uri.fromFile(src), MediaSource.GALLERY, deleteInput = true) }
        }
        assertTrue(outbox().isEmpty())
        assertTrue(storeDir.listFiles().isNullOrEmpty())
        assertTrue(leftovers().isEmpty())
        assertFalse(src.exists())
    }

    // --- Videos ---

    @Test fun video_isTranscoded_andQueued_withoutPlaintextLeftovers() = runBlocking {
        val src = videoFile("small_360p.mp4")
        val id = sender.enqueueVideo(contact, Uri.fromFile(src), MediaSource.CAMERA, deleteInput = true)
        val m = outbox().single()
        assertEquals(id, m.id)
        assertEquals(MessageType.VIDEO, m.type)
        assertEquals("ftyp", String(stored(m), 4, 4, Charsets.US_ASCII))
        assertTrue(leftovers().isEmpty())
        assertFalse(src.exists())
    }

    @Test fun tooLongVideo_isRejected_withoutRowOrTemp() = runBlocking {
        val src = videoFile("long_65s.mp4")
        assertThrows(VideoTooLongException::class.java) {
            runBlocking { sender.enqueueVideo(contact, Uri.fromFile(src), MediaSource.GALLERY) }
        }
        assertTrue(outbox().isEmpty())
        assertTrue(leftovers().isEmpty())
        assertTrue(src.exists())
    }

    @Test fun corruptVideo_failsCleanly() = runBlocking {
        val src = File(base, "bad.mp4").apply { writeText("kein video") }
        assertThrows(MediaCompressionException::class.java) {
            runBlocking { sender.enqueueVideo(contact, Uri.fromFile(src), MediaSource.GALLERY) }
        }
        assertTrue(outbox().isEmpty())
        assertTrue(leftovers().isEmpty())
    }

    @Test fun unknownContact_forVideo_leavesNoTemp() = runBlocking {
        val src = videoFile("small_360p.mp4")
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { sender.enqueueVideo(999, Uri.fromFile(src), MediaSource.GALLERY) }
        }
        assertTrue(leftovers().isEmpty())
    }

    // --- Typerkennung ---

    @Test fun kindOf_mapsMimeTypes() {
        assertEquals(MessageType.IMAGE, MediaSender.kindOf("image/jpeg"))
        assertEquals(MessageType.IMAGE, MediaSender.kindOf("image/heic"))
        assertEquals(MessageType.VIDEO, MediaSender.kindOf("video/mp4"))
        assertNull(MediaSender.kindOf("application/pdf"))
        assertNull(MediaSender.kindOf("text/plain"))
        assertNull(MediaSender.kindOf(""))
        assertNull(MediaSender.kindOf(null))
    }

    @Test fun enqueuePicked_withUnknownType_isRejected() = runBlocking {
        // file:// hat keinen vom System bestimmbaren MIME-Typ -> darf nicht geraten werden
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { sender.enqueuePicked(contact, Uri.fromFile(File(base, "x.bin"))) }
        }
        assertTrue(outbox().isEmpty())
    }
}
