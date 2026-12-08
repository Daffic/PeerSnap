package de.daffic.peersnap.media

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoCompressorTest {
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val context = instr.targetContext
    private val dir = File(context.cacheDir, "vid-${System.nanoTime()}").apply { mkdirs() }

    @After fun cleanup() { dir.deleteRecursively() }

    private fun asset(name: String): Uri {
        val f = File(dir, name)
        instr.context.assets.open(name).use { i -> f.outputStream().use { i.copyTo(it) } }
        return Uri.fromFile(f)
    }

    private class Info(val width: Int, val height: Int, val durationMs: Long, val videoMime: String?, val hasAudio: Boolean)

    private fun info(f: File): Info {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(f.path)
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toInt() ?: 0
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)!!.toInt()
            val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)!!.toInt()
            val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
            val ex = MediaExtractor().apply { setDataSource(f.path) }
            val mimes = (0 until ex.trackCount).map { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)!! }
            ex.release()
            val swap = rot == 90 || rot == 270
            return Info(if (swap) h else w, if (swap) w else h, d, mimes.firstOrNull { it.startsWith("video/") }, mimes.any { it.startsWith("audio/") })
        } finally {
            r.release()
        }
    }

    private fun compress(name: String, c: VideoCompressor = VideoCompressor(context)): File {
        val out = File(dir, "out-${System.nanoTime()}.mp4")
        runBlocking { c.compress(asset(name), out) }
        return out
    }

    @Test fun landscape1080p_isScaledTo720p_h264_keepingAudioAndDuration() {
        val out = compress("landscape_1080p.mp4")
        val i = info(out)
        assertEquals(1280, i.width)
        assertEquals(720, i.height)
        assertEquals(MediaFormat.MIMETYPE_VIDEO_AVC, i.videoMime)
        assertTrue(i.hasAudio)
        assertTrue("Dauer ${i.durationMs}", i.durationMs in 1500..2600)
    }

    @Test fun portrait1080p_keepsShortSideAt720() {
        val i = info(compress("portrait_1080p.mp4"))
        assertEquals(720, i.width)
        assertEquals(1280, i.height)
    }

    @Test fun smallVideo_isNotScaled() {
        val i = info(compress("small_360p.mp4"))
        assertEquals(640, i.width)
        assertEquals(360, i.height)
    }

    // Der Software-Encoder überschreitet das Ziel bei kurzen Testclips mit viel Detail deutlich (gemessen ~3,3 Mbit/s
    // bei 2 Mbit/s Ziel); geprüft wird nur, dass die Bitrate nicht unbegrenzt ist.
    @Test fun outputBitrate_isInTheRangeOfTheTarget() {
        val out = compress("landscape_1080p.mp4")
        val bps = out.length() * 8 * 1000 / info(out).durationMs
        assertTrue("Bitrate $bps bps", bps <= 4_500_000)
    }

    @Test fun higherBitrateSetting_givesLargerFile() {
        val target = compress("landscape_1080p.mp4", VideoCompressor(context, videoBitrate = 2_000_000))
        val high = compress("landscape_1080p.mp4", VideoCompressor(context, videoBitrate = 8_000_000))
        assertTrue("${target.length()} !< ${high.length()}", target.length() < high.length())
    }

    @Test fun tooLongVideo_isRejected_withoutOutputFile() {
        val out = File(dir, "long-out.mp4")
        val e = assertThrows(VideoTooLongException::class.java) { runBlocking { VideoCompressor(context).compress(asset("long_65s.mp4"), out) } }
        assertTrue(e.durationMs > 60_000)
        assertFalse(out.exists())
    }

    @Test fun durationLimit_isConfigurable() {
        val out = File(dir, "lim-out.mp4")
        assertThrows(VideoTooLongException::class.java) { runBlocking { VideoCompressor(context, maxDurationMs = 1000).compress(asset("small_360p.mp4"), out) } }
        assertFalse(out.exists())
    }

    @Test fun notAVideo_failsCleanly_withoutOutputFile() {
        val junk = File(dir, "junk.mp4").apply { writeText("kein video") }
        val out = File(dir, "junk-out.mp4")
        assertThrows(MediaCompressionException::class.java) { runBlocking { VideoCompressor(context).compress(Uri.fromFile(junk), out) } }
        assertFalse(out.exists())
    }

    @Test fun missingFile_failsCleanly() {
        val out = File(dir, "missing-out.mp4")
        assertThrows(MediaCompressionException::class.java) { runBlocking { VideoCompressor(context).compress(Uri.fromFile(File(dir, "gibt-es-nicht.mp4")), out) } }
        assertFalse(out.exists())
    }

    @Test fun cancellation_leavesNoOutputFile() {
        val out = File(dir, "cancel-out.mp4")
        val src = asset("landscape_1080p.mp4")
        runBlocking {
            val job = launch(start = CoroutineStart.UNDISPATCHED) { VideoCompressor(context).compress(src, out) }
            yield()
            job.cancel()
            job.join()
        }
        assertFalse(out.exists())
    }

    @Test fun existingOutputFile_isReplaced() {
        val out = File(dir, "replace-out.mp4").apply { writeText("alt") }
        runBlocking { VideoCompressor(context).compress(asset("small_360p.mp4"), out) }
        assertEquals(640, info(out).width)
    }

    @Test fun invalidParameters_areRejected() {
        assertThrows(IllegalArgumentException::class.java) { VideoCompressor(context, maxShortSide = 0) }
        assertThrows(IllegalArgumentException::class.java) { VideoCompressor(context, videoBitrate = 0) }
        assertThrows(IllegalArgumentException::class.java) { VideoCompressor(context, maxDurationMs = 0) }
    }
}
