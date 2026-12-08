package de.daffic.peersnap.chats

import de.daffic.peersnap.data.Direction
import de.daffic.peersnap.data.MediaSource
import de.daffic.peersnap.data.Message
import de.daffic.peersnap.data.MessagePolicy
import de.daffic.peersnap.data.MessageStatus
import de.daffic.peersnap.data.MessageType

enum class MediaAction { VIEW, REPLAY }

/** Eine Blase im Chat. [outgoing] = rechts, sonst links. Enthält keine Dateipfade oder Schlüssel. */
data class BubbleModel(
    val id: Long,
    val outgoing: Boolean,
    val type: MessageType,
    /** Nur bei Text. */
    val text: String?,
    /** Nur bei Medien, z. B. "Foto" oder "Video · aus Galerie". */
    val mediaLabel: String?,
    val action: MediaAction?,
    /** Nur bei ausgehenden Nachrichten. */
    val status: String?,
)

object ChatBubbles {
    /** Sichtbare Blasen in zeitlicher Reihenfolge; abgelaufene Nachrichten fehlen. */
    fun build(messages: List<Message>, now: Long): List<BubbleModel> =
        messages
            .filterNot { MessagePolicy.isExpired(it, now) }
            .sortedWith(compareBy({ it.createdAt }, { it.id }))
            .map { toBubble(it, now) }

    private fun toBubble(m: Message, now: Long): BubbleModel {
        val outgoing = m.direction == Direction.OUTGOING
        val isMedia = m.type != MessageType.TEXT
        val label = if (isMedia) {
            (if (m.type == MessageType.IMAGE) "Foto" else "Video") +
                if (!outgoing && m.source == MediaSource.GALLERY) " · aus Galerie" else ""
        } else {
            null
        }
        val action = if (!outgoing && isMedia && MessagePolicy.canView(m, now)) {
            if (m.viewCount == 0) MediaAction.VIEW else MediaAction.REPLAY
        } else {
            null
        }
        val status = if (!outgoing) {
            null
        } else {
            when {
                m.openedAt != null -> if (isMedia) "Geöffnet" else "Gelesen"
                m.status == MessageStatus.DELIVERED -> "Zugestellt"
                else -> "Wartet…"
            }
        }
        return BubbleModel(m.id, outgoing, m.type, if (isMedia) null else m.content, label, action, status)
    }
}
