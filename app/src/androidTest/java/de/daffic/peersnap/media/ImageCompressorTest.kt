package de.daffic.peersnap.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.ExifInterface
import de.daffic.peersnap.data.DbTestUtil
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FilterInputStream
import java.io.InputStream
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageCompressorTest {
    private val dir = File(DbTestUtil.context.cacheDir, "img-${System.nanoTime()}").apply { mkdirs() }

    @After fun cleanup() { dir.deleteRecursively() }

    /** Oben rot, unten blau, damit Drehung und Inhalt prüfbar sind. */
    private fun halves(w: Int, h: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint()
        p.color = Color.RED; c.drawRect(0f, 0f, w.toFloat(), h / 2f, p)
        p.color = Color.BLUE; c.drawRect(0f, h / 2f, w.toFloat(), h.toFloat(), p)
        return b
    }

    private fun jpeg(bitmap: Bitmap, q: Int = 95): ByteArray =
        ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, q, it) }.toByteArray()

    private fun jpegFileWithExif(bitmap: Bitmap, attrs: Map<String, String>): File {
        val f = File(dir, "in-${System.nanoTime()}.jpg")
        f.writeBytes(jpeg(bitmap))
        ExifInterface(f.path).apply { attrs.forEach { (k, v) -> setAttribute(k, v) }; saveAttributes() }
        return f
    }

    private fun compress(bytes: ByteArray, c: ImageCompressor = ImageCompressor()) = c.compress { ByteArrayInputStream(bytes) }
    private fun decode(webp: ByteArray) = BitmapFactory.decodeByteArray(webp, 0, webp.size)!!
    private fun near(color: Int, expected: Int, tol: Int = 40) =
        Math.abs(Color.red(color) - Color.red(expected)) <= tol &&
            Math.abs(Color.green(color) - Color.green(expected)) <= tol &&
            Math.abs(Color.blue(color) - Color.blue(expected)) <= tol

    @Test fun largeLandscapePhoto_isScaledTo1920_andEncodedAsWebp() {
        val input = jpeg(halves(4000, 3000))
        val out = compress(input)
        assertEquals("RIFF", String(out, 0, 4, Charsets.US_ASCII))
        assertEquals("WEBP", String(out, 8, 4, Charsets.US_ASCII))
        val bmp = decode(out)
        assertEquals(1920, bmp.width)
        assertEquals(1440, bmp.height)
        assertTrue("Ergebnis ${out.size} B nicht kleiner als Original ${input.size} B", out.size < input.size)
    }

    @Test fun portraitPhoto_isScaledByItsLongSide() {
        val bmp = decode(compress(jpeg(halves(3000, 4000))))
        assertEquals(1440, bmp.width)
        assertEquals(1920, bmp.height)
    }

    @Test fun smallImage_isNotUpscaled() {
        val bmp = decode(compress(jpeg(halves(800, 600))))
        assertEquals(800, bmp.width)
        assertEquals(600, bmp.height)
    }

    @Test fun contentIsPreserved_topRedBottomBlue() {
        val bmp = decode(compress(jpeg(halves(4000, 3000))))
        assertTrue(near(bmp.getPixel(bmp.width / 2, bmp.height / 4), Color.RED))
        assertTrue(near(bmp.getPixel(bmp.width / 2, bmp.height * 3 / 4), Color.BLUE))
    }

    @Test fun exifRotation_isApplied() {
        // Rohdaten quer (4000x3000, oben rot), Orientation 6 = 90° im Uhrzeigersinn drehen: wirkt hochkant, rot rechts
        val f = jpegFileWithExif(halves(4000, 3000), mapOf(ExifInterface.TAG_ORIENTATION to ExifInterface.ORIENTATION_ROTATE_90.toString()))
        val bmp = decode(ImageCompressor().compress { FileInputStream(f) })
        assertEquals(1440, bmp.width)
        assertEquals(1920, bmp.height)
        assertTrue(near(bmp.getPixel(bmp.width * 3 / 4, bmp.height / 2), Color.RED))
        assertTrue(near(bmp.getPixel(bmp.width / 4, bmp.height / 2), Color.BLUE))
    }

    @Test fun exifRotation_alsoWorksWithoutScaling() {
        val f = jpegFileWithExif(halves(800, 600), mapOf(ExifInterface.TAG_ORIENTATION to ExifInterface.ORIENTATION_ROTATE_270.toString()))
        val bmp = decode(ImageCompressor().compress { FileInputStream(f) })
        assertEquals(600, bmp.width)
        assertEquals(800, bmp.height)
        // 270° im UZS = 90° gegen den UZS: rot (oben) wandert nach links
        assertTrue(near(bmp.getPixel(bmp.width / 4, bmp.height / 2), Color.RED))
    }

    @Test fun metadataIsStripped_includingLocation() {
        val f = jpegFileWithExif(
            halves(800, 600),
            mapOf(
                ExifInterface.TAG_GPS_LATITUDE to "52/1,31/1,12/1",
                ExifInterface.TAG_GPS_LATITUDE_REF to "N",
                ExifInterface.TAG_GPS_LONGITUDE to "13/1,24/1,36/1",
                ExifInterface.TAG_GPS_LONGITUDE_REF to "E",
                ExifInterface.TAG_MAKE to "TestMake",
            ),
        )
        // Vorbedingung: Original enthält den Standort wirklich
        assertNotNull(ExifInterface(f.path).getAttribute(ExifInterface.TAG_GPS_LATITUDE))
        val out = ImageCompressor().compress { FileInputStream(f) }
        val exif = ExifInterface(ByteArrayInputStream(out))
        assertNull(exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE))
        assertNull(exif.getAttribute(ExifInterface.TAG_GPS_LONGITUDE))
        assertNull(exif.getAttribute(ExifInterface.TAG_MAKE))
        assertTrue(String(out, Charsets.ISO_8859_1).let { !it.contains("TestMake") })
    }

    @Test fun strongDownscale_usesSubsamplingAndStaysCorrect() {
        val bmp = decode(compress(jpeg(halves(4000, 3000)), ImageCompressor(maxSide = 500)))
        assertEquals(500, bmp.width)
        assertEquals(375, bmp.height)
        assertTrue(near(bmp.getPixel(250, 90), Color.RED))
        assertTrue(near(bmp.getPixel(250, 290), Color.BLUE))
    }

    @Test fun pngWithTransparency_isSupported() {
        val src = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888) // komplett transparent
        val png = ByteArrayOutputStream().also { src.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val bmp = decode(compress(png))
        assertEquals(300, bmp.width)
        assertEquals(200, bmp.height)
    }

    @Test fun higherQuality_givesLargerFile() {
        val noisy = Bitmap.createBitmap(1200, 900, Bitmap.Config.ARGB_8888).also { b ->
            val r = java.util.Random(1)
            for (x in 0 until b.width step 3) for (y in 0 until b.height step 3) b.setPixel(x, y, Color.rgb(r.nextInt(256), r.nextInt(256), r.nextInt(256)))
        }
        val input = jpeg(noisy)
        assertTrue(compress(input, ImageCompressor(quality = 95)).size > compress(input, ImageCompressor(quality = 30)).size)
    }

    @Test fun garbageAndEmptyInput_failWithCompressionException(): Unit {
        assertThrows(MediaCompressionException::class.java) { compress(ByteArray(0)) }
        assertThrows(MediaCompressionException::class.java) { compress("das ist kein Bild".toByteArray()) }
        assertThrows(MediaCompressionException::class.java) { compress(jpeg(halves(100, 100)).copyOf(50)) }
    }

    @Test fun everyOpenedStreamIsClosed() {
        var opened = 0
        var closed = 0
        val bytes = jpeg(halves(800, 600))
        ImageCompressor().compress {
            opened++
            object : FilterInputStream(ByteArrayInputStream(bytes)) {
                override fun close() { closed++; super.close() }
            } as InputStream
        }
        assertTrue(opened >= 1)
        assertEquals(opened, closed)
    }

    @Test fun invalidParameters_areRejected(): Unit {
        assertThrows(IllegalArgumentException::class.java) { ImageCompressor(maxSide = 0) }
        assertThrows(IllegalArgumentException::class.java) { ImageCompressor(quality = 0) }
        assertThrows(IllegalArgumentException::class.java) { ImageCompressor(quality = 101) }
    }

    @Test fun sameInput_givesSameOutput() {
        val input = jpeg(halves(1000, 800))
        assertArrayEquals(compress(input), compress(input))
    }
}
