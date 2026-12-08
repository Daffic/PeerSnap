package de.daffic.peersnap.notification

data class NotificationText(val title: String, val text: String)

/** Reine Logik: was eine Benachrichtigung zeigt und unter welcher ID sie gepostet wird. */
object NotificationContent {
    const val SERVICE_NOTIFICATION_ID = 1
    private const val HIDDEN_SENDER_ID = 1000
    private const val SENDER_ID_BASE = 2000

    private const val GENERIC = "Neue Nachricht"
    private const val APP_NAME = "PeerSnap"

    fun forNewMessage(showSender: Boolean, alias: String): NotificationText =
        NotificationText(if (showSender) alias else APP_NAME, GENERIC)

    /** Version für den gesperrten Bildschirm: nie mit Absender. */
    fun publicVersion(): NotificationText = NotificationText(APP_NAME, GENERIC)

    /**
     * Ohne Absender eine gemeinsame ID (neue ersetzt alte, die Anzahl bleibt unsichtbar),
     * mit Absender eine ID pro Kontakt. Nie die ID des Dienstes.
     */
    fun notificationId(showSender: Boolean, contactId: Long): Int =
        if (showSender) SENDER_ID_BASE + (contactId and 0x3FFFFFFF).toInt() else HIDDEN_SENDER_ID
}
