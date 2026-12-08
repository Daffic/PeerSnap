package de.daffic.peersnap.session

import de.daffic.peersnap.AppContainer
import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.data.DbTestUtil
import de.daffic.peersnap.data.Direction
import de.daffic.peersnap.data.MessageStatus
import de.daffic.peersnap.security.AppSecrets
import de.daffic.peersnap.security.AuthRequiredException
import de.daffic.peersnap.security.DeviceNotSecureException
import de.daffic.peersnap.security.KeyInvalidatedException
import de.daffic.peersnap.security.SecretCorruptedException
import kotlinx.coroutines.Dispatchers
import uniffi.peersnap_core.CoreException
import uniffi.peersnap_core.NetworkMode
import uniffi.peersnap_core.publicKeyFromSecret
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSessionTest {
    private var loadCalls = 0
    private var scheduleCalls = 0
    private var resetCalls = 0
    private var loader: () -> AppSecrets = { AppSecrets(ByteArray(32) { 1 }, ByteArray(32) { 2 }) }
    private var opener: (ByteArray) -> AppDatabase = { DbTestUtil.inMemoryDb() }
    private var lastDb: AppDatabase? = null
    private val localNode: suspend (ByteArray, uniffi.peersnap_core.MessageListener) -> uniffi.peersnap_core.Node =
        { secret, listener -> uniffi.peersnap_core.startNode(secret, listener, NetworkMode.LOCAL_ONLY) }
    private fun keyOf(n: Int) = publicKeyFromSecret(ByteArray(32) { n.toByte() })

    private val session = AppSession(
        loadSecrets = { loadCalls++; loader() },
        openDatabase = { pass -> opener(pass).also { lastDb = it } },
        scheduleExpiry = { scheduleCalls++ },
        wipeAll = { resetCalls++ },
        clock = { 10_000L },
        startNode = localNode,
    )

    @After fun tearDown() {
        runBlocking { session.lock() }
        AppContainer.cleaner = null
    }

    private fun assertNothingLeftOpen() {
        assertNull(AppContainer.cleaner)
        assertEquals(0, scheduleCalls)
    }

    @Test fun initialState_isLocked() {
        assertEquals(SessionState.Locked, session.state.value)
    }

    @Test fun unlock_success_setsUpEverything() = runBlocking {
        session.unlock()
        val state = session.state.value as SessionState.Unlocked
        assertNotNull(AppContainer.cleaner)
        assertEquals(1, scheduleCalls)
        assertTrue(state.db.contactDao().insert(DbTestUtil.contact()) > 0)
    }

    @Test fun unlock_runsCleanupOnce_atStart() = runBlocking {
        opener = {
            DbTestUtil.inMemoryDb().also { db ->
                runBlocking {
                    val cid = db.contactDao().insert(DbTestUtil.contact())
                    db.messageDao().insert(
                        DbTestUtil.message(cid, Direction.INCOMING, MessageStatus.RECEIVED, openedAt = 1, ttl = 1),
                    )
                }
            }
        }
        session.unlock()
        val state = session.state.value as SessionState.Unlocked
        assertEquals(0, state.db.messageDao().getExpired(now = 10_000L).size)
    }

    @Test fun authRequired_thenRetrySucceeds() = runBlocking {
        loader = { throw AuthRequiredException() }
        session.unlock()
        assertEquals(SessionState.AuthRequired, session.state.value)
        assertNothingLeftOpen()

        loader = { AppSecrets(ByteArray(32), ByteArray(32)) }
        session.unlock()
        assertTrue(session.state.value is SessionState.Unlocked)
    }

    @Test fun deviceNotSecure_isMapped() = runBlocking {
        loader = { throw DeviceNotSecureException() }
        session.unlock()
        assertEquals(SessionState.DeviceNotSecure, session.state.value)
        assertNothingLeftOpen()
    }

    @Test fun keyInvalidated_isMapped() = runBlocking {
        loader = { throw KeyInvalidatedException() }
        session.unlock()
        assertEquals(SessionState.KeyInvalidated, session.state.value)
        assertNothingLeftOpen()
    }

    @Test fun corruptedSecret_isMapped() = runBlocking {
        loader = { throw SecretCorruptedException("kaputt") }
        session.unlock()
        assertEquals(SessionState.Corrupted, session.state.value)
        assertNothingLeftOpen()
    }

    @Test fun databaseCannotBeOpened_isCorrupted_andClosed() = runBlocking {
        // Echte Datei mit anderem Passwort angelegt -> Öffnen mit dem falschen schlägt fehl.
        val name = "session-wrongpass.db"
        DbTestUtil.context.deleteDatabase(name)
        AppDatabase.create(DbTestUtil.context, "other".toByteArray(), name).apply {
            contactDao().insert(DbTestUtil.contact()); close()
        }
        opener = { pass -> AppDatabase.create(DbTestUtil.context, pass, name) }
        try {
            session.unlock()
            assertEquals(SessionState.Corrupted, session.state.value)
            assertNothingLeftOpen()
            assertFalse(lastDb!!.isOpen)
        } finally {
            DbTestUtil.context.deleteDatabase(name)
        }
    }

    @Test fun cleanupCrash_duringUnlock_givesStartFailed_andLeavesNothingOpen() = runBlocking {
        var db: AppDatabase? = null
        val crashing = AppSession(
            loadSecrets = { AppSecrets(ByteArray(32), ByteArray(32)) },
            openDatabase = {
                DbTestUtil.inMemoryDb().also { d ->
                    db = d
                    runBlocking {
                        val cid = d.contactDao().insert(DbTestUtil.contact())
                        d.messageDao().insert(
                            DbTestUtil.message(cid, Direction.INCOMING, MessageStatus.RECEIVED, openedAt = 1, ttl = 1)
                                .copy(type = de.daffic.peersnap.data.MessageType.IMAGE, content = "/x", fileKey = "ab".repeat(32)),
                        )
                    }
                }
            },
            scheduleExpiry = { scheduleCalls++ },
            wipeAll = {},
            clock = { 10_000L },
            shredder = object : de.daffic.peersnap.expiry.FileShredder {
                override fun shred(path: String): Boolean = throw IllegalStateException("kaputt")
            },
            startNode = localNode,
        )
        crashing.unlock()
        val state = crashing.state.value
        assertTrue("$state", state is SessionState.StartFailed)
        assertTrue((state as SessionState.StartFailed).reason.contains("kaputt"))
        assertFalse(db!!.isOpen)
        assertNothingLeftOpen()
    }

    @Test fun nodeStartFailure_givesStartFailed_andLeavesNothingOpen() = runBlocking {
        var db: AppDatabase? = null
        val failing = AppSession(
            loadSecrets = { AppSecrets(ByteArray(32), ByteArray(32)) },
            openDatabase = { DbTestUtil.inMemoryDb().also { db = it } },
            scheduleExpiry = { scheduleCalls++ },
            wipeAll = {},
            startNode = { _, _ -> throw CoreException.Internal("bind kaputt") },
        )
        failing.unlock()
        assertTrue(failing.state.value is SessionState.StartFailed)
        assertFalse(db!!.isOpen)
        assertNothingLeftOpen()
    }

    @Test fun unlock_startsNode_withIdentitySecret() = runBlocking {
        session.unlock()
        val state = session.state.value as SessionState.Unlocked
        assertEquals(keyOf(2), state.node.publicKey())
    }

    @Test fun unlock_loadsContactsIntoAllowList() = runBlocking {
        opener = {
            DbTestUtil.inMemoryDb().also { d ->
                runBlocking {
                    d.contactDao().insert(DbTestUtil.contact(key = keyOf(10), alias = "A"))
                    d.contactDao().insert(DbTestUtil.contact(key = keyOf(11), alias = "B"))
                }
            }
        }
        session.unlock()
        val state = session.state.value as SessionState.Unlocked
        assertEquals(setOf(keyOf(10), keyOf(11)), state.node.contacts().toSet())
    }

    @Test fun invalidStoredContact_isSkipped_andDoesNotBlockUnlock() = runBlocking {
        opener = {
            DbTestUtil.inMemoryDb().also { d ->
                runBlocking {
                    d.contactDao().insert(DbTestUtil.contact(key = "kein-gueltiger-key", alias = "Kaputt"))
                    d.contactDao().insert(DbTestUtil.contact(key = keyOf(10), alias = "Gut"))
                }
            }
        }
        session.unlock()
        val state = session.state.value as SessionState.Unlocked
        assertEquals(listOf(keyOf(10)), state.node.contacts())
    }

    @Test fun lock_shutsNodeDown() = runBlocking {
        session.unlock()
        val node = (session.state.value as SessionState.Unlocked).node
        session.lock()
        val r = runCatching { node.send(keyOf(10), byteArrayOf(1)) }
        assertTrue("${r.exceptionOrNull()}", r.exceptionOrNull() is CoreException.Closed)
    }

    @Test fun unlock_whenAlreadyUnlocked_isNoop() = runBlocking {
        session.unlock()
        val first = session.state.value
        session.unlock()
        assertSame(first, session.state.value)
        assertEquals(1, loadCalls)
        assertEquals(1, scheduleCalls)
    }

    @Test fun concurrentUnlocks_loadOnlyOnce() = runBlocking {
        loader = { Thread.sleep(200); AppSecrets(ByteArray(32), ByteArray(32)) }
        List(4) { async(Dispatchers.Default) { session.unlock() } }.awaitAll()
        assertEquals(1, loadCalls)
        assertEquals(1, scheduleCalls)
        assertTrue(session.state.value is SessionState.Unlocked)
    }

    @Test fun lock_closesDb_clearsContainer_zeroesSecrets_andCanUnlockAgain() = runBlocking {
        session.unlock()
        val unlocked = session.state.value as SessionState.Unlocked
        session.lock()
        assertEquals(SessionState.Locked, session.state.value)
        assertNull(AppContainer.cleaner)
        assertFalse(unlocked.db.isOpen)
        assertTrue(unlocked.secrets.identitySecret.all { it == 0.toByte() })
        assertTrue(unlocked.secrets.dbPassphrase.all { it == 0.toByte() })

        session.unlock()
        assertTrue(session.state.value is SessionState.Unlocked)
    }

    @Test fun lock_whenLocked_isNoop() = runBlocking {
        session.lock()
        assertEquals(SessionState.Locked, session.state.value)
    }

    @Test fun reset_afterKeyInvalidated_wipesAndReturnsToLocked() = runBlocking {
        loader = { throw KeyInvalidatedException() }
        session.unlock()
        session.reset()
        assertEquals(1, resetCalls)
        assertEquals(SessionState.Locked, session.state.value)

        loader = { AppSecrets(ByteArray(32), ByteArray(32)) }
        session.unlock()
        assertTrue(session.state.value is SessionState.Unlocked)
    }

    @Test fun reset_afterCorrupted_isAllowed() = runBlocking {
        loader = { throw SecretCorruptedException("x") }
        session.unlock()
        session.reset()
        assertEquals(1, resetCalls)
    }

    @Test fun reset_inOtherStates_isRejected_andWipesNothing() = runBlocking {
        assertThrows(IllegalStateException::class.java) { runBlocking { session.reset() } }      // Locked
        session.unlock()
        assertThrows(IllegalStateException::class.java) { runBlocking { session.reset() } }      // Unlocked
        loader = { throw AuthRequiredException() }
        session.lock(); session.unlock()
        assertThrows(IllegalStateException::class.java) { runBlocking { session.reset() } }      // AuthRequired
        assertEquals(0, resetCalls)
    }
}
