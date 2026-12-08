package de.daffic.peersnap.applock

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Auswahl und Beschriftung der Zeit, die die App im Hintergrund entsperrt bleibt. */
object LockTimeouts {
    /** Aufsteigend; 0 = bei jedem Öffnen sperren (Standard). */
    val options: List<Long> = listOf(0L, 60_000L, 5 * 60_000L, 15 * 60_000L, 60 * 60_000L)
    const val DEFAULT = 0L

    fun label(millis: Long): String = when (millis) {
        0L -> "Bei jedem Öffnen"
        60_000L -> "Nach 1 Minute"
        60 * 60_000L -> "Nach 1 Stunde"
        else -> "Nach ${millis / 60_000L} Minuten"
    }
}

/**
 * Sperre der Oberfläche. Der Empfang im Hintergrund bleibt davon unberührt: Schlüssel, Datenbank und Verbindung
 * gehören zur Session, nicht zu dieser Sperre. [clock] muss monoton laufen (z. B. elapsedRealtime).
 */
class AppLock(private val clock: () -> Long, private val timeoutMillis: () -> Long) {
    /** Nach dem Prozessstart immer `true`, bis sich der Nutzer ausgewiesen hat. */
    private val _locked = MutableStateFlow(true)
    val locked: StateFlow<Boolean> get() = _locked
    private var backgroundedAt: Long? = null
    private var expectingReturn = false

    /** Der Nutzer hat sich gerade ausgewiesen. */
    @Synchronized
    fun authenticated() {
        _locked.value = false
        backgroundedAt = null
        expectingReturn = false
    }

    /** Die App ist nicht mehr sichtbar. Ein zweiter Aufruf ohne Rückkehr ändert den Zeitpunkt nicht. */
    @Synchronized
    fun onBackground() {
        if (backgroundedAt == null) backgroundedAt = clock()
    }

    /** Die App ist wieder sichtbar: sperrt, wenn sie mindestens die eingestellte Zeit im Hintergrund war. */
    @Synchronized
    fun onForeground() {
        val since = backgroundedAt ?: return
        val away = clock() - since
        val forgiven = expectingReturn && away <= EXCURSION_GRACE_MILLIS
        backgroundedAt = null
        expectingReturn = false
        if (!forgiven && away >= timeoutMillis()) _locked.value = true
    }

    /**
     * Kurzer Ausflug zu einer System-Oberfläche (Fotoauswahl, Berechtigungsdialog): die nächste Rückkehr
     * sperrt nicht, sofern sie innerhalb von [EXCURSION_GRACE_MILLIS] erfolgt.
     */
    @Synchronized
    fun expectReturn() { expectingReturn = true }

    companion object {
        const val EXCURSION_GRACE_MILLIS = 2 * 60_000L
    }
}
