package de.daffic.peersnap.messaging

import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.data.Direction
import de.daffic.peersnap.data.Message
import de.daffic.peersnap.data.MediaSource
import de.daffic.peersnap.data.MessagePolicy
import de.daffic.peersnap.data.MessageStatus
import de.daffic.peersnap.data.MessageType
import de.daffic.peersnap.media.EncryptedMediaStore
import de.daffic.peersnap.media.StoredMedia
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.channels.SeekableByteChannel
import java.security.MessageDigest
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import uniffi.peersnap_core.CoreException
import uniffi.peersnap_core.Envelope
import uniffi.peersnap_core.EnvelopeBody
import uniffi.peersnap_core.MediaKind
import uniffi.peersnap_core.Node
import uniffi.peersnap_core.ReceiptKind
import uniffi.peersnap_core.encodeEnvelope
import uniffi.peersnap_core.MediaSource as UniMediaSource

data class SendResult(val id: Long, val delivered: Boolean)

private const val DEFAULT_CHUNK_BYTES_VALUE = 256 * 1024

private fun hexToBytes(hex: String): ByteArray {
    require(hex.length % 2 == 0) { "Ungültiges Hex" }
    return ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
}

/** Sendet eine Nachricht an einen Kontakt und wirft [CoreException], wenn sie nicht bestätigt wurde. */
fun interface MessageSender {
    suspend fun send(peerKey: String, payload: ByteArray)
}

/**
 * Sendet Text über den Postausgang: erst speichern (PENDING), dann zustellen. Schlägt die Zustellung fehl,
 * bleibt die Nachricht stehen und `flush()` versucht es später erneut. Pro Kontakt bleibt die Reihenfolge erhalten.
 */
class Messenger(
    private val db: AppDatabase,
    private val sender: MessageSender,
    private val store: EncryptedMediaStore? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    private val defaultTtlMillis: Long = MessagePolicy.DEFAULT_TTL_MILLIS,
    private val chunkSize: Int = DEFAULT_CHUNK_BYTES_VALUE,
) {
    constructor(
        db: AppDatabase,
        node: Node,
        store: EncryptedMediaStore? = null,
        clock: () -> Long = System::currentTimeMillis,
        defaultTtlMillis: Long = MessagePolicy.DEFAULT_TTL_MILLIS,
        chunkSize: Int = DEFAULT_CHUNK_BYTES_VALUE,
    ) : this(db, MessageSender { peer, payload -> node.send(peer, payload) }, store, clock, defaultTtlMillis, chunkSize)

    init {
        require(chunkSize in 1..MAX_CHUNK_BYTES) { "chunkSize muss in 1..$MAX_CHUNK_BYTES liegen" }
    }

    private val flushLock = Mutex()

    suspend fun enqueueText(contactId: Long, text: String): Long {
        require(text.isNotBlank()) { "Text darf nicht leer sein" }
        require(text.toByteArray().size <= MAX_TEXT_BYTES) { "Text ist zu lang (max. $MAX_TEXT_BYTES Bytes)" }
        val contact = db.contactDao().getById(contactId) ?: throw IllegalArgumentException("Unbekannter Kontakt")
        return db.messageDao().insert(
            Message(
                contactId = contactId,
                direction = Direction.OUTGOING,
                type = MessageType.TEXT,
                status = MessageStatus.PENDING,
                content = text,
                createdAt = clock(),
                ttlMillis = contact.effectiveTtl(defaultTtlMillis),
            ),
        )
    }

    suspend fun sendText(contactId: Long, text: String): SendResult {
        val id = enqueueText(contactId, text)
        flush(onlyContact = contactId)
        return SendResult(id, db.messageDao().getById(id)?.status == MessageStatus.DELIVERED)
    }

    /**
     * Markiert ungeöffnete eingehende Texte des Chats als geöffnet (Timer startet) und sendet die Receipts.
     * Gibt die Zahl neu geöffneter Nachrichten zurück.
     */
    suspend fun markChatOpened(contactId: Long): Int {
        val opened = db.messageDao().openTextMessages(contactId, clock())
        flush(onlyContact = contactId)
        return opened
    }

    /** Stellt ausstehende Nachrichten zu. Gibt die Zahl der zugestellten zurück. */
    suspend fun flush(onlyContact: Long? = null): Int = flushLock.withLock {
        val now = clock()
        val queues = db.messageDao().getOutbox()
            .filter { onlyContact == null || it.contactId == onlyContact }
            .groupBy { it.contactId }
        val receipts = db.messageDao().getUnsentReceipts()
            .filter { onlyContact == null || it.contactId == onlyContact }
            .groupBy { it.contactId }
        var delivered = 0
        for (contactId in (queues.keys + receipts.keys)) {
            val contact = db.contactDao().getById(contactId) ?: continue
            // Receipts zuerst. Ist der Kontakt nicht erreichbar, spart das weitere Verbindungsversuche.
            if (!sendReceipts(contact.publicKey, receipts[contactId].orEmpty())) continue
            for (message in queues[contactId].orEmpty()) {
                if (MessagePolicy.isExpired(message, now)) continue // der Cleaner entfernt sie
                val ok = if (message.type == MessageType.TEXT) deliver(contact.publicKey, message) else deliverMedia(contact.publicKey, message)
                if (ok) {
                    db.messageDao().markDelivered(message.id)
                    if (message.type != MessageType.TEXT) releaseMedia(message)
                    delivered++
                } else {
                    db.messageDao().recordAttempt(message.id, clock())
                    break // Reihenfolge wahren: spätere Nachrichten dieses Kontakts warten
                }
            }
        }
        delivered
    }

    /** Sendet die Receipts; false beim ersten Fehler (Kontakt offline). */
    private suspend fun sendReceipts(peerKey: String, pending: List<Message>): Boolean {
        for (m in pending) {
            try {
                val envelope = Envelope(
                    MessageId.random(),
                    EnvelopeBody.Receipt(MessageId.fromHex(m.messageId), ReceiptKind.OPENED),
                )
                sender.send(peerKey, encodeEnvelope(envelope))
            } catch (e: CoreException) {
                return false
            }
            db.messageDao().markReceiptSent(m.id, clock())
        }
        return true
    }

    /**
     * Medium in Chunks senden: immer erst das Offer (idempotent), dann ab dem bestätigten Offset. Nach jedem
     * bestätigten Chunk wird der Stand gespeichert. Lehnt der Empfänger einen Chunk ab (z. B. weil er seinen Stand
     * verloren hat), beginnt der nächste Versuch wieder bei 0.
     */
    private suspend fun deliverMedia(peerKey: String, m: Message): Boolean {
        val store = store ?: return false
        val size = m.mediaSize
        val sha = m.mediaSha256
        val key = m.fileKey
        if (size == null || sha == null || key == null) {
            Log.w(TAG, "Medium ${m.id} ist unvollständig und kann nicht gesendet werden")
            return false
        }
        val mediaId = MessageId.fromHex(m.messageId)
        try {
            val offer = EnvelopeBody.MediaOffer(
                kind = if (m.type == MessageType.VIDEO) MediaKind.VIDEO else MediaKind.IMAGE,
                source = if (m.source == MediaSource.GALLERY) UniMediaSource.GALLERY else UniMediaSource.CAMERA,
                totalSize = size.toULong(),
                sha256 = hexToBytes(sha),
                ttlMillis = m.ttlMillis.toULong(),
            )
            sender.send(peerKey, encodeEnvelope(Envelope(mediaId, offer)))
            var offset = m.sentOffset
            store.openChannel(StoredMedia(m.content, key)).use { channel ->
                channel.position(offset)
                while (offset < size) {
                    val data = readExactly(channel, minOf(chunkSize.toLong(), size - offset).toInt())
                    val chunk = EnvelopeBody.MediaChunk(mediaId, offset.toULong(), data)
                    sender.send(peerKey, encodeEnvelope(Envelope(MessageId.random(), chunk)))
                    offset += data.size
                    db.messageDao().setSentOffset(m.id, offset)
                }
            }
            return true
        } catch (e: CoreException.Rejected) {
            db.messageDao().setSentOffset(m.id, 0)
            return false
        } catch (e: CoreException) {
            return false
        } catch (e: IOException) {
            Log.w(TAG, "Mediendatei ${m.id} nicht lesbar: ${e.message}")
            return false
        }
    }

    private suspend fun readExactly(channel: SeekableByteChannel, n: Int): ByteArray = withContext(Dispatchers.IO) {
        val buffer = ByteBuffer.allocate(n)
        while (buffer.hasRemaining()) {
            if (channel.read(buffer) < 0) throw IOException("Datei ist kürzer als angekündigt")
        }
        buffer.array()
    }

    /** Die Datei eines zugestellten Mediums wird nicht mehr gebraucht: löschen, Schlüssel verwerfen. */
    private suspend fun releaseMedia(m: Message) {
        val key = m.fileKey ?: return
        try {
            store?.delete(StoredMedia(m.content, key))
        } catch (e: IOException) {
            Log.w(TAG, "Mediendatei ${m.id} konnte nicht gelöscht werden: ${e.message}")
        }
        db.messageDao().clearMediaFile(m.id)
    }

    /** Speichert ein Medium verschlüsselt und stellt es in den Postausgang. */
    suspend fun enqueueMedia(contactId: Long, type: MessageType, source: MediaSource, input: InputStream): Long {
        val store = checkNotNull(store) { "Kein Medienspeicher konfiguriert" }
        require(type == MessageType.IMAGE || type == MessageType.VIDEO) { "Nur Bilder und Videos" }
        val contact = db.contactDao().getById(contactId) ?: throw IllegalArgumentException("Unbekannter Kontakt")

        val digest = MessageDigest.getInstance("SHA-256")
        var size = 0L
        val stored = withContext(Dispatchers.IO) {
            val writer = store.openWriter()
            try {
                val buffer = ByteArray(COPY_BUFFER)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    size += n
                    require(size <= MAX_MEDIA_BYTES) { "Medium ist zu groß (max. ${MAX_MEDIA_BYTES / (1024 * 1024)} MiB)" }
                    writer.write(buffer, 0, n)
                    digest.update(buffer, 0, n)
                }
                require(size > 0) { "Leeres Medium" }
                writer.finish()
            } catch (e: Throwable) {
                writer.abort()
                throw e
            }
        }
        try {
            return db.messageDao().insert(
                Message(
                    contactId = contactId,
                    direction = Direction.OUTGOING,
                    type = type,
                    source = source,
                    status = MessageStatus.PENDING,
                    content = stored.path,
                    createdAt = clock(),
                    ttlMillis = contact.effectiveTtl(defaultTtlMillis),
                    fileKey = stored.key,
                    mediaSize = size,
                    mediaSha256 = digest.digest().joinToString("") { "%02x".format(it) },
                ),
            )
        } catch (e: Throwable) {
            store.delete(stored)
            throw e
        }
    }

    suspend fun sendMedia(contactId: Long, type: MessageType, source: MediaSource, input: InputStream): SendResult {
        val id = enqueueMedia(contactId, type, source, input)
        flush(onlyContact = contactId)
        return SendResult(id, db.messageDao().getById(id)?.status == MessageStatus.DELIVERED)
    }

    private suspend fun deliver(peerKey: String, m: Message): Boolean = try {
        val envelope = Envelope(
            MessageId.fromHex(m.messageId),
            EnvelopeBody.Text(m.content, m.ttlMillis.toULong()),
        )
        sender.send(peerKey, encodeEnvelope(envelope))
        true
    } catch (e: CoreException) {
        false
    }

    companion object {
        const val MAX_TEXT_BYTES = 16 * 1024
        const val DEFAULT_CHUNK_BYTES = DEFAULT_CHUNK_BYTES_VALUE
        const val MAX_CHUNK_BYTES = 1024 * 1024
        const val MAX_MEDIA_BYTES = 64L * 1024 * 1024
        private const val COPY_BUFFER = 64 * 1024
        private const val TAG = "Messenger"
    }
}
