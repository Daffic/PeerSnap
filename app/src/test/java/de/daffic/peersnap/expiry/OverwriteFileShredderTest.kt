package de.daffic.peersnap.expiry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class OverwriteFileShredderTest {
    @get:Rule val tmp = TemporaryFolder()
    private val shredder = OverwriteFileShredder(bufferSize = 1024)

    private fun fileWith(size: Int) = tmp.newFile().apply { writeBytes(ByteArray(size) { 0x7F }) }

    @Test fun overwrite_zeroesWholeFile_keepsLength_smallerThanBuffer() {
        val f = fileWith(100)
        shredder.overwrite(f)
        assertEquals(100L, f.length())
        assertTrue(f.readBytes().all { it == 0.toByte() })
    }

    @Test fun overwrite_zeroesWholeFile_acrossMultipleBuffers() {
        val f = fileWith(1024 * 3 + 17)
        shredder.overwrite(f)
        assertEquals(1024L * 3 + 17, f.length())
        assertTrue(f.readBytes().all { it == 0.toByte() })
    }

    @Test fun overwrite_exactMultipleOfBuffer() {
        val f = fileWith(2048)
        shredder.overwrite(f)
        assertTrue(f.readBytes().all { it == 0.toByte() })
    }

    @Test fun shred_removesFile_andReturnsTrue() {
        val f = fileWith(500)
        assertTrue(shredder.shred(f.path))
        assertFalse(f.exists())
    }

    @Test fun shred_emptyFile_isRemoved() {
        val f = fileWith(0)
        assertTrue(shredder.shred(f.path))
        assertFalse(f.exists())
    }

    @Test fun shred_missingFile_returnsFalse_withoutThrowing() {
        assertFalse(shredder.shred(File(tmp.root, "nope").path))
    }

    @Test fun shred_directory_throwsIOException_andKeepsIt() {
        val dir = tmp.newFolder()
        assertThrows(IOException::class.java) { shredder.shred(dir.path) }
        assertTrue(dir.exists())
    }

    @Test fun invalidBufferSize_isRejected() {
        assertThrows(IllegalArgumentException::class.java) { OverwriteFileShredder(bufferSize = 0) }
    }
}
