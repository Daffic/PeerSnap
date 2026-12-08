package de.daffic.peersnap.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaFitTest {
    // --- Bilder: lange Seite begrenzen ---

    @Test fun landscapeAndPortrait_areScaledToTheLongSide() {
        assertEquals(Size(1920, 1440), MediaFit.fitLongSide(4000, 3000, 1920))
        assertEquals(Size(1440, 1920), MediaFit.fitLongSide(3000, 4000, 1920))
    }

    @Test fun smallerImages_areNeverUpscaled() {
        assertEquals(Size(800, 600), MediaFit.fitLongSide(800, 600, 1920))
        assertEquals(Size(1920, 1080), MediaFit.fitLongSide(1920, 1080, 1920))
        assertEquals(Size(1, 1), MediaFit.fitLongSide(1, 1, 1920))
    }

    @Test fun aspectRatioIsKept_withRounding() {
        assertEquals(Size(38, 1920), MediaFit.fitLongSide(100, 5000, 1920))
    }

    @Test fun extremeAspect_neverCollapsesToZero() {
        assertEquals(Size(1920, 1), MediaFit.fitLongSide(40_000, 1, 1920))
        assertEquals(Size(1, 1920), MediaFit.fitLongSide(1, 40_000, 1920))
    }

    @Test fun longSideOfResultIsAtMostTheLimit_forManyShapes() {
        for (w in listOf(1, 7, 640, 1921, 4000, 12_000)) for (h in listOf(1, 9, 480, 1919, 3000, 9000)) {
            val s = MediaFit.fitLongSide(w, h, 1920)
            assertTrue("$w x $h -> $s", maxOf(s.width, s.height) <= 1920 && s.width >= 1 && s.height >= 1)
        }
    }

    @Test fun invalidImageInput_isRejected(): Unit {
        for ((w, h, m) in listOf(Triple(0, 10, 100), Triple(10, 0, 100), Triple(-1, 10, 100), Triple(10, 10, 0))) {
            assertThrows("$w,$h,$m", IllegalArgumentException::class.java) { MediaFit.fitLongSide(w, h, m) }
        }
    }

    // --- Video: kurze Seite auf 720 begrenzen ---

    @Test fun landscapeVideo_getsHeight720() {
        assertEquals(720, MediaFit.videoTargetHeight(1920, 1080))
        assertEquals(720, MediaFit.videoTargetHeight(3840, 2160))
    }

    @Test fun portraitVideo_keepsShortSideAt720() {
        assertEquals(1280, MediaFit.videoTargetHeight(1080, 1920))
        assertEquals(1280, MediaFit.videoTargetHeight(2160, 3840))
    }

    @Test fun squareVideo_getsHeight720() {
        assertEquals(720, MediaFit.videoTargetHeight(1080, 1080))
    }

    @Test fun videosAlreadyAtOrBelowTheLimit_areNotScaled() {
        assertNull(MediaFit.videoTargetHeight(1280, 720))
        assertNull(MediaFit.videoTargetHeight(720, 1280))
        assertNull(MediaFit.videoTargetHeight(640, 360))
        assertNull(MediaFit.videoTargetHeight(360, 640))
    }

    @Test fun targetHeight_isEven_forOddAspects() {
        for ((w, h) in listOf(1000 to 1500, 1001 to 1501, 1500 to 1000, 1081 to 1921)) {
            val t = MediaFit.videoTargetHeight(w, h)!!
            assertEquals("$w x $h -> $t", 0, t % 2)
        }
        assertEquals(1080, MediaFit.videoTargetHeight(1000, 1500))
    }

    @Test fun invalidVideoInput_isRejected(): Unit {
        assertThrows(IllegalArgumentException::class.java) { MediaFit.videoTargetHeight(0, 100) }
        assertThrows(IllegalArgumentException::class.java) { MediaFit.videoTargetHeight(100, -1) }
    }
}
