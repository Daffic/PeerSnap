package de.daffic.peersnap.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider

object DbTestUtil {
    val context: Context get() = ApplicationProvider.getApplicationContext()
    val passphrase = "test-passphrase".toByteArray()

    fun inMemoryDb(): AppDatabase = AppDatabase.create(context, passphrase, name = null)

    fun contact(key: String = "pk1", alias: String = "Alice", ttl: Long? = null) =
        Contact(publicKey = key, alias = alias, pairedAt = 1000, verified = true, ttlMillis = ttl)

    fun message(
        contactId: Long,
        direction: Direction = Direction.OUTGOING,
        status: MessageStatus = MessageStatus.PENDING,
        createdAt: Long = 1000,
        openedAt: Long? = null,
        ttl: Long = 1000,
        type: MessageType = MessageType.TEXT,
    ) = Message(
        contactId = contactId, direction = direction, type = type, status = status,
        content = "hi", createdAt = createdAt, openedAt = openedAt, ttlMillis = ttl,
    )
}
