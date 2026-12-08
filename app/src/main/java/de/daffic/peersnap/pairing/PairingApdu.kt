package de.daffic.peersnap.pairing

class PairingProtocolException(message: String) : Exception(message)

/**
 * APDU-Format der NFC-Kopplung (ein Tap, beide Keys).
 *
 * Ablauf: Reader sendet SELECT(AID) -> Karte antwortet 9000.
 * Reader sendet EXCHANGE(Version + eigener Key) -> Karte antwortet (Version + Key der Karte) + 9000.
 * Keys sind in der App Hex-Strings (64 Zeichen), auf der Leitung 32 Rohbytes.
 */
object PairingApdu {
    const val VERSION: Byte = 1
    const val KEY_BYTES = 32

    private const val CLA_EXCHANGE = 0x80.toByte()
    private const val INS_EXCHANGE = 0x10.toByte()
    private val SELECT_HEADER = byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x00)
    private val HEX_KEY = Regex("[0-9a-fA-F]{${KEY_BYTES * 2}}")

    /** Proprietäre AID: F0 + "PEERSNAP". */
    val AID: ByteArray = byteArrayOf(0xF0.toByte()) + "PEERSNAP".toByteArray(Charsets.US_ASCII)
    val SW_OK: ByteArray = byteArrayOf(0x90.toByte(), 0x00)
    val SW_UNKNOWN_AID: ByteArray = byteArrayOf(0x6A, 0x82.toByte())
    val SW_WRONG_LENGTH: ByteArray = byteArrayOf(0x67, 0x00)
    val SW_CONDITIONS_NOT_SATISFIED: ByteArray = byteArrayOf(0x69, 0x85.toByte())
    val SW_INS_NOT_SUPPORTED: ByteArray = byteArrayOf(0x6D, 0x00)

    fun selectCommand(): ByteArray = SELECT_HEADER + byteArrayOf(AID.size.toByte()) + AID

    fun isSelect(apdu: ByteArray): Boolean =
        apdu.size >= SELECT_HEADER.size + 1 + AID.size &&
            apdu.copyOfRange(0, SELECT_HEADER.size).contentEquals(SELECT_HEADER) &&
            apdu[4].toInt() == AID.size &&
            apdu.copyOfRange(5, 5 + AID.size).contentEquals(AID)

    fun isExchange(apdu: ByteArray): Boolean =
        apdu.size >= 2 && apdu[0] == CLA_EXCHANGE && apdu[1] == INS_EXCHANGE

    fun exchangeCommand(ownKeyHex: String): ByteArray {
        val payload = payload(ownKeyHex)
        return byteArrayOf(CLA_EXCHANGE, INS_EXCHANGE, 0x00, 0x00, payload.size.toByte()) + payload
    }

    fun parseExchangeCommand(apdu: ByteArray): String {
        if (apdu.size < 5) throw PairingProtocolException("APDU zu kurz")
        if (apdu[0] != CLA_EXCHANGE || apdu[1] != INS_EXCHANGE) throw PairingProtocolException("Unbekanntes Kommando")
        val lc = apdu[4].toInt() and 0xFF
        if (lc != 1 + KEY_BYTES || apdu.size != 5 + lc) throw PairingProtocolException("Falsche Länge")
        return parsePayload(apdu.copyOfRange(5, 5 + lc))
    }

    fun exchangeResponse(ownKeyHex: String): ByteArray = payload(ownKeyHex) + SW_OK

    fun parseExchangeResponse(response: ByteArray): String {
        if (response.size < 2) throw PairingProtocolException("Antwort zu kurz")
        val sw = response.copyOfRange(response.size - 2, response.size)
        if (!sw.contentEquals(SW_OK)) throw PairingProtocolException("Statuswort ${sw.toHex()}")
        return parsePayload(response.copyOfRange(0, response.size - 2))
    }

    private fun payload(keyHex: String): ByteArray {
        if (!HEX_KEY.matches(keyHex)) throw PairingProtocolException("Ungültiger Key")
        return byteArrayOf(VERSION) + keyHex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }

    private fun parsePayload(payload: ByteArray): String {
        if (payload.size != 1 + KEY_BYTES) throw PairingProtocolException("Falsche Länge")
        if (payload[0] != VERSION) throw PairingProtocolException("Version ${payload[0]} nicht unterstützt")
        return payload.copyOfRange(1, payload.size).toHex()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
