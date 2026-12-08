package de.daffic.peersnap.ui.shell

/** Was gerade offen ist. Alles außer [tab] liegt als Ebene über dem Hauptbildschirm. */
data class NavState(
    val tab: Tab = Tab.CHATS,
    val openChatId: Long? = null,
    val pairing: Boolean = false,
    val capturing: Boolean = false,
    val viewing: Boolean = false,
)

object BackNavigation {
    /**
     * Ergebnis von "Zurück": schließt die oberste Ebene. `null`, wenn es nichts mehr zu schließen gibt
     * (dann verlässt die App den Bildschirm).
     * Reihenfolge von oben nach unten: Medienansicht, Kamera, Pairing, Chat, Einstellungen-Tab.
     */
    fun onBack(s: NavState): NavState? = when {
        s.viewing -> s.copy(viewing = false)
        s.capturing -> s.copy(capturing = false)
        s.pairing -> s.copy(pairing = false)
        s.openChatId != null -> s.copy(openChatId = null)
        s.tab != Tab.CHATS -> s.copy(tab = Tab.CHATS)
        else -> null
    }
}
