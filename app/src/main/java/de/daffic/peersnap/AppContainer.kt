package de.daffic.peersnap

import de.daffic.peersnap.expiry.ExpiryCleaner

/**
 * Prozessweiter Zugriff auf Objekte, die erst nach dem Entsperren existieren.
 * Wird in Schritt 2.6 beim Entsperren befüllt.
 */
object AppContainer {
    @Volatile
    var cleaner: ExpiryCleaner? = null
}
