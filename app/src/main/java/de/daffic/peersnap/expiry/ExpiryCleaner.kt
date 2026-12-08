package de.daffic.peersnap.expiry

import de.daffic.peersnap.data.MessageDao
import de.daffic.peersnap.data.MessageType
import java.io.IOException

/** Entfernt abgelaufene Nachrichten samt Mediendateien. */
class ExpiryCleaner(private val messages: MessageDao, private val shredder: FileShredder) {

    /**
     * @return Anzahl entfernter Nachrichten. Medien, deren Datei sich nicht vernichten lässt,
     * bleiben für den nächsten Lauf erhalten.
     */
    suspend fun run(now: Long = System.currentTimeMillis()): Int {
        val removable = messages.getExpired(now).filter { m ->
            m.type == MessageType.TEXT || try {
                shredder.shred(m.content)
                true
            } catch (e: IOException) {
                false
            }
        }
        // SQLite begrenzt die Zahl der Variablen pro Statement.
        removable.map { it.id }.chunked(DELETE_CHUNK).forEach { messages.deleteByIds(it) }
        return removable.size
    }

    private companion object {
        const val DELETE_CHUNK = 500
    }
}
