package de.daffic.peersnap.security

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.security.KeyStore
import java.security.GeneralSecurityException

class KeystoreSecretWrapperTest {
    private val alias = "peersnap-test-key"
    private val otherAlias = "peersnap-test-key-2"

    @After fun cleanUp() {
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.apply {
            deleteEntry(alias); deleteEntry(otherAlias)
        }
    }

    private val secret = ByteArray(32) { it.toByte() }

    @Test fun roundtrip() {
        val w = KeystoreSecretWrapper(alias)
        assertArrayEquals(secret, w.unwrap(w.wrap(secret)))
    }

    @Test fun sameInput_givesDifferentBlobs_dueToRandomIv() {
        val w = KeystoreSecretWrapper(alias)
        assertFalse(w.wrap(secret).contentEquals(w.wrap(secret)))
    }

    @Test fun blob_doesNotContainPlaintext() {
        val blob = KeystoreSecretWrapper(alias).wrap(secret)
        assertFalse(String(blob, Charsets.ISO_8859_1).contains(String(secret, Charsets.ISO_8859_1)))
    }

    @Test fun newInstance_sameAlias_canUnwrap_keyPersists() {
        val blob = KeystoreSecretWrapper(alias).wrap(secret)
        assertArrayEquals(secret, KeystoreSecretWrapper(alias).unwrap(blob))
    }

    @Test fun tamperedBlob_isRejected() {
        val w = KeystoreSecretWrapper(alias)
        val blob = w.wrap(secret)
        blob[blob.size - 1] = (blob.last().toInt() xor 1).toByte()
        assertThrows(GeneralSecurityException::class.java) { w.unwrap(blob) }
    }

    @Test fun truncatedBlob_isRejected() {
        val w = KeystoreSecretWrapper(alias)
        assertThrows(GeneralSecurityException::class.java) { w.unwrap(ByteArray(5)) }
    }

    @Test fun otherKey_cannotUnwrap() {
        val blob = KeystoreSecretWrapper(alias).wrap(secret)
        assertThrows(GeneralSecurityException::class.java) { KeystoreSecretWrapper(otherAlias).unwrap(blob) }
    }

    @Test fun key_isNotExportable() {
        KeystoreSecretWrapper(alias).wrap(secret)
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        assertNull(ks.getKey(alias, null).encoded)
    }
}
