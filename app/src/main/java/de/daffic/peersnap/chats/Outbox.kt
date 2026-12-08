package de.daffic.peersnap.chats

import de.daffic.peersnap.data.Contact
import de.daffic.peersnap.data.Direction
import de.daffic.peersnap.data.Message
import de.daffic.peersnap.data.MessagePolicy
import de.daffic.peersnap.data.MessageStatus
import de.daffic.peersnap.data.MessageType

/** Eine noch nicht zugestellte ausgehende Nachricht, aufbereitet für die Postausgang-Ansicht. */
data class OutboxItem(
    val id: Long,
    val alias: String,
    val type: MessageType,
    /** Nur bei Text: Anfang des Inhalts (höchstens [Outbox.PREVIEW_LENGTH] Zeichen plus "…" wenn gekürzt, Zeilenumbrüche als Leerzeichen). */
    val textPreview: String?,
    val waitingMillis: Long,
    /** Wann die Nachricht verworfen wird, wenn sie bis dahin nicht ankommt. */
    val expiresInMillis: Long,
    /** Nur bei Medien mit bekannter Größe: 0..100. */
    val progressPercent: Int?,
    val attempts: Int,
)

object Outbox {
    const val PREVIEW_LENGTH = 40

    /** Älteste zuerst. Nur ausgehende, nicht zugestellte Nachrichten bekannter Kontakte. */
    fun build(contacts: List<Contact>, messages: List<Message>, now: Long): List<OutboxItem> {
        val byId = contacts.associateBy { it.id }
        return messages
            .filter { it.direction == Direction.OUTGOING && it.status == MessageStatus.PENDING }
            .sortedWith(compareBy({ it.createdAt }, { it.id }))
            .mapNotNull { m ->
                val contact = byId[m.contactId] ?: return@mapNotNull null
                OutboxItem(
                    id = m.id,
                    alias = contact.alias,
                    type = m.type,
                    textPreview = if (m.type == MessageType.TEXT) preview(m.content) else null,
                    waitingMillis = (now - m.createdAt).coerceAtLeast(0),
                    expiresInMillis = (m.createdAt + MessagePolicy.OUTBOX_MAX_AGE_MILLIS - now).coerceAtLeast(0),
                    progressPercent = m.mediaSize?.takeIf { it > 0 }?.let { ((m.sentOffset * 100) / it).toInt().coerceIn(0, 100) },
                    attempts = m.retryCount,
                )
            }
    }

    private fun preview(content: String): String {
        val flat = content.replace(Regex("\\s*\\n\\s*"), " ").trim()
        return if (flat.length > PREVIEW_LENGTH) flat.take(PREVIEW_LENGTH) + "…" else flat
    }
}

/** Anzeigetexte der Postausgang-Ansicht. */
object OutboxTexts {
    /** "Foto", "Video" oder der Textanfang. */
    fun title(i: OutboxItem): String = when (i.type) {
        MessageType.TEXT -> i.textPreview.orEmpty()
        MessageType.IMAGE -> "Foto"
        MessageType.VIDEO -> "Video"
    }

    /** "seit 5 min", "seit 2 h", "seit 3 Tagen" (ab 1 Tag; "seit 1 Tag"); unter 1 min "gerade eben". */
    fun waiting(millis: Long): String = when {
        millis < MIN -> "gerade eben"
        else -> "seit " + span(millis)
    }

    /** "verfällt in 29 Tagen", "verfällt in 5 h", "verfällt in 10 min"; abgelaufen: "läuft gleich ab". */
    fun expiry(millis: Long): String = if (millis < MIN) "läuft gleich ab" else "verfällt in " + span(millis)

    /** Kopfzeile: "Alles zugestellt", "1 Nachricht wartet", "3 Nachrichten warten". */
    fun summary(count: Int): String = when (count) {
        0 -> "Alles zugestellt"
        1 -> "1 Nachricht wartet"
        else -> "$count Nachrichten warten"
    }

    private const val MIN = 60_000L
    private const val HOUR = 60 * MIN
    private const val DAY = 24 * HOUR

    private fun span(millis: Long): String = when {
        millis >= DAY -> (millis / DAY).let { if (it == 1L) "1 Tag" else "$it Tagen" }
        millis >= HOUR -> "${millis / HOUR} h"
        else -> "${millis / MIN} min"
    }
}
