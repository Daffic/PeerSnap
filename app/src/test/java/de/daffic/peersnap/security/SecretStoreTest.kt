package de.daffic.peersnap.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SecretStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    /** Fake: XOR statt Keystore, damit die Logik auf der JVM testbar ist. */
    private class XorWrapper(var failWith: Exception? = null) : SecretWrapper {
        override fun wrap(plain: ByteArray) = plain.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        override fun unwrap(blob: ByteArray): ByteArray {
            failWith?.let { throw it }
            return blob.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
        }
    }

    private fun store(w: SecretWrapper = XorWrapper()) = SecretStore(tmp.root, w)

    @Test fun getOrCreate_returnsRequestedSize() {
        assertEquals(32, store().getOrCreate("db", 32).size)
        assertEquals(16, store().getOrCreate("other", 16).size)
    }

    @Test fun getOrCreate_isStable_acrossInstances() {
        val first = store().getOrCreate("db", 32)
        val second = store().getOrCreate("db", 32)
        assertArrayEquals(first, second)
    }

    @Test fun differentNames_giveDifferentSecrets() {
        val s = store()
        assertFalse(s.getOrCreate("db", 32).contentEquals(s.getOrCreate("identity", 32)))
    }

    @Test fun secret_isNotAllZero() {
        assertTrue(store().getOrCreate("db", 32).any { it.toInt() != 0 })
    }

    @Test fun fileOnDisk_doesNotContainPlaintext() {
        val secret = store().getOrCreate("db", 32)
        val onDisk = tmp.root.listFiles()!!.single { it.isFile }.readBytes()
        assertFalse(onDisk.contentEquals(secret))
    }

    @Test fun noTempFilesLeftBehind() {
        store().getOrCreate("db", 32)
        assertEquals(listOf("db.secret"), tmp.root.list()!!.toList())
    }

    @Test fun emptyFile_throwsCorrupted_andIsNotOverwritten() {
        val f = tmp.newFile("db.secret")
        assertThrows(SecretCorruptedException::class.java) { store().getOrCreate("db", 32) }
        assertEquals(0L, f.length())
    }

    @Test fun wrapperFailure_throwsCorrupted() {
        store().getOrCreate("db", 32)
        val broken = XorWrapper(failWith = IllegalStateException("bad tag"))
        assertThrows(SecretCorruptedException::class.java) { store(broken).getOrCreate("db", 32) }
    }

    @Test fun storedWithWrongLength_throwsCorrupted() {
        store().getOrCreate("db", 16)
        assertThrows(SecretCorruptedException::class.java) { store().getOrCreate("db", 32) }
    }

    @Test fun authRequired_isPropagatedUnchanged() {
        store().getOrCreate("db", 32)
        val locked = XorWrapper(failWith = AuthRequiredException(RuntimeException("locked")))
        assertThrows(AuthRequiredException::class.java) { store(locked).getOrCreate("db", 32) }
    }

    @Test fun keyInvalidated_isPropagatedUnchanged() {
        store().getOrCreate("db", 32)
        val dead = XorWrapper(failWith = KeyInvalidatedException(RuntimeException("gone")))
        assertThrows(KeyInvalidatedException::class.java) { store(dead).getOrCreate("db", 32) }
    }

    @Test fun authRequiredDuringCreate_leavesNoFilesBehind_andRetryWorks() {
        val locked = object : SecretWrapper {
            override fun wrap(plain: ByteArray): ByteArray = throw AuthRequiredException()
            override fun unwrap(blob: ByteArray): ByteArray = blob
        }
        assertThrows(AuthRequiredException::class.java) { store(locked).getOrCreate("db", 32) }
        assertEquals(0, tmp.root.list()!!.size)
        assertEquals(32, store().getOrCreate("db", 32).size)
    }

    @Test fun invalidName_isRejected() {
        assertThrows(IllegalArgumentException::class.java) { store().getOrCreate("../evil", 32) }
        assertThrows(IllegalArgumentException::class.java) { store().getOrCreate("", 32) }
    }

    @Test fun nonPositiveSize_isRejected() {
        assertThrows(IllegalArgumentException::class.java) { store().getOrCreate("db", 0) }
    }
}
