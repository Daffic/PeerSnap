package de.daffic.peersnap.pairing

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class PairingApduTest {
    private val keyA = "b7479550e1cab71e914e7baedfbfd39b0e1be50b71000abd15653de04da4de85"
    private val keyB = "2152f8d19b791d24453242e15f2eab6cb7cffa7b6a5ed30097960e069881db12"

    @Test
    fun `select command has iso layout and contains the AID`() {
        val cmd = PairingApdu.selectCommand()
        assertArrayEquals(byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x00), cmd.copyOfRange(0, 4))
        assertEquals(PairingApdu.AID.size, cmd[4].toInt())
        assertArrayEquals(PairingApdu.AID, cmd.copyOfRange(5, 5 + PairingApdu.AID.size))
    }

    @Test
    fun `isSelect accepts own select and rejects others`() {
        assertTrue(PairingApdu.isSelect(PairingApdu.selectCommand()))
        val other = PairingApdu.selectCommand().also { it[5] = 0x00 }
        assertFalse(PairingApdu.isSelect(other))
        assertFalse(PairingApdu.isSelect(PairingApdu.exchangeCommand(keyA)))
        assertFalse(PairingApdu.isSelect(byteArrayOf()))
    }

    @Test
    fun `exchange command roundtrip`() {
        assertEquals(keyA, PairingApdu.parseExchangeCommand(PairingApdu.exchangeCommand(keyA)))
    }

    @Test
    fun `exchange response roundtrip ends with 9000`() {
        val resp = PairingApdu.exchangeResponse(keyB)
        assertArrayEquals(byteArrayOf(0x90.toByte(), 0x00), resp.copyOfRange(resp.size - 2, resp.size))
        assertEquals(keyB, PairingApdu.parseExchangeResponse(resp))
    }

    @Test
    fun `uppercase hex is normalized to lowercase`() {
        assertEquals(keyA, PairingApdu.parseExchangeCommand(PairingApdu.exchangeCommand(keyA.uppercase())))
    }

    @Test
    fun `encoding rejects invalid keys`(): Unit {
        for (bad in listOf("", "abc", keyA.dropLast(2), keyA + "00", "zz" + keyA.drop(2))) {
            assertThrows(PairingProtocolException::class.java) { PairingApdu.exchangeCommand(bad) }
            assertThrows(PairingProtocolException::class.java) { PairingApdu.exchangeResponse(bad) }
        }
    }

    @Test
    fun `parseExchangeCommand rejects malformed input`(): Unit {
        val good = PairingApdu.exchangeCommand(keyA)
        val cases = mapOf(
            "empty" to byteArrayOf(),
            "too short" to good.copyOf(4),
            "truncated" to good.copyOf(good.size - 1),
            "wrong cla" to good.copyOf().also { it[0] = 0x00 },
            "wrong ins" to good.copyOf().also { it[1] = 0x77 },
            "wrong version" to good.copyOf().also { it[5] = 0x02 },
            "wrong lc" to good.copyOf().also { it[4] = (it[4] + 1).toByte() },
            "trailing bytes" to good + byteArrayOf(0x00),
        )
        for ((name, apdu) in cases) {
            assertThrows(name, PairingProtocolException::class.java) { PairingApdu.parseExchangeCommand(apdu) }
        }
    }

    @Test
    fun `parseExchangeResponse rejects error status and malformed input`(): Unit {
        val good = PairingApdu.exchangeResponse(keyB)
        val cases = mapOf(
            "empty" to byteArrayOf(),
            "status only ok" to byteArrayOf(0x90.toByte(), 0x00),
            "unknown aid" to byteArrayOf(0x6A, 0x82.toByte()),
            "wrong status" to good.copyOf().also { it[it.size - 2] = 0x6A },
            "truncated" to good.copyOf(good.size - 3),
            "wrong version" to good.copyOf().also { it[0] = 0x02 },
            "too long" to good + byteArrayOf(0x00),
        )
        for ((name, resp) in cases) {
            assertThrows(name, PairingProtocolException::class.java) { PairingApdu.parseExchangeResponse(resp) }
        }
    }

    @Test
    fun `status words are two bytes`() {
        assertArrayEquals(byteArrayOf(0x6A, 0x82.toByte()), PairingApdu.SW_UNKNOWN_AID)
        assertArrayEquals(byteArrayOf(0x67, 0x00), PairingApdu.SW_WRONG_LENGTH)
        assertArrayEquals(byteArrayOf(0x6D, 0x00), PairingApdu.SW_INS_NOT_SUPPORTED)
    }
}
