package de.daffic.peersnap.chats

import de.daffic.peersnap.data.Contact
import de.daffic.peersnap.data.Direction
import de.daffic.peersnap.data.Message
import de.daffic.peersnap.data.MessagePolicy
import de.daffic.peersnap.data.MessageStatus
import de.daffic.peersnap.data.MessageType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OutboxTest {
    private val min = 60_000L
    private val h = 60 * min
    private val d = 24 * h
    private val now = 100 * d
    private val bob = Contact(id = 1, publicKey = "k1", alias = "Bob", pairedAt = 0, verified = true)
    private val carl = Contact(id = 2, publicKey = "k2", alias = "Carl", pairedAt = 0, verified = true)

    private fun msg(
        id: Long, contact: Long = 1, created: Long = now - h, type: MessageType = MessageType.TEXT, content: String = "hi",
        direction: Direction = Direction.OUTGOING, status: MessageStatus = MessageStatus.PENDING,
        retry: Int = 0, offset: Long = 0, size: Long? = null,
    ) = Message(id = id, contactId = contact, direction = direction, type = type, status = status, content = content,
        createdAt = created, ttlMillis = d, retryCount = retry, sentOffset = offset, mediaSize = size)

    @Test fun onlyOutgoingPending() {
        val items = Outbox.build(listOf(bob), listOf(
            msg(1),
            msg(2, status = MessageStatus.DELIVERED),
            msg(3, direction = Direction.INCOMING, status = MessageStatus.RECEIVED),
        ), now)
        assertEquals(listOf(1L), items.map { it.id })
    }

    @Test fun oldestFirst() {
        val items = Outbox.build(listOf(bob), listOf(msg(1, created = now - h), msg(2, created = now - 5 * h), msg(3, created = now - 2 * h)), now)
        assertEquals(listOf(2L, 3L, 1L), items.map { it.id })
    }

    @Test fun unknownContact_isSkipped() {
        assertEquals(emptyList<OutboxItem>(), Outbox.build(listOf(bob), listOf(msg(1, contact = 99)), now))
    }

    @Test fun mapsAliasWaitingAndExpiry() {
        val i = Outbox.build(listOf(bob, carl), listOf(msg(1, contact = 2, created = now - 3 * h, retry = 4)), now).single()
        assertEquals("Carl", i.alias)
        assertEquals(3 * h, i.waitingMillis)
        assertEquals(MessagePolicy.OUTBOX_MAX_AGE_MILLIS - 3 * h, i.expiresInMillis)
        assertEquals(4, i.attempts)
    }

    @Test fun expiry_neverNegative() {
        val i = Outbox.build(listOf(bob), listOf(msg(1, created = now - MessagePolicy.OUTBOX_MAX_AGE_MILLIS - h)), now).single()
        assertEquals(0L, i.expiresInMillis)
    }

    @Test fun waiting_neverNegative_whenClockWentBack() {
        assertEquals(0L, Outbox.build(listOf(bob), listOf(msg(1, created = now + h)), now).single().waitingMillis)
    }

    @Test fun textPreview_truncatesAndFlattensNewlines() {
        val long = "a".repeat(60)
        assertEquals("a".repeat(Outbox.PREVIEW_LENGTH) + "…", Outbox.build(listOf(bob), listOf(msg(1, content = long)), now).single().textPreview)
        assertEquals("a".repeat(Outbox.PREVIEW_LENGTH), Outbox.build(listOf(bob), listOf(msg(1, content = "a".repeat(Outbox.PREVIEW_LENGTH))), now).single().textPreview)
        assertEquals("Zeile eins Zeile zwei", Outbox.build(listOf(bob), listOf(msg(1, content = "Zeile eins\nZeile zwei")), now).single().textPreview)
    }

    @Test fun media_hasNoTextPreview_butProgress() {
        val i = Outbox.build(listOf(bob), listOf(msg(1, type = MessageType.VIDEO, content = "/pfad/geheim.enc", offset = 250, size = 1000)), now).single()
        assertNull(i.textPreview)
        assertEquals(25, i.progressPercent)
    }

    @Test fun progress_nullWithoutSize_andClamped() {
        assertNull(Outbox.build(listOf(bob), listOf(msg(1, type = MessageType.IMAGE, size = null)), now).single().progressPercent)
        assertNull(Outbox.build(listOf(bob), listOf(msg(1, type = MessageType.IMAGE, size = 0)), now).single().progressPercent)
        assertEquals(100, Outbox.build(listOf(bob), listOf(msg(1, type = MessageType.IMAGE, offset = 2000, size = 1000)), now).single().progressPercent)
        assertNull(Outbox.build(listOf(bob), listOf(msg(1)), now).single().progressPercent)
    }

    private fun item(type: MessageType = MessageType.TEXT, preview: String? = "Hallo") = OutboxItem(1, "Bob", type, preview, 0, 0, null, 0)

    @Test fun title() {
        assertEquals("Hallo", OutboxTexts.title(item()))
        assertEquals("Foto", OutboxTexts.title(item(MessageType.IMAGE, null)))
        assertEquals("Video", OutboxTexts.title(item(MessageType.VIDEO, null)))
    }

    @Test fun waiting() {
        assertEquals("gerade eben", OutboxTexts.waiting(0))
        assertEquals("gerade eben", OutboxTexts.waiting(59_999))
        assertEquals("seit 1 min", OutboxTexts.waiting(min))
        assertEquals("seit 59 min", OutboxTexts.waiting(59 * min))
        assertEquals("seit 1 h", OutboxTexts.waiting(h))
        assertEquals("seit 23 h", OutboxTexts.waiting(23 * h + 59 * min))
        assertEquals("seit 1 Tag", OutboxTexts.waiting(d))
        assertEquals("seit 3 Tagen", OutboxTexts.waiting(3 * d + h))
    }

    @Test fun expiry() {
        assertEquals("läuft gleich ab", OutboxTexts.expiry(0))
        assertEquals("verfällt in 10 min", OutboxTexts.expiry(10 * min))
        assertEquals("verfällt in 5 h", OutboxTexts.expiry(5 * h))
        assertEquals("verfällt in 1 Tag", OutboxTexts.expiry(d))
        assertEquals("verfällt in 29 Tagen", OutboxTexts.expiry(29 * d + 5 * h))
    }

    @Test fun summary() {
        assertEquals("Alles zugestellt", OutboxTexts.summary(0))
        assertEquals("1 Nachricht wartet", OutboxTexts.summary(1))
        assertEquals("3 Nachrichten warten", OutboxTexts.summary(3))
    }
}
