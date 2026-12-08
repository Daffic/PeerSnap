package de.daffic.peersnap.media

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class EncryptedDataSourceTest {
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val dir = File(instr.targetContext.cacheDir, "eds-${System.nanoTime()}")
    private val store = EncryptedMediaStore(dir)

    @After fun cleanup() { dir.deleteRecursively() }

    // über mehrere 64-KiB-Segmente, nicht auf Segmentgrenze endend
    private val plain = ByteArray(200_000) { (it * 31 + 7).toByte() }
    private val stored = store.write(ByteArrayInputStream(plain))

    private fun source() = EncryptedDataSource(store, stored)

    private fun readAll(s: EncryptedDataSource, chunk: Int = 4096): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(chunk)
        while (true) {
            val n = s.read(buf, 0, buf.size)
            if (n == C.RESULT_END_OF_INPUT) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    @Test fun readsWholeFile_andReportsItsLength() {
        val s = source()
        assertEquals(200_000L, s.open(DataSpec(Uri.EMPTY)))
        assertArrayEquals(plain, readAll(s))
        s.close()
    }

    @Test fun readsFromPositionAcrossSegments_withBoundedLength() {
        val s = source()
        assertEquals(1000L, s.open(DataSpec(Uri.EMPTY, 70_000, 1000)))
        assertArrayEquals(plain.copyOfRange(70_000, 71_000), readAll(s))
        s.close()
    }

    @Test fun unboundedLength_fromPosition_readsToTheEnd() {
        val s = source()
        assertEquals(200_000L - 150_000, s.open(DataSpec(Uri.EMPTY, 150_000, C.LENGTH_UNSET.toLong())))
        assertArrayEquals(plain.copyOfRange(150_000, 200_000), readAll(s, chunk = 777))
        s.close()
    }

    @Test fun lengthBeyondEnd_isClamped() {
        val s = source()
        assertEquals(100L, s.open(DataSpec(Uri.EMPTY, 199_900, 5000)))
        assertArrayEquals(plain.copyOfRange(199_900, 200_000), readAll(s))
        s.close()
    }

    @Test fun positionAtEnd_yieldsNothing_positionBeyond_throws() {
        val s = source()
        assertEquals(0L, s.open(DataSpec.Builder().setUri(Uri.EMPTY).setPosition(200_000L).build()))
        assertEquals(C.RESULT_END_OF_INPUT, s.read(ByteArray(10), 0, 10))
        s.close()
        val e = assertThrows(DataSourceException::class.java) { source().open(DataSpec.Builder().setUri(Uri.EMPTY).setPosition(200_001L).build()) }
        assertEquals(PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE, e.reason)
    }

    @Test fun zeroLengthRead_returnsZero_andSmallBuffersWork() {
        val s = source()
        s.open(DataSpec(Uri.EMPTY, 10, 50))
        assertEquals(0, s.read(ByteArray(5), 0, 0))
        assertArrayEquals(plain.copyOfRange(10, 60), readAll(s, chunk = 7))
        s.close()
    }

    @Test fun closeIsIdempotent_andSourceCanBeReopened() {
        val s = source()
        s.close()
        s.open(DataSpec(Uri.EMPTY, 0, 10)); s.close(); s.close()
        s.open(DataSpec(Uri.EMPTY, 5, 10))
        assertArrayEquals(plain.copyOfRange(5, 15), readAll(s))
        s.close()
    }

    @Test fun uri_isAvailableWhileOpen_andNullAfterClose() {
        val s = source()
        val uri = Uri.parse("peersnap://media/1")
        s.open(DataSpec(uri))
        assertEquals(uri, s.uri)
        s.close()
        assertNull(s.uri)
    }

    @Test fun wrongKey_failsToOpen() {
        val wrong = StoredMedia(stored.path, "00".repeat(32))
        assertThrows(Exception::class.java) { EncryptedDataSource(store, wrong).also { it.open(DataSpec(Uri.EMPTY)) }.let { readAll(it) } }
    }

    @Test fun exoPlayer_playsAnEncryptedVideo_toTheEnd_withoutPlaintextFile() {
        val encrypted = instr.context.assets.open("small_360p.mp4").use { store.write(it) }
        val done = CountDownLatch(1)
        var error: PlaybackException? = null
        var duration = 0L
        var player: ExoPlayer? = null
        instr.runOnMainSync {
            val p = ExoPlayer.Builder(instr.targetContext).build()
            player = p
            p.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_READY) duration = p.duration
                    if (state == Player.STATE_ENDED) done.countDown()
                }
                override fun onPlayerError(e: PlaybackException) { error = e; done.countDown() }
            })
            p.setMediaSource(ProgressiveMediaSource.Factory(EncryptedDataSource.Factory(store, encrypted)).createMediaSource(MediaItem.fromUri(Uri.EMPTY)))
            p.prepare()
            p.playWhenReady = true
        }
        val finished = done.await(30, TimeUnit.SECONDS)
        instr.runOnMainSync { player?.release() }
        assertNull("Player-Fehler: $error", error)
        assertTrue("Wiedergabe nicht beendet", finished)
        assertTrue("Dauer $duration", duration in 1500..2600)
        // Im Medienverzeichnis liegen nur verschlüsselte Dateien: keine davon beginnt mit einer MP4-Box.
        for (f in dir.listFiles().orEmpty()) {
            assertTrue(f.name, f.inputStream().use { it.readNBytes(12) }.let { String(it, 4, 4, Charsets.US_ASCII) != "ftyp" })
        }
    }
}
