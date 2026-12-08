package de.daffic.peersnap.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {
    @Insert
    suspend fun insert(message: Message): Long

    @Update
    suspend fun update(message: Message)

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun getById(id: Long): Message?

    @Query("SELECT * FROM messages WHERE contactId = :contactId AND direction = :direction AND messageId = :messageId")
    suspend fun getByMessageId(contactId: Long, direction: Direction, messageId: String): Message?

    /** Alle Nachrichten, für die Chatliste (Vorschau, ungelesen). */
    @Query("SELECT * FROM messages ORDER BY createdAt, id")
    fun observeAll(): Flow<List<Message>>

    @Query("SELECT * FROM messages WHERE contactId = :contactId ORDER BY createdAt, id")
    fun observeChat(contactId: Long): Flow<List<Message>>

    /** Postausgang: ausgehend und noch nicht zugestellt, älteste zuerst. */
    @Query("SELECT * FROM messages WHERE direction = 'OUTGOING' AND status = 'PENDING' ORDER BY createdAt, id")
    suspend fun getOutbox(): List<Message>

    @Query("SELECT * FROM messages WHERE direction = 'OUTGOING' AND status = 'PENDING' ORDER BY createdAt, id")
    fun observeOutbox(): Flow<List<Message>>

    /**
     * Abgelaufene Nachrichten. Muss mit [MessagePolicy.isExpired] übereinstimmen
     * (per Test abgesichert).
     */
    @Query(
        """
        SELECT * FROM messages WHERE
          (direction = 'OUTGOING' AND status = 'PENDING' AND createdAt + :outboxMaxAge <= :now)
          OR (direction = 'INCOMING' AND openedAt IS NULL AND createdAt + :unopenedMaxAge <= :now)
          OR (NOT (direction = 'OUTGOING' AND status = 'PENDING')
              AND openedAt IS NOT NULL AND openedAt + ttlMillis <= :now)
        """,
    )
    suspend fun getExpired(
        now: Long,
        outboxMaxAge: Long = MessagePolicy.OUTBOX_MAX_AGE_MILLIS,
        unopenedMaxAge: Long = MessagePolicy.UNOPENED_MAX_AGE_MILLIS,
    ): List<Message>

    /** Setzt nur den Status, damit ein parallel eingetroffenes Receipt (openedAt) nicht überschrieben wird. */
    @Query("UPDATE messages SET status = 'DELIVERED' WHERE id = :id")
    suspend fun markDelivered(id: Long)

    @Query("UPDATE messages SET retryCount = retryCount + 1, lastAttemptAt = :at WHERE id = :id")
    suspend fun recordAttempt(id: Long, at: Long)

    @Query("DELETE FROM messages WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    /** Text gilt als geöffnet, sobald der Verlauf angezeigt wird. Setzt nur noch ungeöffnete eingehende Texte. */
    @Query("UPDATE messages SET openedAt = :now WHERE contactId = :contactId AND direction = 'INCOMING' AND type = 'TEXT' AND openedAt IS NULL")
    suspend fun openTextMessages(contactId: Long, now: Long): Int

    /** Geöffnete eingehende Nachrichten, deren Receipt noch nicht beim Sender angekommen ist. */
    @Query("SELECT * FROM messages WHERE direction = 'INCOMING' AND openedAt IS NOT NULL AND receiptSentAt IS NULL ORDER BY openedAt, id")
    suspend fun getUnsentReceipts(): List<Message>

    @Query("UPDATE messages SET receiptSentAt = :at WHERE id = :id")
    suspend fun markReceiptSent(id: Long, at: Long)

    @Query("UPDATE messages SET sentOffset = :offset WHERE id = :id")
    suspend fun setSentOffset(id: Long, offset: Long)

    /** Entfernt Dateipfad und -schlüssel (die Datei ist dann nicht mehr entschlüsselbar). */
    @Query("UPDATE messages SET content = '', fileKey = NULL WHERE id = :id")
    suspend fun clearMediaFile(id: Long)

    /** Nachrichten eines Kontakts, die noch eine Mediendatei besitzen (Medien ohne Datei haben `content` = ''). */
    @Query("SELECT * FROM messages WHERE contactId = :contactId AND type != 'TEXT' AND content != ''")
    suspend fun getMediaFiles(contactId: Long): List<Message>
}
