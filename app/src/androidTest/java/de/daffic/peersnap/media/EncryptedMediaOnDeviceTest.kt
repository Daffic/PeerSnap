package de.daffic.peersnap.media

import de.daffic.peersnap.data.DbTestUtil
import de.daffic.peersnap.data.Direction
import de.daffic.peersnap.data.MessageStatus
import de.daffic.peersnap.data.MessageType
import de.daffic.peersnap.expiry.ExpiryCleaner
import de.daffic.peersnap.expiry.OverwriteFileShredder
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.security.SecureRandom

class EncryptedMediaOnDeviceTest {
    private val dir = File(DbTestUtil.context.cacheDir, "media-test")
    private val store = EncryptedMediaStore(dir)

    @After fun tearDown() { dir.deleteRecursively() }

    @Test fun roundtrip_onAndroidRuntime() {
        val plain = ByteArray(200_000).also { SecureRandom().nextBytes(it) }
        val m = store.write(ByteArrayInputStream(plain))
        assertArrayEquals(plain, store.openStream(m).use { it.readBytes() })
    }

    @Test fun expiredEncryptedMedia_isRemoved_fileAndKeyGone() = runBlocking {
        val db = DbTestUtil.inMemoryDb()
        try {
            val cid = db.contactDao().insert(DbTestUtil.contact())
            val m = store.write(ByteArrayInputStream(ByteArray(1000)))
            val id = db.messageDao().insert(
                DbTestUtil.message(cid, Direction.INCOMING, MessageStatus.RECEIVED, openedAt = 1, ttl = 1)
                    .copy(type = MessageType.VIDEO, content = m.path, fileKey = m.key),
            )
            ExpiryCleaner(db.messageDao(), OverwriteFileShredder()).run(now = 10)
            assertFalse(File(m.path).exists())
            assertNull(db.messageDao().getById(id))   // Schlüssel ist mit der Zeile weg
        } finally {
            db.close()
        }
    }
}
