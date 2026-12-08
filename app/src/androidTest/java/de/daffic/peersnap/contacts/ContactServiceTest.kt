package de.daffic.peersnap.contacts

import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.data.DbTestUtil
import de.daffic.peersnap.data.Direction
import de.daffic.peersnap.data.MessageStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import uniffi.peersnap_core.CoreException
import uniffi.peersnap_core.MessageListener
import uniffi.peersnap_core.NetworkMode
import uniffi.peersnap_core.Node
import uniffi.peersnap_core.publicKeyFromSecret
import uniffi.peersnap_core.startNode

class ContactServiceTest {
    private lateinit var db: AppDatabase
    private lateinit var node: Node
    private lateinit var service: ContactService
    private val keyBob = publicKeyFromSecret(ByteArray(32) { 2 })
    private val keyCarl = publicKeyFromSecret(ByteArray(32) { 3 })

    @Before fun setUp() = runBlocking {
        db = DbTestUtil.inMemoryDb()
        node = startNode(ByteArray(32) { 1 }, object : MessageListener {
            override fun onMessage(peer: String, payload: ByteArray) = true
        }, NetworkMode.LOCAL_ONLY)
        service = ContactService(db, node, clock = { 1234L })
    }

    @After fun tearDown() = runBlocking { node.shutdown(); db.close() }

    @Test fun add_storesContact_andAllowsItInNode(): Unit = runBlocking {
        val id = service.add(keyBob, "Bob")
        val c = db.contactDao().getById(id)!!
        assertEquals(keyBob, c.publicKey)
        assertEquals("Bob", c.alias)
        assertEquals(1234L, c.pairedAt)
        assertFalse(c.verified)
        assertNull(c.ttlMillis)
        assertTrue(keyBob in node.contacts())
    }

    @Test fun add_withVerifiedFlag_isStored(): Unit = runBlocking {
        val id = service.add(keyBob, "Bob", verified = true)
        assertTrue(db.contactDao().getById(id)!!.verified)
    }

    @Test fun add_trimsAlias_andNormalizesKeyCase(): Unit = runBlocking {
        val id = service.add("  ${keyBob.uppercase()}  ", "  Bob  ")
        val c = db.contactDao().getById(id)!!
        assertEquals(keyBob, c.publicKey)
        assertEquals("Bob", c.alias)
    }

    @Test fun add_invalidKey_isRejected_andNothingChanges(): Unit = runBlocking {
        assertThrows(CoreException.InvalidPublicKey::class.java) { runBlocking { service.add("kaputt", "X") } }
        assertTrue(db.contactDao().getAll().isEmpty())
        assertTrue(node.contacts().isEmpty())
    }

    @Test fun add_blankOrTooLongAlias_isRejected(): Unit = runBlocking {
        for (bad in listOf("", "   ", "x".repeat(ContactService.MAX_ALIAS_LENGTH + 1))) {
            assertThrows(bad, IllegalArgumentException::class.java) { runBlocking { service.add(keyBob, bad) } }
        }
        service.add(keyBob, "x".repeat(ContactService.MAX_ALIAS_LENGTH))
    }

    @Test fun add_ownKey_isRejected(): Unit = runBlocking {
        assertThrows(IllegalArgumentException::class.java) { runBlocking { service.add(node.publicKey(), "Ich") } }
        assertTrue(db.contactDao().getAll().isEmpty())
    }

    @Test fun add_duplicate_throws_andKeepsExistingContactAllowed(): Unit = runBlocking {
        service.add(keyBob, "Bob")
        assertThrows(DuplicateContactException::class.java) { runBlocking { service.add(keyBob, "Anderer") } }
        assertEquals(1, db.contactDao().getAll().size)
        assertTrue("Allow-List muss erhalten bleiben", keyBob in node.contacts())
    }

    @Test fun sameAlias_forDifferentKeys_isAllowed(): Unit = runBlocking {
        service.add(keyBob, "Max")
        service.add(keyCarl, "Max")
        assertEquals(2, db.contactDao().getAll().size)
    }

    @Test fun remove_deletesContactAndMessages_andRevokesAccess(): Unit = runBlocking {
        val id = service.add(keyBob, "Bob")
        db.messageDao().insert(DbTestUtil.message(id, Direction.OUTGOING, MessageStatus.PENDING))
        assertTrue(service.remove(id))
        assertNull(db.contactDao().getById(id))
        assertTrue(db.messageDao().getOutbox().isEmpty())
        assertFalse(keyBob in node.contacts())
    }

    @Test fun remove_unknownId_returnsFalse(): Unit = runBlocking {
        assertFalse(service.remove(999))
    }

    @Test fun rename_updatesAlias_withSameValidation(): Unit = runBlocking {
        val id = service.add(keyBob, "Bob")
        assertTrue(service.rename(id, "  Robert "))
        assertEquals("Robert", db.contactDao().getById(id)!!.alias)
        assertThrows(IllegalArgumentException::class.java) { runBlocking { service.rename(id, " ") } }
        assertEquals("Robert", db.contactDao().getById(id)!!.alias)
        assertFalse(service.rename(999, "X"))
    }
}
