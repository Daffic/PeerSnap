package de.daffic.peersnap.media

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.file.Files
import java.security.SecureRandom

class EncryptedMediaStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val store by lazy { EncryptedMediaStore(File(tmp.root, "media")) }
    private val segment = EncryptedMediaStore.SEGMENT_SIZE

    private fun bytes(n: Int) = ByteArray(n).also { SecureRandom().nextBytes(it) }
    private fun write(b: ByteArray) = store.write(ByteArrayInputStream(b))
    private fun readAll(m: StoredMedia) = store.openStream(m).use { it.readBytes() }

    // --- Roundtrip ---

    @Test fun roundtrip_variousSizes() {
        for (n in listOf(0, 1, 100, segment - 1, segment, segment + 1, segment * 3 + 17)) {
            val plain = bytes(n)
            assertArrayEquals("size $n", plain, readAll(write(plain)))
        }
    }

    @Test fun key_isHexOf32Bytes() {
        assertTrue(Regex("[0-9a-f]{64}").matches(write(bytes(10)).key))
    }

    // --- Vertraulichkeit ---

    @Test fun fileOnDisk_isNotPlaintext_andLonger() {
        val marker = "GEHEIMES-BILD-MARKER".repeat(50).toByteArray()
        val m = write(marker)
        val onDisk = File(m.path).readBytes()
        assertTrue(onDisk.size > marker.size)
        assertFalse(String(onDisk, Charsets.ISO_8859_1).contains("GEHEIMES-BILD-MARKER"))
    }

    @Test fun everyWrite_getsOwnKeyAndFile_andDifferentCiphertext() {
        val plain = bytes(500)
        val a = write(plain)
        val b = write(plain)
        assertNotEquals(a.key, b.key)
        assertNotEquals(a.path, b.path)
        assertFalse(File(a.path).readBytes().contentEquals(File(b.path).readBytes()))
    }

    // --- Integrität ---

    @Test fun wrongKey_isRejected() {
        val m = write(bytes(1000))
        val other = write(bytes(10)).key
        assertThrows(IOException::class.java) { readAll(m.copy(key = other)) }
    }

    @Test fun tamperedCiphertext_isRejected() {
        val m = write(bytes(segment * 2))
        val f = File(m.path)
        val data = f.readBytes()
        data[data.size / 2] = (data[data.size / 2].toInt() xor 1).toByte()
        f.writeBytes(data)
        assertThrows(IOException::class.java) { readAll(m) }
    }

    @Test fun truncatedFile_isRejected() {
        val m = write(bytes(segment * 3))
        val f = File(m.path)
        val data = f.readBytes()
        f.writeBytes(data.copyOf(data.size - segment))   // letztes Segment fehlt
        assertThrows(IOException::class.java) { readAll(m) }
    }

    @Test fun fileCopiedToOtherName_isRejected() {
        val m = write(bytes(1000))
        val moved = File(File(m.path).parentFile, "other.enc")
        Files.copy(File(m.path).toPath(), moved.toPath())
        assertThrows(IOException::class.java) { readAll(m.copy(path = moved.path)) }
    }

    // --- Wahlfreier Zugriff ---

    @Test fun seekableChannel_readsRandomRanges() {
        val plain = bytes(segment * 3 + 123)
        val m = write(plain)
        store.openChannel(m).use { ch ->
            assertEquals(plain.size.toLong(), ch.size())
            for ((pos, len) in listOf(0 to 10, segment - 5 to 20, segment * 2 + 7 to 500, plain.size - 3 to 3)) {
                val buf = ByteBuffer.allocate(len)
                ch.position(pos.toLong())
                while (buf.hasRemaining() && ch.read(buf) > 0) { /* weiterlesen */ }
                assertArrayEquals("pos $pos", plain.copyOfRange(pos, pos + len), buf.array())
            }
        }
    }

    // --- Fehlerfälle ---

    @Test fun failingSource_leavesNoFilesBehind() {
        val broken = object : InputStream() {
            var n = 0
            override fun read(): Int = if (n++ < 100) 1 else throw IOException("boom")
        }
        assertThrows(IOException::class.java) { store.write(broken) }
        assertEquals(0, File(tmp.root, "media").list()!!.size)
    }

    @Test fun missingFile_throwsIOException() {
        val m = write(bytes(10))
        File(m.path).delete()
        assertThrows(IOException::class.java) { store.openStream(m) }
    }

    @Test fun invalidKey_isRejected() {
        val m = write(bytes(10))
        assertThrows(IllegalArgumentException::class.java) { store.openStream(m.copy(key = "xyz")) }
        assertThrows(IllegalArgumentException::class.java) { store.openStream(m.copy(key = "ab".repeat(16))) }
    }

    // --- Stückweises Schreiben ---

    private fun mediaDir() = File(tmp.root, "media")
    private fun files() = mediaDir().listFiles()?.map { it.name } ?: emptyList()

    @Test fun writer_chunkedWritesRoundtrip_withVariousChunkSizes() {
        val plain = bytes(segment * 3 + 123)
        for (chunk in listOf(1, 7, 1000, segment - 1, segment, segment + 1, 256 * 1024)) {
            val w = store.openWriter()
            var pos = 0
            while (pos < plain.size) {
                val n = minOf(chunk, plain.size - pos)
                w.write(plain, pos, n)
                pos += n
            }
            assertArrayEquals("chunk $chunk", plain, readAll(w.finish()))
        }
    }

    @Test fun writer_emptyMediumRoundtrips() {
        assertArrayEquals(ByteArray(0), readAll(store.openWriter().finish()))
    }

    @Test fun writer_keepsOnlyAPartFile_untilFinished() {
        val w = store.openWriter()
        w.write(bytes(10))
        assertTrue(files().all { it.endsWith(".part") })
        val media = w.finish()
        assertEquals(listOf(File(media.path).name), files())
    }

    @Test fun writer_abortLeavesNothingBehind_andIsIdempotent() {
        val w = store.openWriter()
        w.write(bytes(segment * 2))
        w.abort()
        w.abort()
        assertTrue(files().isEmpty())
    }

    @Test fun writer_isUnusableAfterFinishOrAbort(): Unit {
        val done = store.openWriter().also { it.write(bytes(3)) }
        done.finish()
        assertThrows(IllegalStateException::class.java) { done.write(bytes(1)) }
        assertThrows(IllegalStateException::class.java) { done.finish() }
        val aborted = store.openWriter().also { it.abort() }
        assertThrows(IllegalStateException::class.java) { aborted.write(bytes(1)) }
        assertThrows(IllegalStateException::class.java) { aborted.finish() }
    }

    @Test fun writer_abortAfterFinishKeepsTheFile() {
        val w = store.openWriter().also { it.write(bytes(5)) }
        val media = w.finish()
        w.abort()
        assertTrue(File(media.path).exists())
    }

    @Test fun writer_eachMediumGetsItsOwnKeyAndFile() {
        val a = store.openWriter().also { it.write(bytes(5)) }.finish()
        val b = store.openWriter().also { it.write(bytes(5)) }.finish()
        assertNotEquals(a.key, b.key)
        assertNotEquals(a.path, b.path)
    }

    @Test fun writer_invalidRangeIsRejected(): Unit {
        val w = store.openWriter()
        assertThrows(IndexOutOfBoundsException::class.java) { w.write(bytes(4), 2, 5) }
        assertThrows(IndexOutOfBoundsException::class.java) { w.write(bytes(4), -1, 2) }
        w.abort()
    }

    @Test fun deletePartials_removesOnlyUnfinishedFiles() {
        val kept = write(bytes(10))
        store.openWriter().also { it.write(bytes(10)) } // bleibt unfertig
        store.openWriter().also { it.write(bytes(10)) }
        assertEquals(2, store.deletePartials())
        assertEquals(listOf(File(kept.path).name), files())
        assertEquals(0, store.deletePartials())
    }

    @Test fun deletePartials_onMissingDirectoryIsZero() {
        assertEquals(0, store.deletePartials())
    }

    @Test fun delete_removesFile_andMissingFileIsNoError() {
        val m = write(bytes(10))
        store.delete(m)
        assertFalse(File(m.path).exists())
        store.delete(m)
    }
}
