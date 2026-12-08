package de.daffic.peersnap.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessagePolicyTest {

    private val hour = 60 * 60 * 1000L
    private val day = 24 * hour
    private val t0 = 1_000_000L

    private fun incoming(
        type: MessageType = MessageType.TEXT,
        openedAt: Long? = null,
        ttl: Long = day,
        views: Int = 0,
    ) = Message(
        contactId = 1, direction = Direction.INCOMING, type = type,
        status = MessageStatus.RECEIVED, content = "x",
        createdAt = t0, openedAt = openedAt, ttlMillis = ttl, viewCount = views,
    )

    private fun outgoing(
        status: MessageStatus = MessageStatus.PENDING,
        createdAt: Long = t0,
        openedAt: Long? = null,
    ) = Message(
        contactId = 1, direction = Direction.OUTGOING, type = MessageType.TEXT,
        status = status, content = "x", createdAt = createdAt,
        openedAt = openedAt, ttlMillis = day,
    )

    // --- expiresAt ---

    @Test fun expiresAt_isNull_whenNeverOpened() {
        assertNull(MessagePolicy.expiresAt(incoming()))
    }

    @Test fun expiresAt_isOpenedAtPlusTtl() {
        assertEquals(t0 + 5 + day, MessagePolicy.expiresAt(incoming(openedAt = t0 + 5)))
    }

    // --- isExpired ---

    @Test fun neverOpened_incoming_notExpired_justBeforeLimit() {
        assertFalse(MessagePolicy.isExpired(incoming(), now = t0 + MessagePolicy.UNOPENED_MAX_AGE_MILLIS - 1))
    }

    @Test fun neverOpened_incoming_expired_atLimit_andAfter() {
        assertTrue(MessagePolicy.isExpired(incoming(), now = t0 + MessagePolicy.UNOPENED_MAX_AGE_MILLIS))
        assertTrue(MessagePolicy.isExpired(incoming(), now = t0 + 1000 * day))
    }

    @Test fun unopenedLimit_isThirtyDays() {
        assertEquals(30 * day, MessagePolicy.UNOPENED_MAX_AGE_MILLIS)
    }

    @Test fun opened_incoming_followsTtl_notTheUnopenedLimit() {
        val m = incoming(openedAt = t0 + 30 * day - 1) // geöffnet kurz vor dem Limit, TTL 1 Tag
        assertFalse(MessagePolicy.isExpired(m, now = t0 + 30 * day + 1))
        assertFalse(MessagePolicy.isExpired(m, now = t0 + 31 * day - 2))
        assertTrue(MessagePolicy.isExpired(m, now = t0 + 31 * day - 1))
    }

    @Test fun neverOpened_incoming_cannotBeViewed_afterLimit() {
        assertEquals(null, MessagePolicy.open(incoming(), now = t0 + MessagePolicy.UNOPENED_MAX_AGE_MILLIS))
    }

    @Test fun opened_notExpired_beforeTtl() {
        assertFalse(MessagePolicy.isExpired(incoming(openedAt = t0), now = t0 + day - 1))
    }

    @Test fun opened_expired_exactlyAtTtl() {
        assertTrue(MessagePolicy.isExpired(incoming(openedAt = t0), now = t0 + day))
    }

    @Test fun pendingOutgoing_notExpired_justBeforeOutboxLimit() {
        val m = outgoing()
        assertFalse(MessagePolicy.isExpired(m, now = t0 + MessagePolicy.OUTBOX_MAX_AGE_MILLIS - 1))
    }

    @Test fun pendingOutgoing_expired_atOutboxLimit() {
        val m = outgoing()
        assertTrue(MessagePolicy.isExpired(m, now = t0 + MessagePolicy.OUTBOX_MAX_AGE_MILLIS))
    }

    @Test fun deliveredOutgoing_notOpened_neverExpires() {
        val m = outgoing(status = MessageStatus.DELIVERED)
        assertFalse(MessagePolicy.isExpired(m, now = t0 + 1000 * day))
    }

    @Test fun deliveredOutgoing_expires_afterPeerOpened() {
        val m = outgoing(status = MessageStatus.DELIVERED, openedAt = t0)
        assertTrue(MessagePolicy.isExpired(m, now = t0 + day))
    }

    // --- open (Empfänger öffnet) ---

    @Test fun open_firstTime_setsOpenedAtAndCountsView() {
        val opened = MessagePolicy.open(incoming(), now = t0 + 10)!!
        assertEquals(t0 + 10, opened.openedAt)
        assertEquals(1, opened.viewCount)
    }

    @Test fun open_again_keepsOpenedAt() {
        val first = MessagePolicy.open(incoming(), now = t0 + 10)!!
        val second = MessagePolicy.open(first, now = t0 + 99)!!
        assertEquals(t0 + 10, second.openedAt)
        assertEquals(2, second.viewCount)
    }

    @Test fun open_expiredMessage_returnsNull() {
        val m = incoming(openedAt = t0)
        assertNull(MessagePolicy.open(m, now = t0 + day))
    }

    @Test fun text_canBeOpenedManyTimes() {
        var m = incoming(type = MessageType.TEXT)
        repeat(10) { m = MessagePolicy.open(m, now = t0 + it)!! }
        assertEquals(10, m.viewCount)
    }

    @Test fun image_allowsViewAndOneReplay_thenDenies() {
        var m = incoming(type = MessageType.IMAGE)
        m = MessagePolicy.open(m, now = t0)!!
        m = MessagePolicy.open(m, now = t0 + 1)!!
        assertNull(MessagePolicy.open(m, now = t0 + 2))
    }

    @Test fun video_allowsViewAndOneReplay_thenDenies() {
        val m = incoming(type = MessageType.VIDEO, openedAt = t0, views = 2)
        assertFalse(MessagePolicy.canView(m, now = t0 + 1))
    }

    @Test fun canView_false_forOutgoing() {
        assertFalse(MessagePolicy.canView(outgoing(), now = t0))
    }

    // --- markOpenedByPeer (Receipt für ausgehende Nachricht) ---

    @Test fun peerReceipt_setsOpenedAt() {
        val m = MessagePolicy.markOpenedByPeer(outgoing(status = MessageStatus.DELIVERED), at = t0 + 7)
        assertEquals(t0 + 7, m.openedAt)
    }

    @Test fun peerReceipt_duplicate_keepsFirstOpenedAt() {
        val first = MessagePolicy.markOpenedByPeer(outgoing(status = MessageStatus.DELIVERED), at = t0 + 7)
        val dup = MessagePolicy.markOpenedByPeer(first, at = t0 + 500)
        assertEquals(t0 + 7, dup.openedAt)
    }
}
