package de.daffic.peersnap.notification

import android.app.Notification
import android.app.NotificationManager

/** Kanal der Nachrichten-Benachrichtigungen. Die Wichtigkeit eines bestehenden Kanals lässt sich nicht nachträglich erhöhen. */
object MessageChannel {
    const val ID = "messages_v2"
    const val NAME = "Nachrichten"

    /** Wichtigkeit des Kanals (Android-Konstante); nötig für Ton und Einblendung oben am Bildschirm. */
    const val IMPORTANCE = NotificationManager.IMPORTANCE_HIGH

    /** Frühere Kanäle, die beim Start entfernt werden, damit sie nicht als tote Einstellung stehen bleiben. */
    val LEGACY_IDS = listOf("messages")

    /** Kategorie, damit das System die Meldung als Nachricht behandelt. */
    const val CATEGORY = Notification.CATEGORY_MESSAGE
}
