package de.daffic.peersnap.applock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockTest {
    private val min = 60_000L
    private var now = 1_000_000L
    private var timeout = 0L
    private val lock = AppLock({ now }, { timeout })
    private val locked get() = lock.locked.value

    private fun cycle(awayMillis: Long) { lock.onBackground(); now += awayMillis; lock.onForeground() }

    @Test fun startsLocked() = assertTrue(locked)

    @Test fun authenticated_unlocks() { lock.authenticated(); assertFalse(locked) }

    @Test fun immediate_locksOnEveryReturn() {
        lock.authenticated()
        cycle(0)
        assertTrue(locked)
    }

    @Test fun timeout_belowThreshold_staysUnlocked() {
        timeout = 5 * min
        lock.authenticated()
        cycle(5 * min - 1)
        assertFalse(locked)
    }

    @Test fun timeout_atThreshold_locks() {
        timeout = 5 * min
        lock.authenticated()
        cycle(5 * min)
        assertTrue(locked)
    }

    @Test fun foregroundWithoutBackground_changesNothing() {
        lock.authenticated()
        lock.onForeground()
        assertFalse(locked)
    }

    @Test fun lockedStaysLocked_untilAuthenticated() {
        cycle(10)
        assertTrue(locked)
        lock.authenticated()
        assertFalse(locked)
    }

    @Test fun timeoutIsReadAtReturn_soSettingChangesApply() {
        timeout = 60 * min
        lock.authenticated()
        lock.onBackground()
        now += 2 * min
        timeout = 0
        lock.onForeground()
        assertTrue(locked)
    }

    @Test fun secondBackground_keepsFirstTimestamp() {
        timeout = 5 * min
        lock.authenticated()
        lock.onBackground()
        now += 4 * min
        lock.onBackground()
        now += 2 * min
        lock.onForeground()
        assertTrue(locked)
    }

    @Test fun authenticated_clearsPendingBackground() {
        timeout = 5 * min
        lock.authenticated()
        lock.onBackground()
        now += 10 * min
        lock.authenticated()
        lock.onForeground()
        assertFalse(locked)
    }

    @Test fun expectReturn_withinGrace_doesNotLock_evenForImmediate() {
        lock.authenticated()
        lock.expectReturn()
        cycle(30_000)
        assertFalse(locked)
    }

    @Test fun expectReturn_isConsumedByOneReturn() {
        lock.authenticated()
        lock.expectReturn()
        cycle(1_000)
        assertFalse(locked)
        cycle(1_000)
        assertTrue(locked)
    }

    @Test fun expectReturn_afterGrace_locksNormally() {
        lock.authenticated()
        lock.expectReturn()
        cycle(AppLock.EXCURSION_GRACE_MILLIS + 1)
        assertTrue(locked)
    }

    @Test fun expectReturn_doesNotUnlockALockedApp() {
        lock.expectReturn()
        cycle(1_000)
        assertTrue(locked)
    }

    @Test fun authenticated_clearsExpectation() {
        lock.authenticated()
        lock.expectReturn()
        lock.authenticated()
        cycle(1_000)
        assertTrue(locked)
    }

    @Test fun lockTimeouts_options() {
        assertEquals(0L, LockTimeouts.DEFAULT)
        assertEquals(LockTimeouts.options.sorted(), LockTimeouts.options)
        assertEquals(0L, LockTimeouts.options.first())
        assertTrue(LockTimeouts.DEFAULT in LockTimeouts.options)
        assertEquals(60 * min, LockTimeouts.options.last())
    }

    @Test fun lockTimeouts_labels() {
        assertEquals("Bei jedem Öffnen", LockTimeouts.label(0))
        assertEquals("Nach 1 Minute", LockTimeouts.label(min))
        assertEquals("Nach 5 Minuten", LockTimeouts.label(5 * min))
        assertEquals("Nach 15 Minuten", LockTimeouts.label(15 * min))
        assertEquals("Nach 1 Stunde", LockTimeouts.label(60 * min))
    }
}
