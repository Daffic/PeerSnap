package de.daffic.peersnap.pairing.qr

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.ChecksumException
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.FormatException
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** Erzeugt und liest QR-Codes (ZXing, ohne Google-Dienste). */
object QrCode {
    /** Quadratische Modulmatrix inklusive Ruhezone (2 Module). [text] darf nicht leer sein. */
    fun encode(text: String): BitMatrix {
        require(text.isNotEmpty()) { "Leerer Text" }
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to QUIET_ZONE,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        // Größe 0: ZXing wählt die kleinste Matrix (ein Pixel pro Modul), skaliert wird beim Zeichnen.
        return QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, hints)
    }

    private const val QUIET_ZONE = 2

    /**
     * Liest einen QR-Code aus einem Helligkeitsbild (z. B. der Y-Ebene eines Kameraframes).
     * [rowStride] ist die Bytezahl pro Zeile (kann größer als [width] sein).
     * @return den Text oder `null`, wenn kein lesbarer Code im Bild ist
     */
    fun decode(luminance: ByteArray, width: Int, height: Int, rowStride: Int = width): String? {
        require(width > 0 && height > 0) { "Ungültige Bildgröße" }
        require(rowStride >= width) { "rowStride kleiner als width" }
        require(luminance.size >= rowStride * (height - 1) + width) { "Puffer zu klein" }
        val source = PlanarYUVLuminanceSource(luminance, rowStride, height, 0, 0, width, height, false)
        return try {
            QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)), mapOf(DecodeHintType.TRY_HARDER to true)).text
        } catch (e: NotFoundException) {
            null
        } catch (e: ChecksumException) {
            null
        } catch (e: FormatException) {
            null
        }
    }
}
