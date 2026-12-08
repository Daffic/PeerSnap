package de.daffic.peersnap.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class MigrationTest {
    private val name = "migration-test.db"

    @Before fun loadSqlcipher() = System.loadLibrary("sqlcipher")

    @get:Rule val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java,
        emptyList(),
        SupportOpenHelperFactory(DbTestUtil.passphrase),
    )

    @Test fun migrate1To2_keepsRows_andAssignsUniqueMessageIds() {
        helper.createDatabase(name, 1).apply {
            execSQL("INSERT INTO contacts (id, publicKey, alias, pairedAt, verified) VALUES (1, 'pk', 'A', 0, 1)")
            for (i in 1..3) {
                execSQL(
                    "INSERT INTO messages (id, contactId, direction, type, status, content, createdAt, ttlMillis, viewCount, retryCount) " +
                        "VALUES ($i, 1, 'OUTGOING', 'TEXT', 'PENDING', 'm$i', $i, 1000, 0, 0)",
                )
            }
            close()
        }

        val db = helper.runMigrationsAndValidate(name, 2, true, AppDatabase.MIGRATION_1_2)

        val ids = mutableListOf<String>()
        db.query("SELECT content, messageId FROM messages ORDER BY id").use { c ->
            while (c.moveToNext()) {
                assertTrue(c.getString(0).startsWith("m"))
                ids += c.getString(1)
            }
        }
        assertEquals(3, ids.size)
        assertEquals(3, ids.toSet().size)
        assertTrue(ids.all { it.length == 32 && it.all { ch -> ch in "0123456789abcdef" } })
    }

    @Test fun migrate1To2_onEmptyDatabase_works() {
        helper.createDatabase(name, 1).close()
        helper.runMigrationsAndValidate(name, 2, true, AppDatabase.MIGRATION_1_2).close()
    }

    @Test fun migratedDatabase_opensWithRoom_andEnforcesUniqueness() {
        helper.createDatabase(name, 1).apply {
            execSQL("INSERT INTO contacts (id, publicKey, alias, pairedAt, verified) VALUES (1, 'pk', 'A', 0, 1)")
            close()
        }
        helper.runMigrationsAndValidate(name, 2, true, AppDatabase.MIGRATION_1_2).close()
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val room = AppDatabase.create(ctx, DbTestUtil.passphrase, name)
        try {
            kotlinx.coroutines.runBlocking {
                val m = DbTestUtil.message(1).copy(messageId = "x".repeat(32))
                room.messageDao().insert(m)
                val dup = runCatching { room.messageDao().insert(m.copy()) }
                assertTrue(dup.isFailure)
            }
        } finally {
            room.close()
            ctx.deleteDatabase(name)
        }
    }

    @Test fun migrate2To3_keepsRows_andLeavesReceiptSentAtNull() {
        helper.createDatabase(name, 2).apply {
            execSQL("INSERT INTO contacts (id, publicKey, alias, pairedAt, verified) VALUES (1, 'pk', 'A', 0, 1)")
            execSQL(
                "INSERT INTO messages (id, contactId, direction, type, status, content, createdAt, ttlMillis, viewCount, retryCount, messageId) " +
                    "VALUES (1, 1, 'INCOMING', 'TEXT', 'RECEIVED', 'hi', 1, 1000, 0, 0, 'm1')",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(name, 3, true, AppDatabase.MIGRATION_2_3)
        db.query("SELECT content, receiptSentAt FROM messages").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("hi", c.getString(0))
            assertTrue(c.isNull(1))
        }
    }

    @Test fun migrate2To3_openedIncomingMessagesStillNeedReceipt() {
        // Vor v3 wurden keine Receipts gesendet: geöffnete eingehende Nachrichten müssen sie nachholen.
        helper.createDatabase(name, 2).apply {
            execSQL("INSERT INTO contacts (id, publicKey, alias, pairedAt, verified) VALUES (1, 'pk', 'A', 0, 1)")
            execSQL(
                "INSERT INTO messages (id, contactId, direction, type, status, content, createdAt, openedAt, ttlMillis, viewCount, retryCount, messageId) " +
                    "VALUES (1, 1, 'INCOMING', 'TEXT', 'RECEIVED', 'hi', 1, 5, 1000, 1, 0, 'm1')",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(name, 3, true, AppDatabase.MIGRATION_2_3)
        db.query("SELECT count(*) FROM messages WHERE receiptSentAt IS NULL AND openedAt IS NOT NULL").use { c ->
            c.moveToFirst(); assertEquals(1, c.getInt(0))
        }
    }

    @Test fun migrate3To4_keepsRows_andAddsMediaColumnsWithDefaults() {
        helper.createDatabase(name, 3).apply {
            execSQL("INSERT INTO contacts (id, publicKey, alias, pairedAt, verified) VALUES (1, 'pk', 'A', 0, 1)")
            execSQL(
                "INSERT INTO messages (id, contactId, direction, type, status, content, createdAt, ttlMillis, viewCount, retryCount, messageId) " +
                    "VALUES (1, 1, 'OUTGOING', 'TEXT', 'PENDING', 'hi', 1, 1000, 0, 0, 'm1')",
            )
            close()
        }
        val db = helper.runMigrationsAndValidate(name, 4, true, AppDatabase.MIGRATION_3_4)
        db.query("SELECT content, sentOffset, mediaSize, mediaSha256 FROM messages").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("hi", c.getString(0))
            assertEquals(0L, c.getLong(1))
            assertTrue(c.isNull(2))
            assertTrue(c.isNull(3))
        }
    }

    @Test fun migrate3To4_onEmptyDatabase_works() {
        helper.createDatabase(name, 3).close()
        helper.runMigrationsAndValidate(name, 4, true, AppDatabase.MIGRATION_3_4).close()
    }

    @Test fun migrate4To5_keepsContacts_andAddsEmptyNote() {
        helper.createDatabase(name, 4).apply {
            execSQL("INSERT INTO contacts (id, publicKey, alias, pairedAt, verified) VALUES (1, 'pk', 'A', 0, 1)")
            close()
        }
        val db = helper.runMigrationsAndValidate(name, 5, true, AppDatabase.MIGRATION_4_5)
        db.query("SELECT alias, note FROM contacts").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("A", c.getString(0))
            assertEquals("", c.getString(1))
        }
    }

    @Test fun migrate4To5_onEmptyDatabase_works() {
        helper.createDatabase(name, 4).close()
        helper.runMigrationsAndValidate(name, 5, true, AppDatabase.MIGRATION_4_5).close()
    }
}
