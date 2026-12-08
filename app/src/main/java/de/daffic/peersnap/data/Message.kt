package de.daffic.peersnap.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import de.daffic.peersnap.messaging.MessageId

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
@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = Contact::class,
            parentColumns = ["id"],
            childColumns = ["contactId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("contactId"),
        // Entdoppeln: dieselbe Nachricht (Wiederholung nach verlorenem Ack) wird nur einmal gespeichert.
        Index(value = ["contactId", "direction", "messageId"], unique = true),
    ],
)
data class Message(
    @PrimaryKey(autoGenerate = true)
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
    /** Hex-codierter 256-Bit-Schlüssel der verschlüsselten Mediendatei; null bei Text. Löschen der Zeile = Löschen des Schlüssels. */
    val fileKey: String? = null,
    /** Ende-zu-Ende-ID aus dem Envelope (32 Hex-Zeichen); identisch bei Sender und Empfänger. */
    val messageId: String = MessageId.newHex(),
    /** Eingehend: wann das OPENED-Receipt beim Sender angekommen ist; null = noch zu senden (oder nicht geöffnet). */
    val receiptSentAt: Long? = null,
    /** Ausgehende Medien: bereits vom Empfänger bestätigte Bytes (Resume). */
    val sentOffset: Long = 0,
    /** Ausgehende Medien: Größe und SHA-256 (Hex) der gespeicherten Datei, für das MediaOffer. */
    val mediaSize: Long? = null,
    val mediaSha256: String? = null,
)
