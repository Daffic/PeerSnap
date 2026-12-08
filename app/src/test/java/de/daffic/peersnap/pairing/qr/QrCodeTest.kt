package de.daffic.peersnap.pairing.qr

import com.google.zxing.common.BitMatrix
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class QrCodeTest {
    private val payload = QrPayload.encode("ab12".repeat(16))

    /** Rendert die Matrix als Graustufenbild: dunkle Module 0, helle 255. */
    private fun render(m: BitMatrix, scale: Int, stride: Int = m.width * scale): Triple<ByteArray, Int, Int> {
        val w = m.width * scale
        val h = m.height * scale
        val out = ByteArray(stride * h) { 200.toByte() } // Füllbytes hinter der Zeile
        for (y in 0 until h) for (x in 0 until w) out[y * stride + x] = if (m[x / scale, y / scale]) 0 else 255.toByte()
        return Triple(out, w, h)
    }

    private fun rotate90(src: ByteArray, w: Int, h: Int): Triple<ByteArray, Int, Int> {
        val out = ByteArray(w * h)
        for (y in 0 until h) for (x in 0 until w) out[x * h + (h - 1 - y)] = src[y * w + x]
        return Triple(out, h, w)
    }

    @Test fun matrix_isSquare_andHasQuietZone() {
        val m = QrCode.encode(payload)
        assertEquals(m.width, m.height)
        assertTrue(m.width >= 29 + 4)
        for (i in 0 until 2) for (j in 0 until m.width) {
            assertEquals("oben $i,$j", false, m[j, i]); assertEquals("links $i,$j", false, m[i, j])
            assertEquals("unten", false, m[j, m.height - 1 - i]); assertEquals("rechts", false, m[m.width - 1 - i, j])
        }
    }

    @Test fun roundtrip_pristine() {
        val (img, w, h) = render(QrCode.encode(payload), 6)
        assertEquals(payload, QrCode.decode(img, w, h))
    }

    @Test fun roundtrip_lowResolution() {
        val (img, w, h) = render(QrCode.encode(payload), 3)
        assertEquals(payload, QrCode.decode(img, w, h))
    }

    @Test fun roundtrip_withRowStrideLargerThanWidth() {
        val m = QrCode.encode(payload)
        val (img, w, h) = render(m, 5, stride = m.width * 5 + 13)
        assertEquals(payload, QrCode.decode(img, w, h, rowStride = m.width * 5 + 13))
    }

    @Test fun roundtrip_rotated90_likeAPortraitCameraFrame() {
        val (img, w, h) = render(QrCode.encode(payload), 5)
        val (rot, rw, rh) = rotate90(img, w, h)
        assertEquals(payload, QrCode.decode(rot, rw, rh))
    }

    @Test fun roundtrip_withSurroundingBackground() {
        val m = QrCode.encode(payload)
        val (inner, iw, ih) = render(m, 4)
        val w = iw + 200; val h = ih + 120
        val big = ByteArray(w * h) { 235.toByte() }
        for (y in 0 until ih) System.arraycopy(inner, y * iw, big, (y + 60) * w + 100, iw)
        assertEquals(payload, QrCode.decode(big, w, h))
    }

    @Test fun differentTexts_roundtrip() {
        for (text in listOf("a", "peersnap:" + "0".repeat(64), "Umlaute äöü € 123")) {
            val (img, w, h) = render(QrCode.encode(text), 6)
            assertEquals(text, QrCode.decode(img, w, h))
        }
    }

    @Test fun noCode_returnsNull() {
        assertNull(QrCode.decode(ByteArray(200 * 200) { 255.toByte() }, 200, 200))
        assertNull(QrCode.decode(ByteArray(200 * 200), 200, 200))
        val noise = ByteArray(300 * 300).also { Random(7).nextBytes(it) }
        assertNull(QrCode.decode(noise, 300, 300))
    }

    @Test fun tooSmallImage_returnsNull() = assertNull(QrCode.decode(ByteArray(4), 2, 2))

    @Test fun emptyText_isRejected() {
        assertThrows(IllegalArgumentException::class.java) { QrCode.encode("") }
    }

    @Test fun invalidDimensions_areRejected() {
        assertThrows(IllegalArgumentException::class.java) { QrCode.decode(ByteArray(10), 0, 5) }
        assertThrows(IllegalArgumentException::class.java) { QrCode.decode(ByteArray(10), 5, 5, rowStride = 3) }
        assertThrows(IllegalArgumentException::class.java) { QrCode.decode(ByteArray(10), 5, 5) } // Puffer zu klein
    }
}
