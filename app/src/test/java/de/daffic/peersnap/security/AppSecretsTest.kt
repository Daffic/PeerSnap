package de.daffic.peersnap.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppSecretsTest {
    @get:Rule val tmp = TemporaryFolder()

    private object Identity : SecretWrapper {
        override fun wrap(plain: ByteArray) = plain.copyOf()
        override fun unwrap(blob: ByteArray) = blob.copyOf()
    }

    private fun store(w: SecretWrapper = Identity) = SecretStore(tmp.root, w)

    @Test fun load_returns32ByteSecrets_thatDiffer() {
        val s = AppSecrets.load(store())
        assertEquals(32, s.dbPassphrase.size)
        assertEquals(32, s.identitySecret.size)
        assertFalse(s.dbPassphrase.contentEquals(s.identitySecret))
    }

    @Test fun load_isStable() {
        val a = AppSecrets.load(store())
        val b = AppSecrets.load(store())
        assertArrayEquals(a.dbPassphrase, b.dbPassphrase)
        assertArrayEquals(a.identitySecret, b.identitySecret)
    }

    @Test fun load_propagatesAuthRequired() {
        val locked = object : SecretWrapper {
            override fun wrap(plain: ByteArray): ByteArray = throw AuthRequiredException()
            override fun unwrap(blob: ByteArray) = blob
        }
        assertThrows(AuthRequiredException::class.java) { AppSecrets.load(store(locked)) }
    }

    @Test fun wipe_zeroesBothSecrets() {
        val s = AppSecrets(ByteArray(32) { 7 }, ByteArray(32) { 9 })
        s.wipe()
        assertTrue(s.dbPassphrase.all { it == 0.toByte() })
        assertTrue(s.identitySecret.all { it == 0.toByte() })
    }
}
