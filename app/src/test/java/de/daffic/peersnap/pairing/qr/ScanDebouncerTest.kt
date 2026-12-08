package de.daffic.peersnap.pairing.qr

import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanDebouncerTest {
    private var now = 10_000L
    private val d = ScanDebouncer(2_000) { now }

    @Test fun firstScan_isAccepted() = assertTrue(d.accept("a"))

    @Test fun sameCodeWithinWindow_isIgnored() {
        d.accept("a")
        now += 1_999
        assertFalse(d.accept("a"))
    }

    @Test fun sameCodeAfterWindow_isAcceptedAgain() {
        d.accept("a")
        now += 2_000
        assertTrue(d.accept("a"))
    }

    @Test fun differentCode_isAcceptedImmediately() {
        d.accept("a")
        assertTrue(d.accept("b"))
    }

    @Test fun ignoredScans_doNotExtendTheWindow() {
        d.accept("a")
        now += 1_500; d.accept("a")
        now += 600 // 2100 seit dem ersten akzeptierten
        assertTrue(d.accept("a"))
    }

    @Test fun backAndForth_countsPerLastAcceptedCode() {
        d.accept("a"); d.accept("b")
        assertTrue(d.accept("a")) // zuletzt gemeldet war b
    }

    @Test fun invalidWindow_isRejected() {
        assertThrows(IllegalArgumentException::class.java) { ScanDebouncer(0) }
    }
}
