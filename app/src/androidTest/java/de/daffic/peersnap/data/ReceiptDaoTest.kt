package de.daffic.peersnap.data

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class ReceiptDaoTest {
    private lateinit var db: AppDatabase
    private var c1 = 0L
    private var c2 = 0L

    @Before fun setUp() = runBlocking {
        db = DbTestUtil.inMemoryDb()
        c1 = db.contactDao().insert(DbTestUtil.contact("k1", "A"))
        c2 = db.contactDao().insert(DbTestUtil.contact("k2", "B"))
    }

    @After fun tearDown() = db.close()

    private suspend fun incoming(contact: Long, type: MessageType = MessageType.TEXT, openedAt: Long? = null, id: String) =
        db.messageDao().insert(
            DbTestUtil.message(contact, Direction.INCOMING, MessageStatus.RECEIVED, openedAt = openedAt, type = type)
                .copy(messageId = id),
        )

    @Test fun openTextMessages_opensOnlyUnopenedIncomingTextOfThatContact() = runBlocking {
        val dao = db.messageDao()
        val a = incoming(c1, id = "a")
        val already = incoming(c1, openedAt = 50, id = "b")
        val image = incoming(c1, type = MessageType.IMAGE, id = "c")
        val other = incoming(c2, id = "d")
        val out = dao.insert(DbTestUtil.message(c1).copy(messageId = "e"))

        assertEquals(1, dao.openTextMessages(c1, now = 100))

        assertEquals(100L, dao.getById(a)!!.openedAt)
        assertEquals(50L, dao.getById(already)!!.openedAt)
        assertNull(dao.getById(image)!!.openedAt)
        assertNull(dao.getById(other)!!.openedAt)
        assertNull(dao.getById(out)!!.openedAt)
    }

    @Test fun openTextMessages_isIdempotent() = runBlocking {
        incoming(c1, id = "a")
        assertEquals(1, db.messageDao().openTextMessages(c1, 100))
        assertEquals(0, db.messageDao().openTextMessages(c1, 200))
    }

    @Test fun unsentReceipts_areOpenedIncomingWithoutReceipt_oldestFirst() = runBlocking {
        val dao = db.messageDao()
        val second = incoming(c1, openedAt = 20, id = "a")
        val first = incoming(c2, openedAt = 10, id = "b")
        incoming(c1, id = "unopened")
        val sentAlready = incoming(c1, openedAt = 5, id = "c")
        dao.markReceiptSent(sentAlready, 6)
        dao.insert(DbTestUtil.message(c1, openedAt = 1).copy(messageId = "outgoing"))

        assertEquals(listOf(first, second), dao.getUnsentReceipts().map { it.id })
    }

    @Test fun markReceiptSent_storesTimestamp() = runBlocking {
        val id = incoming(c1, openedAt = 1, id = "a")
        db.messageDao().markReceiptSent(id, 77)
        assertEquals(77L, db.messageDao().getById(id)!!.receiptSentAt)
    }
}
