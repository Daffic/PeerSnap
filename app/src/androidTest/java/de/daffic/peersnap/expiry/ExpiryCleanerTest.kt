package de.daffic.peersnap.expiry

import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.data.DbTestUtil
import de.daffic.peersnap.data.Direction
import de.daffic.peersnap.data.Message
import de.daffic.peersnap.data.MessagePolicy
import de.daffic.peersnap.data.MessageStatus
import de.daffic.peersnap.data.MessageType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException

class ExpiryCleanerTest {
    private lateinit var db: AppDatabase
    private lateinit var dir: File
    private var cid = 0L
    private val now = 100_000_000_000L
    private val dao get() = db.messageDao()

    @Before fun setUp() = runBlocking {
        db = DbTestUtil.inMemoryDb()
        cid = db.contactDao().insert(DbTestUtil.contact())
        dir = File(DbTestUtil.context.cacheDir, "expiry-test").apply { deleteRecursively(); mkdirs() }
    }

    @After fun tearDown() { db.close(); dir.deleteRecursively() }

    private fun cleaner(shredder: FileShredder = OverwriteFileShredder()) = ExpiryCleaner(dao, shredder)

    private fun expiredText() = DbTestUtil.message(
        cid, Direction.INCOMING, MessageStatus.RECEIVED, openedAt = now - 5000, ttl = 1000,
    )

    private fun expiredMedia(file: File) = expiredText().copy(type = MessageType.IMAGE, content = file.path)

    private fun mediaFile(name: String = "m.bin") = File(dir, name).apply { writeBytes(ByteArray(100) { 1 }) }

    @Test fun nothingToClean_returnsZero() = runBlocking {
        assertEquals(0, cleaner().run(now))
    }

    @Test fun expiredText_isRemoved_freshOnesStay() = runBlocking {
        val gone = dao.insert(expiredText())
        val fresh = dao.insert(expiredText().copy(openedAt = now - 10, ttlMillis = 1_000_000))
        assertEquals(1, cleaner().run(now))
        assertNull(dao.getById(gone))
        assertNotNull(dao.getById(fresh))
    }

    @Test fun expiredMedia_fileIsDestroyed_andRowRemoved() = runBlocking {
        val f = mediaFile()
        val id = dao.insert(expiredMedia(f))
        assertEquals(1, cleaner().run(now))
        assertFalse(f.exists())
        assertNull(dao.getById(id))
    }

    @Test fun mediaFileAlreadyMissing_rowIsStillRemoved() = runBlocking {
        val id = dao.insert(expiredMedia(File(dir, "missing.bin")))
        assertEquals(1, cleaner().run(now))
        assertNull(dao.getById(id))
    }

    @Test fun shredFailure_keepsThatRow_othersAreRemoved_andRetrySucceeds() = runBlocking {
        val bad = mediaFile("bad.bin")
        val good = mediaFile("good.bin")
        val badId = dao.insert(expiredMedia(bad))
        val goodId = dao.insert(expiredMedia(good))
        val flaky = object : FileShredder {
            val real = OverwriteFileShredder()
            override fun shred(path: String): Boolean {
                if (path == bad.path) throw IOException("busy")
                return real.shred(path)
            }
        }
        assertEquals(1, cleaner(flaky).run(now))
        assertNotNull(dao.getById(badId))
        assertNull(dao.getById(goodId))
        assertTrue(bad.exists())

        assertEquals(1, cleaner().run(now))
        assertNull(dao.getById(badId))
        assertFalse(bad.exists())
    }

    @Test fun recentNeverOpenedIncoming_isUntouched() = runBlocking {
        val id = dao.insert(expiredText().copy(openedAt = null, createdAt = now - 1000))
        assertEquals(0, cleaner().run(now))
        assertNotNull(dao.getById(id))
    }

    @Test fun oldOutboxMessage_andItsFile_areRemoved() = runBlocking {
        val f = mediaFile()
        val old = DbTestUtil.message(cid, createdAt = now - MessagePolicy.OUTBOX_MAX_AGE_MILLIS)
            .copy(type = MessageType.VIDEO, content = f.path)
        val young = DbTestUtil.message(cid, createdAt = now - MessagePolicy.OUTBOX_MAX_AGE_MILLIS + 1)
        val oldId = dao.insert(old)
        val youngId = dao.insert(young)
        assertEquals(1, cleaner().run(now))
        assertNull(dao.getById(oldId))
        assertFalse(f.exists())
        assertNotNull(dao.getById(youngId))
    }

    @Test fun moreThanSqliteVariableLimit_areAllRemoved() = runBlocking {
        val n = 1200
        db.runInTransaction { runBlocking { repeat(n) { dao.insert(expiredText()) } } }
        assertEquals(n, cleaner().run(now))
        assertEquals(0, dao.getExpired(now).size)
    }

    @Test fun secondRun_isNoop() = runBlocking {
        dao.insert(expiredText())
        cleaner().run(now)
        assertEquals(0, cleaner().run(now))
    }

    @Test fun deliveredOutgoingMedia_withoutFile_isRemovedWithoutTouchingFiles() = runBlocking {
        val calls = mutableListOf<String>()
        val spy = object : FileShredder { override fun shred(path: String): Boolean { calls += path; return false } }
        val id = dao.insert(
            DbTestUtil.message(cid, Direction.OUTGOING, MessageStatus.DELIVERED, openedAt = now - 5000, ttl = 1000)
                .copy(type = MessageType.IMAGE, content = "", fileKey = null),
        )
        assertEquals(1, cleaner(spy).run(now))
        assertNull(dao.getById(id))
        assertTrue(calls.all { it.isEmpty() })
    }

    @Test fun unopenedIncomingMedia_olderThan30Days_isShredded_andRemoved() = runBlocking {
        val f = mediaFile("old.bin")
        val old = dao.insert(
            DbTestUtil.message(cid, Direction.INCOMING, MessageStatus.RECEIVED, createdAt = now - MessagePolicy.UNOPENED_MAX_AGE_MILLIS)
                .copy(type = MessageType.VIDEO, content = f.path, fileKey = "k"),
        )
        val young = dao.insert(
            DbTestUtil.message(cid, Direction.INCOMING, MessageStatus.RECEIVED, createdAt = now - MessagePolicy.UNOPENED_MAX_AGE_MILLIS + 1)
                .copy(type = MessageType.VIDEO, content = mediaFile("young.bin").path, fileKey = "k"),
        )
        assertEquals(1, cleaner().run(now))
        assertFalse(f.exists())
        assertNull(dao.getById(old))
        assertNotNull(dao.getById(young))
    }
}
