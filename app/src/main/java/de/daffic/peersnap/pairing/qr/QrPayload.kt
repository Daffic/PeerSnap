package de.daffic.peersnap.pairing.qr

import de.daffic.peersnap.data.Contact

/** Inhalt des Pairing-QR-Codes: nur der öffentliche Schlüssel mit Präfix. */
object QrPayload {
    const val PREFIX = "peersnap:"

    fun encode(publicKey: String): String = PREFIX + publicKey.trim().lowercase()

    /** Der Key (klein geschrieben) aus gescanntem Text, oder `null`, wenn es kein PeerSnap-Code ist. */
    fun decode(text: String?): String? {
        val trimmed = text?.trim() ?: return null
        val body = if (trimmed.startsWith(PREFIX, ignoreCase = true)) trimmed.substring(PREFIX.length) else trimmed
        return if (KEY.matches(body)) body.lowercase() else null
    }

    private val KEY = Regex("[0-9a-fA-F]{64}")
}

/** Was ein gescannter Text für die Kopplung bedeutet. */
sealed interface QrScanResult {
    data class Valid(val key: String) : QrScanResult
    data object Invalid : QrScanResult
    data object Own : QrScanResult
    data class Existing(val alias: String) : QrScanResult

    companion object {
        fun classify(text: String?, ownKey: String, contacts: List<Contact>): QrScanResult {
            val key = QrPayload.decode(text) ?: return Invalid
            if (key == ownKey.trim().lowercase()) return Own
            return contacts.firstOrNull { it.publicKey == key }?.let { Existing(it.alias) } ?: Valid(key)
        }
    }
}
