package de.daffic.peersnap.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ContactTest {
    private fun contact(ttl: Long?) =
        Contact(publicKey = "k", alias = "A", pairedAt = 0, verified = true, ttlMillis = ttl)

    @Test fun effectiveTtl_usesDefault_whenNoOverride() {
        assertEquals(24L, contact(null).effectiveTtl(default = 24L))
    }

    @Test fun effectiveTtl_usesOverride_whenSet() {
        assertEquals(5L, contact(5L).effectiveTtl(default = 24L))
    }
}
