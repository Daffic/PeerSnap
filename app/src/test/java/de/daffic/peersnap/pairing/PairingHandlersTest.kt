package de.daffic.peersnap.pairing

import java.io.IOException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingHandlersTest {
    private val keyA = "b7479550e1cab71e914e7baedfbfd39b0e1be50b71000abd15653de04da4de85"
    private val keyB = "2152f8d19b791d24453242e15f2eab6cb7cffa7b6a5ed30097960e069881db12"

    private class Card(own: String?) {
        val received = mutableListOf<String>()
        val handler = PairingCardHandler({ own }, { received += it })
    }

    @Test
    fun `loopback delivers both keys`() {
        val card = Card(keyB)
        val peerKeyAtReader = PairingReader.exchange(keyA) { card.handler.process(it) }
        assertEquals(keyB, peerKeyAtReader)
        assertEquals(listOf(keyA), card.received)
    }

    @Test
    fun `card answers select with ok`() {
        assertArrayEquals(PairingApdu.SW_OK, Card(keyB).handler.process(PairingApdu.selectCommand()))
    }

    @Test
    fun `card without active pairing refuses select and exchange`() {
        val card = Card(null)
        assertArrayEquals(PairingApdu.SW_UNKNOWN_AID, card.handler.process(PairingApdu.selectCommand()))
        assertArrayEquals(PairingApdu.SW_UNKNOWN_AID, card.handler.process(PairingApdu.exchangeCommand(keyA)))
        assertTrue(card.received.isEmpty())
    }

    @Test
    fun `exchange before select is refused`() {
        val card = Card(keyB)
        assertArrayEquals(PairingApdu.SW_CONDITIONS_NOT_SATISFIED, card.handler.process(PairingApdu.exchangeCommand(keyA)))
        assertTrue(card.received.isEmpty())
    }

    @Test
    fun `selection ends on deactivation`() {
        val card = Card(keyB)
        card.handler.process(PairingApdu.selectCommand())
        card.handler.onDeactivated()
        assertArrayEquals(PairingApdu.SW_CONDITIONS_NOT_SATISFIED, card.handler.process(PairingApdu.exchangeCommand(keyA)))
    }

    @Test
    fun `unknown instruction gets 6D00`() {
        val card = Card(keyB)
        card.handler.process(PairingApdu.selectCommand())
        assertArrayEquals(PairingApdu.SW_INS_NOT_SUPPORTED, card.handler.process(byteArrayOf(0x80.toByte(), 0x77, 0, 0, 0)))
        assertArrayEquals(PairingApdu.SW_INS_NOT_SUPPORTED, card.handler.process(byteArrayOf(0x00, 0x01)))
    }

    @Test
    fun `garbage and truncated exchange get 6700 and deliver nothing`() {
        val card = Card(keyB)
        card.handler.process(PairingApdu.selectCommand())
        val good = PairingApdu.exchangeCommand(keyA)
        assertArrayEquals(PairingApdu.SW_WRONG_LENGTH, card.handler.process(good.copyOf(good.size - 1)))
        assertArrayEquals(PairingApdu.SW_WRONG_LENGTH, card.handler.process(good.copyOf().also { it[5] = 0x09 }))
        assertArrayEquals(PairingApdu.SW_INS_NOT_SUPPORTED, card.handler.process(byteArrayOf()))
        assertTrue(card.received.isEmpty())
    }

    @Test
    fun `card refuses its own key`() {
        val card = Card(keyA)
        card.handler.process(PairingApdu.selectCommand())
        assertArrayEquals(PairingApdu.SW_CONDITIONS_NOT_SATISFIED, card.handler.process(PairingApdu.exchangeCommand(keyA)))
        assertTrue(card.received.isEmpty())
    }

    @Test
    fun `reader fails if card refuses select`(): Unit {
        assertThrows(PairingProtocolException::class.java) {
            PairingReader.exchange(keyA) { PairingApdu.SW_UNKNOWN_AID }
        }
    }

    @Test
    fun `reader fails if card answers with own key`(): Unit {
        assertThrows(PairingProtocolException::class.java) {
            PairingReader.exchange(keyA) { cmd ->
                if (PairingApdu.isSelect(cmd)) PairingApdu.SW_OK else PairingApdu.exchangeResponse(keyA)
            }
        }
    }

    @Test
    fun `reader fails on garbage response`(): Unit {
        assertThrows(PairingProtocolException::class.java) {
            PairingReader.exchange(keyA) { cmd -> if (PairingApdu.isSelect(cmd)) PairingApdu.SW_OK else byteArrayOf(1, 2, 3) }
        }
    }

    @Test
    fun `reader propagates io errors`(): Unit {
        assertThrows(IOException::class.java) {
            PairingReader.exchange(keyA) { throw IOException("tag lost") }
        }
    }

    @Test
    fun `reader rejects invalid own key before sending`(): Unit {
        var sent = false
        assertThrows(PairingProtocolException::class.java) {
            PairingReader.exchange("xyz") { sent = true; PairingApdu.SW_OK }
        }
        assertTrue(!sent)
    }
}
