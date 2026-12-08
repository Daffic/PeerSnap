package de.daffic.peersnap.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatRemainingTest {
    @Test fun seconds() { assertEquals("0 s", formatRemaining(0)); assertEquals("59 s", formatRemaining(59)) }
    @Test fun minutes() { assertEquals("1 min 0 s", formatRemaining(60)); assertEquals("59 min 59 s", formatRemaining(3599)) }
    @Test fun hours() { assertEquals("1 h 0 min", formatRemaining(3600)); assertEquals("23 h 59 min", formatRemaining(24 * 3600 - 1)) }
}
