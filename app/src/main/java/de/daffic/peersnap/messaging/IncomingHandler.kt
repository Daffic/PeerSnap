package de.daffic.peersnap.messaging

import android.database.sqlite.SQLiteConstraintException
import android.util.Log
import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.data.Direction
import de.daffic.peersnap.data.Message
import de.daffic.peersnap.data.MessagePolicy
import de.daffic.peersnap.data.MessageStatus
import de.daffic.peersnap.data.MessageType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import uniffi.peersnap_core.EnvelopeBody
import uniffi.peersnap_core.MessageListener
import uniffi.peersnap_core.decodeEnvelope

/**
 * Verarbeitet eingehende Nachrichten des Rust-Kerns. `true` = gespeichert (Absender bekommt das Ack),
 * `false` = nicht gespeichert (Absender versucht es später erneut).
 */
class IncomingHandler(
    private val db: AppDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
) : MessageListener {

    /** Wird von einem Rust-Hintergrund-Thread aufgerufen. */
    override fun onMessage(peer: String, payload: ByteArray): Boolean = runBlocking { handle(peer, payload) }

    suspend fun handle(peer: String, payload: ByteArray): Boolean = try {
        val envelope = decodeEnvelope(payload)
        val contact = db.contactDao().getByPublicKey(peer)
        if (contact == null) {
            false
        } else {
            when (val body = envelope.body) {
                is EnvelopeBody.Text -> storeText(contact.id, envelope.messageId, body)
                is EnvelopeBody.Receipt -> applyReceipt(contact.id, body)
            }
            true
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

    private suspend fun storeText(contactId: Long, id: ByteArray, body: EnvelopeBody.Text) {
        val hex = MessageId.toHex(id)
        val dao = db.messageDao()
        if (dao.getByMessageId(contactId, Direction.INCOMING, hex) != null) return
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
        try {
            dao.insert(message)
        } catch (e: SQLiteConstraintException) {
            // Gleichzeitige Zustellung derselben Nachricht: die andere war schneller, das ist in Ordnung.
            if (dao.getByMessageId(contactId, Direction.INCOMING, hex) == null) throw e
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
