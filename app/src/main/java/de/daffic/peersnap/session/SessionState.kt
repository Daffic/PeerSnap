package de.daffic.peersnap.session

import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.security.AppSecrets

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

    class Unlocked(val db: AppDatabase, val secrets: AppSecrets) : SessionState
}
