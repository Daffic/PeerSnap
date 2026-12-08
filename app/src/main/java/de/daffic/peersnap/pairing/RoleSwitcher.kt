package de.daffic.peersnap.pairing

import kotlin.random.Random

enum class PairingRole { READER, CARD }

data class RoleSlot(val role: PairingRole, val durationMs: Long)

/**
 * Wechselt zwischen Reader und Karte. Zufällige Dauer, damit zwei Geräte nicht dauerhaft
 * im Gleichtakt dieselbe Rolle haben.
 */
class RoleSwitcher(private val random: Random, private val minMs: Long, private val maxMs: Long) {
    init {
        require(minMs > 0 && maxMs >= minMs) { "ungültige Dauer: $minMs..$maxMs" }
    }

    private var last: PairingRole? = null

    fun next(): RoleSlot {
        val role = when (last) {
            null -> if (random.nextBoolean()) PairingRole.READER else PairingRole.CARD
            PairingRole.READER -> PairingRole.CARD
            PairingRole.CARD -> PairingRole.READER
        }
        last = role
        return RoleSlot(role, random.nextLong(minMs, maxMs + 1))
    }
}
