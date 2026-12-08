package de.daffic.peersnap.pairing

import android.graphics.Bitmap
import de.daffic.peersnap.pairing.qr.QrCode
import de.daffic.peersnap.pairing.qr.QrPayload
import org.junit.Assert.assertEquals
import org.junit.Test

/** Das auf dem Bildschirm gezeigte Bitmap muss ein Scanner wieder lesen können (inkl. Helligkeitsumrechnung). */
class QrBitmapPipelineTest {
    private fun luminanceOf(b: Bitmap): ByteArray {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return ByteArray(px.size) { i ->
            val c = px[i]
            val y = (0.299 * ((c shr 16) and 0xFF) + 0.587 * ((c shr 8) and 0xFF) + 0.114 * (c and 0xFF)).toInt()
            y.toByte()
        }
    }

    @Test fun shownBitmap_isReadable_atSeveralScales() {
        val text = QrPayload.encode("ab12".repeat(16))
        for (scale in listOf(4, 8, 12)) {
            val bmp = de.daffic.peersnap.ui.pairing.QrBitmap.render(QrCode.encode(text), scale)
            assertEquals("scale $scale", text, QrCode.decode(luminanceOf(bmp), bmp.width, bmp.height))
        }
    }
}
