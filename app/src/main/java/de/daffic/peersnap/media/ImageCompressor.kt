package de.daffic.peersnap.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

open class MediaCompressionException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Skaliert Bilder auf höchstens [maxSide] Pixel (lange Seite), berücksichtigt die EXIF-Drehung und kodiert als
 * verlustbehaftetes WebP. Das Ergebnis enthält keine Metadaten (z. B. Standort aus Galerie-Fotos).
 */
class ImageCompressor(private val maxSide: Int = DEFAULT_MAX_SIDE, private val quality: Int = DEFAULT_QUALITY) {
    init {
        require(maxSide > 0) { "maxSide muss positiv sein" }
        require(quality in 1..100) { "quality muss in 1..100 liegen" }
    }

    /**
     * [open] liefert bei jedem Aufruf einen neuen Strom (die Quelle wird mehrfach gelesen: Maße, Drehung, Pixel)
     * und wird vom Aufrufer-Code geschlossen, sobald wir fertig sind.
     * @throws MediaCompressionException wenn die Quelle kein lesbares Bild ist
     */
    fun compress(open: () -> InputStream): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            open().use { BitmapFactory.decodeStream(it, null, bounds) }
        } catch (e: IOException) {
            throw MediaCompressionException("Bild nicht lesbar", e)
        }
        val rawW = bounds.outWidth
        val rawH = bounds.outHeight
        if (rawW <= 0 || rawH <= 0) throw MediaCompressionException("Kein lesbares Bild")

        val target = MediaFit.fitLongSide(rawW, rawH, maxSide) // lange Seite ist drehungsunabhängig
        // Grob per Subsampling (spart Speicher), fein per Skalierung.
        var sample = 1
        while (rawW / (sample * 2) >= target.width && rawH / (sample * 2) >= target.height) sample *= 2

        val decoded = try {
            open().use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
        } catch (e: IOException) {
            throw MediaCompressionException("Bild nicht lesbar", e)
        } ?: throw MediaCompressionException("Bild nicht dekodierbar")

        val orientation = try {
            open().use { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
        } catch (e: IOException) {
            ExifInterface.ORIENTATION_NORMAL
        }

        var bitmap = decoded
        if (bitmap.width != target.width || bitmap.height != target.height) {
            bitmap = Bitmap.createScaledBitmap(bitmap, target.width, target.height, true).also { if (it !== decoded) decoded.recycle() }
        }
        orientationMatrix(orientation)?.let { m ->
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, m, true)
            if (rotated !== bitmap) bitmap.recycle()
            bitmap = rotated
        }
        try {
            val out = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, quality, out)) throw MediaCompressionException("WebP-Kodierung fehlgeschlagen")
            return out.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }

    private fun orientationMatrix(orientation: Int): Matrix? {
        val m = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            else -> return null
        }
        return m
    }

    companion object {
        const val DEFAULT_MAX_SIDE = 1920
        const val DEFAULT_QUALITY = 80
    }
}
