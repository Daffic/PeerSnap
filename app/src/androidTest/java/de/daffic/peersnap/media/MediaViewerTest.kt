package de.daffic.peersnap.media

import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.data.DbTestUtil
import de.daffic.peersnap.data.Direction
import de.daffic.peersnap.data.Message
import de.daffic.peersnap.data.MessageStatus
import de.daffic.peersnap.data.MessageType
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class MediaViewerTest {
    private lateinit var db: AppDatabase
    private val now = AtomicLong(10_000)
    private lateinit var viewer: MediaViewer
    private var contact = 0L
    private val ttl = 5_000L

    @Before fun setUp() = runBlocking {
        db = DbTestUtil.inMemoryDb()
        contact = db.contactDao().insert(DbTestUtil.contact())
        viewer = MediaViewer(db, clock = { now.get() })
    }

    @After fun tearDown() { db.close() }

    private suspend fun media(
        direction: Direction = Direction.INCOMING,
        type: MessageType = MessageType.IMAGE,
        path: String = "/m/a.enc",
        key: String? = "k",
        openedAt: Long? = null,
        views: Int = 0,
    ): Long = db.messageDao().insert(
        Message(
            contactId = contact, direction = direction, type = type,
            status = if (direction == Direction.INCOMING) MessageStatus.RECEIVED else MessageStatus.DELIVERED,
            content = path, createdAt = 1, ttlMillis = ttl, fileKey = key, openedAt = openedAt, viewCount = views,
        ),
    )

    private suspend fun row(id: Long) = db.messageDao().getById(id)!!

    @Test fun firstOpen_startsTimer_andLeavesOneReplay() = runBlocking {
        val id = media()
        val v = viewer.open(id)!!
        assertEquals(1, v.viewsLeft)
        assertEquals(10_000L + ttl, v.expiresAt)
        assertEquals("/m/a.enc", v.stored.path)
        assertEquals("k", v.stored.key)
        val m = row(id)
        assertEquals(10_000L, m.openedAt)
        assertEquals(1, m.viewCount)
    }

    @Test fun replay_isAllowedOnce_timerStaysAtFirstOpen() = runBlocking {
        val id = media()
        viewer.open(id)
        now.set(12_000)
        val v = viewer.open(id)!!
        assertEquals(0, v.viewsLeft)
        assertEquals(10_000L + ttl, v.expiresAt)
        assertEquals(10_000L, row(id).openedAt)
        assertEquals(2, row(id).viewCount)
    }

    @Test fun thirdOpen_isRefused_andChangesNothing() = runBlocking {
        val id = media()
        viewer.open(id); viewer.open(id)
        val before = row(id)
        assertNull(viewer.open(id))
        assertEquals(before, row(id))
    }

    @Test fun afterExpiry_openIsRefused_exactlyAtTheBoundary() = runBlocking {
        val id = media(openedAt = 10_000, views = 1)
        now.set(10_000 + ttl - 1)
        assertNotNull(viewer.open(id))
        val id2 = media(openedAt = 10_000, views = 1)
        now.set(10_000 + ttl)
        assertNull(viewer.open(id2))
        assertEquals(1, row(id2).viewCount)
    }

    @Test fun notViewable_cases_returnNull() = runBlocking {
        assertNull(viewer.open(999))
        assertNull(viewer.open(media(direction = Direction.OUTGOING)))
        assertNull(viewer.open(media(type = MessageType.TEXT)))
        val noKey = media(key = null)
        assertNull(viewer.open(noKey))
        assertNull(viewer.open(media(path = "")))
        assertEquals(0, row(noKey).viewCount)
        assertNull(row(noKey).openedAt)
    }

    @Test fun parallelOpens_neverExceedTwoViews() = runBlocking {
        val id = media()
        val results = (1..8).map { async { viewer.open(id) } }.awaitAll()
        assertEquals(2, results.count { it != null })
        assertEquals(2, row(id).viewCount)
    }

    @Test fun firstOpen_createsAReceiptToSend_replayDoesNot() = runBlocking {
        val id = media()
        viewer.open(id)
        assertEquals(listOf(id), db.messageDao().getUnsentReceipts().map { it.id })
        db.messageDao().markReceiptSent(id, 11_000)
        now.set(12_000)
        viewer.open(id)
        assertEquals(emptyList<Long>(), db.messageDao().getUnsentReceipts().map { it.id })
        assertEquals(11_000L, row(id).receiptSentAt)
    }

    @Test fun video_behavesLikeImage() = runBlocking {
        val id = media(type = MessageType.VIDEO)
        assertNotNull(viewer.open(id)); assertNotNull(viewer.open(id)); assertNull(viewer.open(id))
    }
}
