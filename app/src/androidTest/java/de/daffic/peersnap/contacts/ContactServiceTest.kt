package de.daffic.peersnap.contacts

import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.data.DbTestUtil
import de.daffic.peersnap.data.Direction
import de.daffic.peersnap.data.MessageStatus
import kotlinx.coroutines.flow.first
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

    // --- Mediendateien beim Löschen ---

    private val shredded = mutableListOf<String>()
    private var shredFails = false
    private fun serviceWithShredder() = ContactService(db, node, clock = { 1234L }, shredder = object : de.daffic.peersnap.expiry.FileShredder {
        override fun shred(path: String): Boolean {
            if (shredFails) throw java.io.IOException("nicht löschbar")
            shredded += path
            return true
        }
    })

    private suspend fun mediaMessage(contact: Long, path: String, type: de.daffic.peersnap.data.MessageType, dir: Direction, id: String) =
        db.messageDao().insert(
            DbTestUtil.message(contact, dir, if (dir == Direction.INCOMING) MessageStatus.RECEIVED else MessageStatus.PENDING, type = type)
                .copy(content = path, fileKey = "k", messageId = id),
        )

    @Test fun remove_shredsMediaFilesOfBothDirections_butNotTextOrOthers(): Unit = runBlocking {
        val svc = serviceWithShredder()
        val bob = svc.add(keyBob, "Bob")
        val carl = svc.add(keyCarl, "Carl")
        mediaMessage(bob, "/m/in.enc", de.daffic.peersnap.data.MessageType.IMAGE, Direction.INCOMING, "a")
        mediaMessage(bob, "/m/out.enc", de.daffic.peersnap.data.MessageType.VIDEO, Direction.OUTGOING, "b")
        db.messageDao().insert(DbTestUtil.message(bob).copy(messageId = "t")) // Text
        mediaMessage(carl, "/m/carl.enc", de.daffic.peersnap.data.MessageType.IMAGE, Direction.INCOMING, "c")

        assertTrue(svc.remove(bob))
        assertEquals(setOf("/m/in.enc", "/m/out.enc"), shredded.toSet())
        assertEquals(1, db.messageDao().observeChat(carl).first().size)
    }

    @Test fun remove_ignoresMediaThatAlreadyLostItsFile(): Unit = runBlocking {
        val svc = serviceWithShredder()
        val bob = svc.add(keyBob, "Bob")
        mediaMessage(bob, "", de.daffic.peersnap.data.MessageType.IMAGE, Direction.OUTGOING, "a") // zugestellt, Datei weg
        assertTrue(svc.remove(bob))
        assertTrue(shredded.isEmpty())
    }

    @Test fun remove_stillDeletesContact_whenAFileCannotBeShredded(): Unit = runBlocking {
        val svc = serviceWithShredder()
        val bob = svc.add(keyBob, "Bob")
        mediaMessage(bob, "/m/x.enc", de.daffic.peersnap.data.MessageType.IMAGE, Direction.INCOMING, "a")
        shredFails = true
        assertTrue(svc.remove(bob))
        assertNull(db.contactDao().getById(bob))
        assertTrue(db.messageDao().getMediaFiles(bob).isEmpty()) // Zeilen samt Schlüssel sind weg
        assertFalse(keyBob in node.contacts())
    }

    @Test fun remove_deletesRealFiles(): Unit = runBlocking {
        val svc = ContactService(db, node, clock = { 1234L })
        val bob = svc.add(keyBob, "Bob")
        val file = java.io.File(DbTestUtil.context.cacheDir, "cs-${System.nanoTime()}.enc").apply { writeBytes(ByteArray(100) { 1 }) }
        mediaMessage(bob, file.path, de.daffic.peersnap.data.MessageType.IMAGE, Direction.INCOMING, "a")
        assertTrue(svc.remove(bob))
        assertFalse(file.exists())
    }

    @Test fun remove_unknownContact_touchesNoFiles(): Unit = runBlocking {
        val svc = serviceWithShredder()
        val bob = svc.add(keyBob, "Bob")
        mediaMessage(bob, "/m/x.enc", de.daffic.peersnap.data.MessageType.IMAGE, Direction.INCOMING, "a")
        assertFalse(svc.remove(999))
        assertTrue(shredded.isEmpty())
    }

    @Test fun setTtl_storesValue_andNullResetsToDefault(): Unit = runBlocking {
        val id = service.add(keyBob, "Bob")
        assertTrue(service.setTtl(id, 3_600_000L))
        assertEquals(3_600_000L, db.contactDao().getById(id)!!.ttlMillis)
        assertTrue(service.setTtl(id, null))
        assertNull(db.contactDao().getById(id)!!.ttlMillis)
    }

    @Test fun setTtl_unknownContact_returnsFalse(): Unit = runBlocking {
        assertFalse(service.setTtl(999, 3_600_000L))
    }

    @Test fun setTtl_rejectsNonPositive(): Unit = runBlocking {
        val id = service.add(keyBob, "Bob")
        assertThrows(IllegalArgumentException::class.java) { runBlocking { service.setTtl(id, 0) } }
        assertThrows(IllegalArgumentException::class.java) { runBlocking { service.setTtl(id, -1) } }
        assertNull(db.contactDao().getById(id)!!.ttlMillis)
    }

    @Test fun setTtl_doesNotChangeExistingMessages(): Unit = runBlocking {
        val id = service.add(keyBob, "Bob")
        val mid = db.messageDao().insert(de.daffic.peersnap.data.Message(contactId = id, direction = Direction.OUTGOING, type = de.daffic.peersnap.data.MessageType.TEXT, content = "x", createdAt = 1, status = MessageStatus.PENDING, ttlMillis = 86_400_000L))
        service.setTtl(id, 3_600_000L)
        assertEquals(86_400_000L, db.messageDao().getById(mid)!!.ttlMillis)
    }

    @Test fun setNote_storesTrimmedText_andEmptyClears(): Unit = runBlocking {
        val id = service.add(keyBob, "Bob")
        assertEquals("", db.contactDao().getById(id)!!.note)
        assertTrue(service.setNote(id, "  Kollege aus Köln \n"))
        assertEquals("Kollege aus Köln", db.contactDao().getById(id)!!.note)
        assertTrue(service.setNote(id, "   "))
        assertEquals("", db.contactDao().getById(id)!!.note)
    }

    @Test fun setNote_unknownContact_returnsFalse(): Unit = runBlocking {
        assertFalse(service.setNote(999, "x"))
    }

    @Test fun setNote_limitsLength(): Unit = runBlocking {
        val id = service.add(keyBob, "Bob")
        assertTrue(service.setNote(id, "a".repeat(ContactService.MAX_NOTE_LENGTH)))
        assertThrows(IllegalArgumentException::class.java) { runBlocking { service.setNote(id, "a".repeat(ContactService.MAX_NOTE_LENGTH + 1)) } }
        assertEquals(ContactService.MAX_NOTE_LENGTH, db.contactDao().getById(id)!!.note.length)
    }

    @Test fun noteSurvivesRename(): Unit = runBlocking {
        val id = service.add(keyBob, "Bob")
        service.setNote(id, "Notiz")
        service.rename(id, "Robert")
        assertEquals("Notiz", db.contactDao().getById(id)!!.note)
    }
}
