package de.daffic.peersnap.messaging

import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.data.Direction
import de.daffic.peersnap.data.Message
import de.daffic.peersnap.data.MessagePolicy
import de.daffic.peersnap.data.MessageStatus
import de.daffic.peersnap.data.MessageType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import uniffi.peersnap_core.CoreException
import uniffi.peersnap_core.Envelope
import uniffi.peersnap_core.EnvelopeBody
import uniffi.peersnap_core.Node
import uniffi.peersnap_core.ReceiptKind
import uniffi.peersnap_core.encodeEnvelope

data class SendResult(val id: Long, val delivered: Boolean)

/**
 * Sendet Text über den Postausgang: erst speichern (PENDING), dann zustellen. Schlägt die Zustellung fehl,
 * bleibt die Nachricht stehen und `flush()` versucht es später erneut. Pro Kontakt bleibt die Reihenfolge erhalten.
 */
class Messenger(
    private val db: AppDatabase,
    private val node: Node,
    private val clock: () -> Long = System::currentTimeMillis,
    private val defaultTtlMillis: Long = MessagePolicy.DEFAULT_TTL_MILLIS,
) {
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
                if (deliver(contact.publicKey, message)) {
                    db.messageDao().markDelivered(message.id)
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
                node.send(peerKey, encodeEnvelope(envelope))
            } catch (e: CoreException) {
                return false
            }
            db.messageDao().markReceiptSent(m.id, clock())
        }
        return true
    }

    private suspend fun deliver(peerKey: String, m: Message): Boolean = try {
        val envelope = Envelope(
            MessageId.fromHex(m.messageId),
            EnvelopeBody.Text(m.content, m.ttlMillis.toULong()),
        )
        node.send(peerKey, encodeEnvelope(envelope))
        true
    } catch (e: CoreException) {
        false
    }

    companion object {
        const val MAX_TEXT_BYTES = 16 * 1024
    }
}
