package de.daffic.peersnap.messaging

import android.database.sqlite.SQLiteConstraintException
import android.util.Log
import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.data.Contact
import de.daffic.peersnap.data.Direction
import de.daffic.peersnap.data.Message
import de.daffic.peersnap.data.MessagePolicy
import de.daffic.peersnap.data.MediaSource
import de.daffic.peersnap.data.MessageStatus
import de.daffic.peersnap.media.EncryptedMediaStore
import de.daffic.peersnap.data.MessageType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import uniffi.peersnap_core.EnvelopeBody
import uniffi.peersnap_core.MediaKind
import uniffi.peersnap_core.MessageListener
import uniffi.peersnap_core.decodeEnvelope
import uniffi.peersnap_core.MediaSource as UniMediaSource

/**
 * Verarbeitet eingehende Nachrichten des Rust-Kerns. `true` = gespeichert (Absender bekommt das Ack),
 * `false` = nicht gespeichert (Absender versucht es später erneut).
 */
class IncomingHandler(
    private val db: AppDatabase,
    /** Wird einmal pro neu gespeicherter Nachricht (Text oder vollständiges Medium) aufgerufen (nicht bei Duplikaten, Receipts oder Fehlern). */
    private val onNewMessage: (Contact) -> Unit = {},
    /** Ohne Medienspeicher werden Medien abgelehnt. */
    mediaStore: EncryptedMediaStore? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) : MessageListener {

    private val media: MediaReceiver? = mediaStore?.let { store ->
        MediaReceiver(
            store,
            alreadyStored = { contactId, id -> db.messageDao().getByMessageId(contactId, Direction.INCOMING, id) != null },
            complete = ::storeMedia,
        )
    }

    /** Wird von einem Rust-Hintergrund-Thread aufgerufen. */
    override fun onMessage(peer: String, payload: ByteArray): Boolean = runBlocking { handle(peer, payload) }

    suspend fun handle(peer: String, payload: ByteArray): Boolean = try {
        val envelope = decodeEnvelope(payload)
        val contact = db.contactDao().getByPublicKey(peer)
        if (contact == null) {
            false
        } else {
            when (val body = envelope.body) {
                is EnvelopeBody.Text -> {
                    if (storeText(contact.id, envelope.messageId, body)) notifyNewMessage(contact)
                    true
                }
                is EnvelopeBody.Receipt -> {
                    applyReceipt(contact.id, body)
                    true
                }
                // Ohne Medienspeicher ablehnen: der Sender behält das Medium im Postausgang.
                is EnvelopeBody.MediaOffer -> media?.onOffer(
                    contact.id,
                    envelope.messageId,
                    MediaOfferInfo(body.kind, body.source, body.totalSize.toLong(), body.sha256, body.ttlMillis.toLong()),
                ) ?: false
                is EnvelopeBody.MediaChunk -> when (media?.onChunk(contact.id, body.mediaId, body.offset.toLong(), body.data)) {
                    ChunkResult.COMPLETED -> {
                        notifyNewMessage(contact)
                        true
                    }
                    ChunkResult.ACCEPTED -> true
                    ChunkResult.REJECTED, null -> false
                }
            }
        }
    } catch (e: CancellationException) {
        // Wurde *unser* Aufruf abgebrochen, weiterreichen. Sonst stammt sie aus der (z. B. geschlossenen) DB: nicht gespeichert.
        currentCoroutineContext().ensureActive()
        Log.w(TAG, "Nachricht nicht verarbeitet: ${e.message}")
        false
    } catch (e: Exception) {
        Log.w(TAG, "Nachricht nicht verarbeitet: ${e.message}")
        false
    }

    /** Eine fehlerhafte Benachrichtigung darf die bereits gespeicherte Nachricht nicht ablehnen. */
    private fun notifyNewMessage(contact: Contact) {
        try {
            onNewMessage(contact)
        } catch (e: Exception) {
            Log.w(TAG, "Benachrichtigung fehlgeschlagen: ${e.message}")
        }
    }

    /** @return false, wenn die Nachricht schon existiert (dann gehört die neue Datei gelöscht). */
    private suspend fun storeMedia(m: CompletedMedia): Boolean {
        val message = Message(
            contactId = m.contactId,
            direction = Direction.INCOMING,
            type = if (m.offer.kind == MediaKind.VIDEO) MessageType.VIDEO else MessageType.IMAGE,
            source = if (m.offer.source == UniMediaSource.GALLERY) MediaSource.GALLERY else MediaSource.CAMERA,
            status = MessageStatus.RECEIVED,
            content = m.stored.path,
            createdAt = clock(),
            ttlMillis = m.offer.ttlMillis,
            fileKey = m.stored.key,
            messageId = m.mediaId,
        )
        return try {
            db.messageDao().insert(message)
            true
        } catch (e: SQLiteConstraintException) {
            false
        }
    }

    /** @return true, wenn die Nachricht neu gespeichert wurde (false bei Duplikat). */
    private suspend fun storeText(contactId: Long, id: ByteArray, body: EnvelopeBody.Text): Boolean {
        val hex = MessageId.toHex(id)
        val dao = db.messageDao()
        if (dao.getByMessageId(contactId, Direction.INCOMING, hex) != null) return false
        val message = Message(
            contactId = contactId,
            direction = Direction.INCOMING,
            type = MessageType.TEXT,
            status = MessageStatus.RECEIVED,
            content = body.text,
            createdAt = clock(),
            ttlMillis = body.ttlMillis.toLong(),
            messageId = hex,
        )
        return try {
            dao.insert(message)
            true
        } catch (e: SQLiteConstraintException) {
            // Gleichzeitige Zustellung derselben Nachricht: die andere war schneller, das ist in Ordnung.
            if (dao.getByMessageId(contactId, Direction.INCOMING, hex) == null) throw e
            false
        }
    }

    private suspend fun applyReceipt(contactId: Long, body: EnvelopeBody.Receipt) {
        val dao = db.messageDao()
        val sent = dao.getByMessageId(contactId, Direction.OUTGOING, MessageId.toHex(body.messageId)) ?: return
        // Ein Receipt beweist auch die Zustellung, selbst wenn das Ack verloren ging.
        val updated = MessagePolicy.markOpenedByPeer(sent, clock()).copy(status = MessageStatus.DELIVERED)
        if (updated != sent) dao.update(updated)
    }

    private companion object {
        const val TAG = "IncomingHandler"
    }
}
