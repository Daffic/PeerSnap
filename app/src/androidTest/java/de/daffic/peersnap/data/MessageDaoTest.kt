package de.daffic.peersnap.data

import android.database.sqlite.SQLiteConstraintException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class MessageDaoTest {
    private lateinit var db: AppDatabase
    private val msgs get() = db.messageDao()
    private var cid = 0L
    private var otherCid = 0L

    @Before fun setUp() = runBlocking {
        db = DbTestUtil.inMemoryDb()
        cid = db.contactDao().insert(DbTestUtil.contact(key = "a"))
        otherCid = db.contactDao().insert(DbTestUtil.contact(key = "b"))
    }

    @After fun tearDown() { db.close() }

    private fun m(
        contact: Long = cid,
        direction: Direction = Direction.OUTGOING,
        status: MessageStatus = MessageStatus.PENDING,
        createdAt: Long = 1000,
        openedAt: Long? = null,
        ttl: Long = 1000,
    ) = DbTestUtil.message(contact, direction, status, createdAt, openedAt, ttl)

    @Test fun insert_thenGet_roundtrip_withAllFields() = runBlocking {
        val original = Message(
            contactId = cid, direction = Direction.INCOMING, type = MessageType.IMAGE,
            source = MediaSource.GALLERY, status = MessageStatus.RECEIVED, content = "/f/1",
            createdAt = 10, openedAt = 20, ttlMillis = 30, viewCount = 1, retryCount = 2, lastAttemptAt = 40, fileKey = "ab".repeat(32),
        )
        val id = msgs.insert(original)
        assertEquals(original.copy(id = id), msgs.getById(id))
    }

    @Test fun getById_unknown_returnsNull() = runBlocking { assertNull(msgs.getById(999)) }

    @Test(expected = SQLiteConstraintException::class)
    fun insert_withUnknownContact_throws(): Unit = runBlocking { msgs.insert(m(contact = 9999)) }

    @Test fun update_persistsChanges() = runBlocking {
        val id = msgs.insert(m())
        msgs.update(msgs.getById(id)!!.copy(status = MessageStatus.DELIVERED, retryCount = 3))
        assertEquals(MessageStatus.DELIVERED, msgs.getById(id)!!.status)
        assertEquals(3, msgs.getById(id)!!.retryCount)
    }

    @Test fun observeChat_onlyThatContact_orderedByCreatedAt() = runBlocking {
        msgs.insert(m(createdAt = 30))
        msgs.insert(m(createdAt = 10))
        msgs.insert(m(contact = otherCid, createdAt = 20))
        assertEquals(listOf(10L, 30L), msgs.observeChat(cid).first().map { it.createdAt })
    }

    @Test fun outbox_onlyOutgoingPending_oldestFirst() = runBlocking {
        msgs.insert(m(createdAt = 20))
        msgs.insert(m(createdAt = 10))
        msgs.insert(m(status = MessageStatus.DELIVERED))
        msgs.insert(m(direction = Direction.INCOMING, status = MessageStatus.RECEIVED))
        assertEquals(listOf(10L, 20L), msgs.getOutbox().map { it.createdAt })
        assertEquals(listOf(10L, 20L), msgs.observeOutbox().first().map { it.createdAt })
    }

    @Test fun deletingContact_cascadesMessages() = runBlocking {
        val id = msgs.insert(m())
        db.contactDao().deleteById(cid)
        assertNull(msgs.getById(id))
    }

    @Test fun deleteByIds_removesOnlyThose() = runBlocking {
        val a = msgs.insert(m())
        val b = msgs.insert(m())
        msgs.deleteByIds(listOf(a))
        assertNull(msgs.getById(a))
        assertEquals(b, msgs.getById(b)!!.id)
    }

    @Test fun deleteByIds_emptyList_isNoop() = runBlocking {
        val a = msgs.insert(m())
        msgs.deleteByIds(emptyList())
        assertEquals(a, msgs.getById(a)!!.id)
    }

    /** SQL-Abfrage und MessagePolicy müssen identisch entscheiden. */
    @Test fun getExpired_matchesPolicy_forAllCases() = runBlocking {
        val now = 100_000_000_000L
        val outbox = MessagePolicy.OUTBOX_MAX_AGE_MILLIS
        val cases = listOf(
            m(openedAt = null, status = MessageStatus.DELIVERED),                         // nie geöffnet
            m(openedAt = now - 999, ttl = 1000, status = MessageStatus.DELIVERED),        // knapp nicht abgelaufen
            m(openedAt = now - 1000, ttl = 1000, status = MessageStatus.DELIVERED),       // genau abgelaufen
            m(direction = Direction.INCOMING, status = MessageStatus.RECEIVED, openedAt = now - 5000, ttl = 1000),
            m(direction = Direction.INCOMING, status = MessageStatus.RECEIVED),           // eingehend, ungeöffnet, uralt
            m(direction = Direction.INCOMING, status = MessageStatus.RECEIVED, createdAt = now - MessagePolicy.UNOPENED_MAX_AGE_MILLIS + 1),
            m(direction = Direction.INCOMING, status = MessageStatus.RECEIVED, createdAt = now - MessagePolicy.UNOPENED_MAX_AGE_MILLIS),
            m(direction = Direction.INCOMING, status = MessageStatus.RECEIVED, createdAt = now - MessagePolicy.UNOPENED_MAX_AGE_MILLIS - 9, openedAt = now - 1, ttl = 1_000_000), // geöffnet: nur TTL zählt
            m(direction = Direction.OUTGOING, status = MessageStatus.DELIVERED, createdAt = now - MessagePolicy.UNOPENED_MAX_AGE_MILLIS - 9), // ausgehend zugestellt: nie
            m(createdAt = now - outbox + 1),                                              // Outbox knapp jung
            m(createdAt = now - outbox),                                                  // Outbox genau alt
            m(createdAt = now - outbox - 5),                                              // Outbox alt
            m(createdAt = now - outbox, openedAt = now - 1, ttl = 1_000_000),             // Outbox zählt nach createdAt
        )
        val ids = cases.map { msgs.insert(it) }
        val expectedIds = ids.filterIndexed { i, id -> MessagePolicy.isExpired(cases[i].copy(id = id), now) }.toSet()
        val actualIds = msgs.getExpired(now, outbox).map { it.id }.toSet()
        assertEquals(expectedIds, actualIds)
        assertEquals(true, expectedIds.isNotEmpty() && expectedIds.size < ids.size)
    }

    @Test fun markDelivered_changesOnlyStatus_keepingOpenedAt() = runBlocking {
        val id = msgs.insert(m(openedAt = 777))
        msgs.markDelivered(id)
        val after = msgs.getById(id)!!
        assertEquals(MessageStatus.DELIVERED, after.status)
        assertEquals(777L, after.openedAt)
    }

    @Test fun recordAttempt_incrementsCounter_andSetsTime() = runBlocking {
        val id = msgs.insert(m())
        msgs.recordAttempt(id, 4242)
        msgs.recordAttempt(id, 5000)
        val after = msgs.getById(id)!!
        assertEquals(2, after.retryCount)
        assertEquals(5000L, after.lastAttemptAt)
    }
}
