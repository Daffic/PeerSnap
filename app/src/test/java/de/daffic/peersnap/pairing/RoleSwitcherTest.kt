package de.daffic.peersnap.pairing

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RoleSwitcherTest {
    @Test
    fun `roles alternate`() {
        val s = RoleSwitcher(Random(1), 100, 300)
        val roles = List(10) { s.next().role }
        for (i in 1 until roles.size) assertNotEquals(roles[i - 1], roles[i])
    }

    @Test
    fun `durations stay within bounds`() {
        val s = RoleSwitcher(Random(2), 100, 300)
        repeat(500) { assertTrue(s.next().durationMs in 100..300) }
    }

    @Test
    fun `min equals max gives fixed duration`() {
        val s = RoleSwitcher(Random(3), 250, 250)
        repeat(5) { assertEquals(250L, s.next().durationMs) }
    }

    @Test
    fun `durations vary`() {
        val s = RoleSwitcher(Random(4), 100, 300)
        assertTrue(List(50) { s.next().durationMs }.toSet().size > 5)
    }

    @Test
    fun `start role is random across seeds`() {
        val first = (0..40).map { RoleSwitcher(Random(it), 100, 300).next().role }.toSet()
        assertEquals(setOf(PairingRole.READER, PairingRole.CARD), first)
    }

    @Test
    fun `same seed is deterministic`() {
        val a = RoleSwitcher(Random(7), 100, 300)
        val b = RoleSwitcher(Random(7), 100, 300)
        repeat(20) { assertEquals(a.next(), b.next()) }
    }

    @Test
    fun `invalid bounds are rejected`(): Unit {
        assertThrows(IllegalArgumentException::class.java) { RoleSwitcher(Random, 0, 100) }
        assertThrows(IllegalArgumentException::class.java) { RoleSwitcher(Random, 300, 100) }
    }
}
