package de.daffic.peersnap.messaging

import de.daffic.peersnap.media.EncryptedMediaStore
import de.daffic.peersnap.media.MediaWriter
import de.daffic.peersnap.media.StoredMedia
import java.security.MessageDigest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import uniffi.peersnap_core.MediaKind
import uniffi.peersnap_core.MediaSource

data class MediaOfferInfo(
    val kind: MediaKind,
    val source: MediaSource,
    val totalSize: Long,
    val sha256: ByteArray,
    val ttlMillis: Long,
)

data class CompletedMedia(val contactId: Long, val mediaId: String, val offer: MediaOfferInfo, val stored: StoredMedia)

enum class ChunkResult { ACCEPTED, COMPLETED, REJECTED }

/**
 * Nimmt Medien in Chunks entgegen. Angefangene Übertragungen leben nur im Speicher (die Streaming-Verschlüsselung
 * ist nur sequentiell schreibbar); nach einem Prozess-Tod beginnt der Sender wieder bei 0.
 *
 * Regeln: ein Chunk wird angehängt, wenn sein Offset genau dem Empfangsstand entspricht. Liegt er ganz davor, ist er ein
 * Duplikat (bestätigt, nicht erneut geschrieben). Lücke, teilweise Überlappung, Überlänge oder falsche Prüfsumme werden
 * abgelehnt. Pro Kontakt gibt es höchstens eine laufende Übertragung.
 */
class MediaReceiver(
    private val store: EncryptedMediaStore,
    /** Ist dieses Medium schon vollständig gespeichert? (macht das Wiederholen nach verlorenem Ack harmlos) */
    private val alreadyStored: suspend (contactId: Long, mediaId: String) -> Boolean,
    /** Legt die Nachricht an. false = nicht gespeichert (die Datei wird dann gelöscht). */
    private val complete: suspend (CompletedMedia) -> Boolean,
) {
    private class Transfer(val mediaId: String, val offer: MediaOfferInfo, val writer: MediaWriter) {
        var received = 0L
        val digest: MessageDigest = MessageDigest.getInstance("SHA-256")
    }

    private val mutex = Mutex()
    private val transfers = HashMap<Long, Transfer>() // pro Kontakt höchstens eine

    /** @return true = bestätigen */
    suspend fun onOffer(contactId: Long, mediaId: ByteArray, offer: MediaOfferInfo): Boolean {
        if (mediaId.size != ID_SIZE || offer.totalSize <= 0) return false
        val id = MessageId.toHex(mediaId)
        return mutex.withLock {
            if (alreadyStored(contactId, id)) return@withLock true
            val running = transfers[contactId]
            if (running != null && running.mediaId == id && sameParameters(running.offer, offer)) return@withLock true
            running?.writer?.abort()
            transfers[contactId] = Transfer(id, offer, store.openWriter())
            true
        }
    }

    suspend fun onChunk(contactId: Long, mediaId: ByteArray, offset: Long, data: ByteArray): ChunkResult {
        if (mediaId.size != ID_SIZE || offset < 0 || data.isEmpty()) return ChunkResult.REJECTED
        val id = MessageId.toHex(mediaId)
        return mutex.withLock {
            val t = transfers[contactId]?.takeIf { it.mediaId == id }
                ?: return@withLock if (alreadyStored(contactId, id)) ChunkResult.ACCEPTED else ChunkResult.REJECTED
            try {
                receive(contactId, t, offset, data)
            } catch (e: Exception) {
                drop(contactId, t)
                throw e
            }
        }
    }

    private suspend fun receive(contactId: Long, t: Transfer, offset: Long, data: ByteArray): ChunkResult {
        if (offset + data.size <= t.received) return ChunkResult.ACCEPTED // Duplikat nach verlorenem Ack
        if (offset != t.received) return ChunkResult.REJECTED // Lücke oder Überlappung: Sender passt an
        if (t.received + data.size > t.offer.totalSize) {
            drop(contactId, t)
            return ChunkResult.REJECTED
        }
        t.writer.write(data)
        t.digest.update(data)
        t.received += data.size
        if (t.received < t.offer.totalSize) return ChunkResult.ACCEPTED

        if (!MessageDigest.isEqual(t.digest.digest(), t.offer.sha256)) {
            drop(contactId, t)
            return ChunkResult.REJECTED
        }
        val stored = t.writer.finish()
        transfers.remove(contactId)
        val saved = try {
            complete(CompletedMedia(contactId, t.mediaId, t.offer, stored))
        } catch (e: Exception) {
            store.delete(stored) // sonst bliebe eine Datei ohne Nachricht zurück
            throw e
        }
        if (!saved) {
            store.delete(stored)
            return ChunkResult.REJECTED
        }
        return ChunkResult.COMPLETED
    }

    private fun drop(contactId: Long, t: Transfer) {
        t.writer.abort()
        if (transfers[contactId] === t) transfers.remove(contactId)
    }

    private fun sameParameters(a: MediaOfferInfo, b: MediaOfferInfo) =
        a.kind == b.kind && a.source == b.source && a.totalSize == b.totalSize &&
            a.sha256.contentEquals(b.sha256) && a.ttlMillis == b.ttlMillis

    /** Verwirft alle laufenden Übertragungen und ihre Dateien. */
    suspend fun abortAll() = mutex.withLock {
        transfers.values.forEach { it.writer.abort() }
        transfers.clear()
    }

    private companion object {
        const val ID_SIZE = 16
    }
}
