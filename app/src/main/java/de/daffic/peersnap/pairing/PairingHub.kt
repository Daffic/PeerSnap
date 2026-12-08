package de.daffic.peersnap.pairing

/**
 * Verbindung zwischen [PairingHostApduService] (vom System gestartet) und der laufenden Kopplung.
 * Nur solange ein Handler gesetzt ist (Pairing-Screen offen), antwortet die Karte.
 */
object PairingHub {
    @Volatile
    var handler: PairingCardHandler? = null
}
