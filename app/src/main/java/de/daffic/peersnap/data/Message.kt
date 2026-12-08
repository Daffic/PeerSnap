package de.daffic.peersnap.data

enum class Direction { INCOMING, OUTGOING }

enum class MessageType { TEXT, IMAGE, VIDEO }

/** Woher ein Medium stammt. Galerie-Medien werden beim Empfänger gekennzeichnet. */
enum class MediaSource { CAMERA, GALLERY }

enum class MessageStatus {
    /** Ausgehend, noch nicht beim Kontakt angekommen (= Postausgang). */
    PENDING,

    /** Ausgehend, Kontakt hat den Empfang bestätigt. */
    DELIVERED,

    /** Eingehend, empfangen. */
    RECEIVED,
}

/**
 * Domänenmodell einer Nachricht. Alle Zeiten sind Epoch-Millisekunden.
 * [content] ist bei Text der Inhalt, bei Medien der Pfad zur verschlüsselten Datei.
 */
data class Message(
    val id: Long = 0,
    val contactId: Long,
    val direction: Direction,
    val type: MessageType,
    val source: MediaSource? = null,
    val status: MessageStatus,
    val content: String,
    val createdAt: Long,
    /** Startzeitpunkt des Timers; null solange nicht geöffnet. */
    val openedAt: Long? = null,
    /** Vom Sender bestimmte Lebensdauer ab dem Öffnen. */
    val ttlMillis: Long,
    val viewCount: Int = 0,
    val retryCount: Int = 0,
    val lastAttemptAt: Long? = null,
)
