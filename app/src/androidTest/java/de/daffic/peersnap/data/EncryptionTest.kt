package de.daffic.peersnap.data

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File

class EncryptionTest {
    private val name = "enc-test.db"
    private val context = DbTestUtil.context
    private val file: File get() = context.getDatabasePath(name)

    @Before @After fun cleanUp() { context.deleteDatabase(name) }

    private fun open(pass: ByteArray) = AppDatabase.create(context, pass, name)

    @Test fun dbFile_isNotPlainSqlite() = runBlocking {
        val db = open("secret".toByteArray())
        db.contactDao().insert(DbTestUtil.contact(alias = "Geheim-Alias"))
        db.close()
        val bytes = file.readBytes()
        assertFalse(String(bytes.copyOf(15)).startsWith("SQLite format 3"))
        assertFalse(String(bytes, Charsets.ISO_8859_1).contains("Geheim-Alias"))
    }

    @Test fun reopen_withSamePassphrase_readsData() = runBlocking {
        open("secret".toByteArray()).apply {
            contactDao().insert(DbTestUtil.contact(key = "k"))
            close()
        }
        val db = open("secret".toByteArray())
        assertEquals("k", db.contactDao().getByPublicKey("k")!!.publicKey)
        db.close()
    }

    @Test fun reopen_withWrongPassphrase_fails() = runBlocking {
        open("secret".toByteArray()).apply {
            contactDao().insert(DbTestUtil.contact())
            close()
        }
        val db = open("wrong".toByteArray())
        try {
            db.contactDao().getByPublicKey("pk1")
            fail("Falsches Passwort darf keine Daten liefern")
        } catch (e: Exception) {
            // erwartet
        } finally {
            db.close()
        }
    }
}
