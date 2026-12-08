package de.daffic.peersnap.ui

import de.daffic.peersnap.ui.viewer.ViewerTexts
import org.junit.Assert.assertEquals
import org.junit.Test

class ViewerTextsTest {
    @Test fun info_withReplay() = assertEquals("Noch 59 min 3 s · 1 Replay übrig", ViewerTexts.info(59 * 60 + 3, 1))

    @Test fun info_lastView() = assertEquals("Noch 12 s · letzte Ansicht", ViewerTexts.info(12, 0))

    @Test fun info_hours() = assertEquals("Noch 23 h 59 min · 1 Replay übrig", ViewerTexts.info(24 * 3600 - 1, 1))

    @Test fun info_negativeTimeIsZero() = assertEquals("Noch 0 s · letzte Ansicht", ViewerTexts.info(-5, 0))

    @Test fun clock_formats() {
        assertEquals("0:00", ViewerTexts.clock(0))
        assertEquals("0:07", ViewerTexts.clock(7_499))
        assertEquals("0:59", ViewerTexts.clock(59_999))
        assertEquals("1:00", ViewerTexts.clock(60_000))
        assertEquals("1:05", ViewerTexts.clock(65_000))
        assertEquals("12:03", ViewerTexts.clock(723_000))
        assertEquals("1:02:03", ViewerTexts.clock(3_723_000))
    }

    @Test fun clock_negativeIsZero() = assertEquals("0:00", ViewerTexts.clock(-1_000))

    @Test fun fraction_basics() {
        assertEquals(0f, ViewerTexts.fraction(0, 1000), 0f)
        assertEquals(0.5f, ViewerTexts.fraction(500, 1000), 0f)
        assertEquals(1f, ViewerTexts.fraction(1000, 1000), 0f)
    }

    @Test fun fraction_clamps_andHandlesUnknownDuration() {
        assertEquals(1f, ViewerTexts.fraction(2000, 1000), 0f)
        assertEquals(0f, ViewerTexts.fraction(-5, 1000), 0f)
        assertEquals(0f, ViewerTexts.fraction(500, 0), 0f)
        assertEquals(0f, ViewerTexts.fraction(500, -1), 0f)
    }
}
