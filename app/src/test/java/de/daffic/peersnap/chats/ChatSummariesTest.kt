package de.daffic.peersnap.chats

import de.daffic.peersnap.data.Contact
import de.daffic.peersnap.data.Direction
import de.daffic.peersnap.data.MediaSource
import de.daffic.peersnap.data.Message
import de.daffic.peersnap.data.MessagePolicy
import de.daffic.peersnap.data.MessageStatus
import de.daffic.peersnap.data.MessageType
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSummariesTest {
    private val now = 1_000_000_000_000L
    private val day = 24 * 60 * 60 * 1000L
    private val alice = Contact(id = 1, publicKey = "a", alias = "Alice", pairedAt = 0, verified = true)
    private val bob = Contact(id = 2, publicKey = "b", alias = "bob", pairedAt = 0, verified = true)
    private val carl = Contact(id = 3, publicKey = "c", alias = "Carl", pairedAt = 0, verified = true)
    private var nextId = 1L

    private fun msg(
        contact: Contact,
        dir: Direction,
        type: MessageType = MessageType.TEXT,
        at: Long = now - 1000,
        opened: Long? = null,
        status: MessageStatus = if (dir == Direction.INCOMING) MessageStatus.RECEIVED else MessageStatus.DELIVERED,
        content: String = "hallo",
        views: Int = 0,
        ttl: Long = day,
    ) = Message(
        id = nextId++, contactId = contact.id, direction = dir, type = type, status = status, content = content,
        createdAt = at, openedAt = opened, ttlMillis = ttl, viewCount = views,
        source = if (type == MessageType.TEXT) null else MediaSource.CAMERA,
    )

    private fun build(contacts: List<Contact>, vararg m: Message) = ChatSummaries.build(contacts, m.toList(), now)

    // --- Zusammenfassung ---

    @Test fun contactWithoutMessages_hasEmptyPreview() {
        val s = build(listOf(alice)).single()
        assertEquals(Preview.Empty, s.preview)
        assertEquals(null, s.lastAt)
        assertEquals(0, s.unread)
    }

    @Test fun unopenedIncomingText_doesNotRevealTheText_andCountsAsUnread() {
        val s = build(listOf(alice), msg(alice, Direction.INCOMING, content = "geheim")).single()
        assertEquals(Preview.Incoming(MessageType.TEXT, opened = false, text = null), s.preview)
        assertEquals(1, s.unread)
    }

    @Test fun openedIncomingText_showsTheText_andIsNotUnread() {
        val s = build(listOf(alice), msg(alice, Direction.INCOMING, content = "hi", opened = now - 500)).single()
        assertEquals(Preview.Incoming(MessageType.TEXT, opened = true, text = "hi"), s.preview)
        assertEquals(0, s.unread)
    }

    @Test fun incomingMedia_unviewed_thenViewed_thenExhausted() {
        val fresh = build(listOf(alice), msg(alice, Direction.INCOMING, MessageType.IMAGE)).single()
        assertEquals(Preview.Incoming(MessageType.IMAGE, opened = false, text = null), fresh.preview)
        assertEquals(1, fresh.unread)
        val seen = build(listOf(alice), msg(alice, Direction.INCOMING, MessageType.VIDEO, opened = now - 10, views = 1)).single()
        assertEquals(Preview.Incoming(MessageType.VIDEO, opened = true, text = null), seen.preview)
        assertEquals(0, seen.unread)
    }

    @Test fun outgoing_states() {
        fun state(m: Message) = (build(listOf(alice), m).single().preview as Preview.Outgoing).state
        assertEquals(OutState.WAITING, state(msg(alice, Direction.OUTGOING, status = MessageStatus.PENDING)))
        assertEquals(OutState.DELIVERED, state(msg(alice, Direction.OUTGOING)))
        assertEquals(OutState.OPENED, state(msg(alice, Direction.OUTGOING, opened = now - 5)))
    }

    @Test fun outgoingPreview_carriesTheMessageType() {
        val p = build(listOf(alice), msg(alice, Direction.OUTGOING, MessageType.VIDEO)).single().preview
        assertEquals(Preview.Outgoing(MessageType.VIDEO, OutState.DELIVERED), p)
    }

    @Test fun lastMessage_wins_byTimeThenId() {
        val a = msg(alice, Direction.INCOMING, at = now - 300)
        val b = msg(alice, Direction.OUTGOING, at = now - 100)
        val c = msg(alice, Direction.INCOMING, at = now - 200)
        val s = build(listOf(alice), a, b, c).single()
        assertTrue(s.preview is Preview.Outgoing)
        assertEquals(now - 100, s.lastAt)
        val tieA = msg(alice, Direction.INCOMING, at = now - 50)
        val tieB = msg(alice, Direction.OUTGOING, at = now - 50)
        assertTrue(build(listOf(alice), tieA, tieB).single().preview is Preview.Outgoing) // höhere ID gewinnt
    }

    @Test fun expiredMessages_areIgnored() {
        val expired = msg(alice, Direction.INCOMING, opened = now - 2 * day, ttl = day, at = now - 3 * day)
        val s = build(listOf(alice), expired).single()
        assertEquals(Preview.Empty, s.preview)
        assertEquals(null, s.lastAt)
    }

    @Test fun staleUnopenedIncoming_isIgnored_afterThirtyDays() {
        val old = msg(alice, Direction.INCOMING, at = now - MessagePolicy.UNOPENED_MAX_AGE_MILLIS)
        val s = build(listOf(alice), old).single()
        assertEquals(0, s.unread)
        assertEquals(Preview.Empty, s.preview)
    }

    @Test fun unread_countsOnlyUnopenedIncoming() {
        val s = build(
            listOf(alice),
            msg(alice, Direction.INCOMING),
            msg(alice, Direction.INCOMING, MessageType.IMAGE),
            msg(alice, Direction.INCOMING, opened = now - 5),
            msg(alice, Direction.OUTGOING),
        ).single()
        assertEquals(2, s.unread)
    }

    @Test fun messagesOfOtherContacts_doNotLeak() {
        val list = build(listOf(alice, bob), msg(alice, Direction.INCOMING), msg(bob, Direction.OUTGOING))
        assertEquals(1, list.first { it.contact.id == 1L }.unread)
        assertEquals(0, list.first { it.contact.id == 2L }.unread)
    }

    @Test fun messagesOfUnknownContacts_areIgnored() {
        assertEquals(1, build(listOf(alice), msg(carl, Direction.INCOMING)).size)
    }

    // --- Sortierung ---

    @Test fun sortedByLatestActivity_thenContactsWithoutMessagesByAlias() {
        val list = build(
            listOf(carl, bob, alice),
            msg(bob, Direction.INCOMING, at = now - 500),
            msg(alice, Direction.INCOMING, at = now - 100),
        )
        assertEquals(listOf("Alice", "bob", "Carl"), list.map { it.contact.alias })
    }

    @Test fun aliasOrder_ignoresCase_forContactsWithoutMessages() {
        val list = build(listOf(carl, bob, alice))
        assertEquals(listOf("Alice", "bob", "Carl"), list.map { it.contact.alias })
    }

    // --- Zeit-Gruppen ---

    private val zone = ZoneOffset.UTC as ZoneId
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int) =
        java.time.LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()

    private val today = at(2026, 12, 9, 15, 30) // Mittwoch

    @Test fun bucket_today_keepsLocalTime() {
        assertEquals(TimeBucket.Today(LocalTime.of(0, 0)), ChatSummaries.bucket(at(2026, 12, 9, 0, 0), today, zone))
        assertEquals(TimeBucket.Today(LocalTime.of(15, 29)), ChatSummaries.bucket(at(2026, 12, 9, 15, 29), today, zone))
    }

    @Test fun bucket_yesterday_acrossMidnight() {
        assertEquals(TimeBucket.Yesterday, ChatSummaries.bucket(at(2026, 12, 8, 23, 59), today, zone))
        assertEquals(TimeBucket.Yesterday, ChatSummaries.bucket(at(2026, 12, 8, 0, 0), today, zone))
    }

    @Test fun bucket_withinLastSixDays_isWeekday() {
        assertEquals(TimeBucket.ThisWeek(DayOfWeek.MONDAY), ChatSummaries.bucket(at(2026, 12, 7, 10, 0), today, zone))
        assertEquals(TimeBucket.ThisWeek(DayOfWeek.THURSDAY), ChatSummaries.bucket(at(2026, 12, 3, 10, 0), today, zone)) // 6 Tage her
    }

    @Test fun bucket_sevenDaysOrMore_isDate() {
        assertEquals(TimeBucket.Older(LocalDate.of(2026, 12, 2)), ChatSummaries.bucket(at(2026, 12, 2, 10, 0), today, zone))
        assertEquals(TimeBucket.Older(LocalDate.of(2025, 1, 1)), ChatSummaries.bucket(at(2025, 1, 1, 10, 0), today, zone))
    }

    @Test fun bucket_futureTimestamp_isTreatedAsToday() {
        assertEquals(TimeBucket.Today(LocalTime.of(16, 0)), ChatSummaries.bucket(at(2026, 12, 9, 16, 0), today, zone))
        assertTrue(ChatSummaries.bucket(at(2026, 12, 11, 9, 0), today, zone) is TimeBucket.Today)
    }

    @Test fun bucket_usesTheGivenTimeZone_forDayBoundaries() {
        val berlin = ZoneId.of("Europe/Berlin")
        val lateUtc = at(2026, 12, 8, 23, 30) // 00:30 am 9.12. in Berlin
        assertEquals(TimeBucket.Today(LocalTime.of(0, 30)), ChatSummaries.bucket(lateUtc, today, berlin))
        assertEquals(TimeBucket.Yesterday, ChatSummaries.bucket(lateUtc, today, zone))
    }
}
