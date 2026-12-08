package de.daffic.peersnap.session

import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.media.EncryptedMediaStore
import de.daffic.peersnap.messaging.Messenger
import de.daffic.peersnap.security.AppSecrets
import uniffi.peersnap_core.Node

sealed interface SessionState {
    /** Gesperrt, noch nichts geöffnet. */
    data object Locked : SessionState

    /** UI muss die Nutzer-Authentifizierung anfordern und danach erneut `unlock()` aufrufen. */
    data object AuthRequired : SessionState

    /** Keine Displaysperre eingerichtet. */
    data object DeviceNotSecure : SessionState

    /** Keystore-Schlüssel dauerhaft ungültig: Daten unlesbar, nur Reset möglich. */
    data object KeyInvalidated : SessionState

    /** Geheimnis oder Datenbank nicht lesbar: nur Reset möglich. */
    data object Corrupted : SessionState

    /** Unerwarteter Fehler beim Start (Cleanup, Netzwerk-Node). Es bleibt nichts offen. */
    data class StartFailed(val reason: String) : SessionState

    class Unlocked(
        val db: AppDatabase,
        val secrets: AppSecrets,
        val node: Node,
        val mediaStore: EncryptedMediaStore? = null,
    ) : SessionState {
        /** Eine gemeinsame Instanz, damit UI und Hintergrunddienst nicht parallel denselben Postausgang senden. */
        val messenger: Messenger = Messenger(db, node, mediaStore)
    }
}
