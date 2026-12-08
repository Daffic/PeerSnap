package de.daffic.peersnap.chats

import de.daffic.peersnap.data.MessagePolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TtlOptionsTest {
    private val h = 3_600_000L
    private val d = 24 * h

    @Test fun options_areAscending_andContainDefault() {
        assertEquals(TtlOptions.all.sorted(), TtlOptions.all)
        assertEquals(TtlOptions.all.distinct(), TtlOptions.all)
        assertTrue(MessagePolicy.DEFAULT_TTL_MILLIS in TtlOptions.all)
        assertTrue(TtlOptions.all.all { it > 0 })
    }

    @Test fun options_coverShortAndLong() {
        assertEquals(h, TtlOptions.all.first())
        assertEquals(7 * d, TtlOptions.all.last())
    }

    @Test fun label_forEveryOption() {
        assertEquals("1 Stunde", TtlOptions.label(h))
        assertEquals("6 Stunden", TtlOptions.label(6 * h))
        assertEquals("24 Stunden", TtlOptions.label(d))
        assertEquals("3 Tage", TtlOptions.label(3 * d))
        assertEquals("7 Tage", TtlOptions.label(7 * d))
    }

    @Test fun label_unusualValues() {
        assertEquals("90 min", TtlOptions.label(90 * 60_000L))
        assertEquals("36 h", TtlOptions.label(36 * h))
        assertEquals("30 d", TtlOptions.label(30 * d))
    }

    @Test fun label_nonPositive_isDash() {
        assertEquals("–", TtlOptions.label(0))
        assertEquals("–", TtlOptions.label(-5))
    }

    @Test fun menuLabel_usesDefaultWhenNull() {
        assertEquals("Timer: 24 Stunden", TtlOptions.menuLabel(null, d))
        assertEquals("Timer: 7 Tage", TtlOptions.menuLabel(7 * d, d))
    }
}
