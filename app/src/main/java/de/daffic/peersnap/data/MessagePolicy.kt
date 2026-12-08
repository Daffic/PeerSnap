package de.daffic.peersnap.data

/** Reine Ablauf- und Ansichtslogik. Keine Android-Abhängigkeiten, `now` wird immer übergeben. */
object MessagePolicy {
    const val DEFAULT_TTL_MILLIS = 24 * 60 * 60 * 1000L
    const val OUTBOX_MAX_AGE_MILLIS = 30 * 24 * 60 * 60 * 1000L

    /** Eingehende Nachrichten, die nie geöffnet werden, werden nach dieser Zeit verworfen (Timer startet erst beim Öffnen). */
    const val UNOPENED_MAX_AGE_MILLIS = 30 * 24 * 60 * 60 * 1000L

    /** Erlaubte Ansichten bei Medien: erste Ansicht + ein Replay. */
    const val MAX_MEDIA_VIEWS = 2

    fun expiresAt(m: Message): Long? = m.openedAt?.let { it + m.ttlMillis }

    fun isExpired(m: Message, now: Long): Boolean {
        if (m.direction == Direction.OUTGOING && m.status == MessageStatus.PENDING) {
            return now >= m.createdAt + OUTBOX_MAX_AGE_MILLIS
        }
        if (m.direction == Direction.INCOMING && m.openedAt == null) {
            return now >= m.createdAt + UNOPENED_MAX_AGE_MILLIS
        }
        val expiresAt = expiresAt(m) ?: return false
        return now >= expiresAt
    }

    fun canView(m: Message, now: Long): Boolean {
        if (m.direction != Direction.INCOMING) return false
        if (isExpired(m, now)) return false
        return m.type == MessageType.TEXT || m.viewCount < MAX_MEDIA_VIEWS
    }

    /** Öffnet eine eingehende Nachricht; null, wenn sie nicht (mehr) ansehbar ist. */
    fun open(m: Message, now: Long): Message? {
        if (!canView(m, now)) return null
        return m.copy(openedAt = m.openedAt ?: now, viewCount = m.viewCount + 1)
    }

    /** Receipt des Kontakts für eine ausgehende Nachricht; idempotent. */
    fun markOpenedByPeer(m: Message, at: Long): Message =
        if (m.openedAt != null) m else m.copy(openedAt = at)
}
