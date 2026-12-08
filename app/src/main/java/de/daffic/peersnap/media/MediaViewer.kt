package de.daffic.peersnap.media

import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.data.Message
import de.daffic.peersnap.data.MessagePolicy
import de.daffic.peersnap.data.MessageType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Ein geöffnetes Medium: Datei samt Schlüssel, verbleibende Ansichten und Ablaufzeitpunkt. */
class ViewableMedia(val message: Message, val stored: StoredMedia, val viewsLeft: Int, val expiresAt: Long)

/**
 * Regelt die Ansicht eingehender Medien: erste Ansicht startet den Timer, dazu ein Replay, danach nie wieder.
 * Das Öffnen zählt sofort (auch wenn die Wiedergabe später scheitert), damit sich die Regel nicht umgehen lässt.
 */
class MediaViewer(
    private val db: AppDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val lock = Mutex()

    /**
     * @return `null`, wenn das Medium nicht (mehr) ansehbar ist: unbekannt, ausgehend, Text, ohne Datei,
     * abgelaufen oder beide Ansichten verbraucht.
     */
    suspend fun open(messageId: Long): ViewableMedia? = lock.withLock {
        val dao = db.messageDao()
        val message = dao.getById(messageId) ?: return null
        val key = message.fileKey
        if (message.type == MessageType.TEXT || key == null || message.content.isEmpty()) return null
        val opened = MessagePolicy.open(message, clock()) ?: return null
        dao.update(opened)
        ViewableMedia(
            message = opened,
            stored = StoredMedia(opened.content, key),
            viewsLeft = MessagePolicy.MAX_MEDIA_VIEWS - opened.viewCount,
            expiresAt = checkNotNull(MessagePolicy.expiresAt(opened)),
        )
    }
}
