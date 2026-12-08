package de.daffic.peersnap.pairing

/** Kartenseite (HCE): verarbeitet APDUs vom Reader. Reine Logik, ohne Android-Klassen. */
class PairingCardHandler(
    private val ownKey: () -> String?,
    private val onPeerKey: (String) -> Unit,
) {
    private var selected = false

    fun process(apdu: ByteArray): ByteArray {
        val own = ownKey()
        if (PairingApdu.isSelect(apdu)) {
            selected = own != null
            return if (own == null) PairingApdu.SW_UNKNOWN_AID else PairingApdu.SW_OK
        }
        if (!PairingApdu.isExchange(apdu)) return PairingApdu.SW_INS_NOT_SUPPORTED
        if (own == null) return PairingApdu.SW_UNKNOWN_AID
        if (!selected) return PairingApdu.SW_CONDITIONS_NOT_SATISFIED
        val peer = try {
            PairingApdu.parseExchangeCommand(apdu)
        } catch (_: PairingProtocolException) {
            return PairingApdu.SW_WRONG_LENGTH
        }
        if (peer == own.lowercase()) return PairingApdu.SW_CONDITIONS_NOT_SATISFIED
        onPeerKey(peer)
        return PairingApdu.exchangeResponse(own)
    }

    fun onDeactivated() {
        selected = false
    }
}

/** Readerseite: führt SELECT + EXCHANGE über [transceive] aus und liefert den Key der Karte. */
object PairingReader {
    /** @throws PairingProtocolException bei Protokollfehlern; IOException aus [transceive] wird durchgereicht. */
    fun exchange(ownKeyHex: String, transceive: (ByteArray) -> ByteArray): String {
        val exchange = PairingApdu.exchangeCommand(ownKeyHex) // validiert den Key, bevor etwas gesendet wird
        val selectResponse = transceive(PairingApdu.selectCommand())
        if (!selectResponse.contentEquals(PairingApdu.SW_OK)) throw PairingProtocolException("SELECT abgelehnt")
        val peer = PairingApdu.parseExchangeResponse(transceive(exchange))
        if (peer == ownKeyHex.lowercase()) throw PairingProtocolException("Karte liefert den eigenen Key")
        return peer
    }
}
