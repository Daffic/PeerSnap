package de.daffic.peersnap.messaging

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageIdTest {
    @Test fun random_is16Bytes_andDiffers() {
        val a = MessageId.random()
        val b = MessageId.random()
        assertEquals(16, a.size)
        assertTrue(!a.contentEquals(b))
    }

    @Test fun toHex_is32LowercaseChars() {
        val hex = MessageId.toHex(ByteArray(16) { it.toByte() })
        assertEquals("000102030405060708090a0b0c0d0e0f", hex)
    }

    @Test fun hexRoundtrip() {
        val id = MessageId.random()
        assertArrayEquals(id, MessageId.fromHex(MessageId.toHex(id)))
    }

    @Test fun newHex_isUnique_andWellFormed() {
        val a = MessageId.newHex()
        assertEquals(32, a.length)
        assertNotEquals(a, MessageId.newHex())
    }

    @Test fun fromHex_rejectsInvalidInput() {
        for (bad in listOf("", "zz", "00", "0".repeat(31), "0".repeat(33), "G".repeat(32), "A".repeat(32))) {
            assertThrows(bad, IllegalArgumentException::class.java) { MessageId.fromHex(bad) }
        }
    }
}
