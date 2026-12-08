package de.daffic.peersnap.data

import android.database.sqlite.SQLiteConstraintException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class ContactDaoTest {
    private lateinit var db: AppDatabase
    private val dao get() = db.contactDao()

    @Before fun setUp() { db = DbTestUtil.inMemoryDb() }
    @After fun tearDown() { db.close() }

    @Test fun insert_thenGetById_roundtrip() = runBlocking {
        val id = dao.insert(DbTestUtil.contact(ttl = 5000))
        val c = dao.getById(id)!!
        assertEquals("pk1", c.publicKey)
        assertEquals("Alice", c.alias)
        assertEquals(true, c.verified)
        assertEquals(5000L, c.ttlMillis)
    }

    @Test fun getByPublicKey_unknown_returnsNull() = runBlocking {
        assertNull(dao.getByPublicKey("nope"))
    }

    @Test fun getByPublicKey_finds() = runBlocking {
        dao.insert(DbTestUtil.contact(key = "abc"))
        assertEquals("abc", dao.getByPublicKey("abc")!!.publicKey)
    }

    @Test(expected = SQLiteConstraintException::class)
    fun insert_duplicatePublicKey_throws(): Unit = runBlocking {
        dao.insert(DbTestUtil.contact(key = "dup"))
        dao.insert(DbTestUtil.contact(key = "dup", alias = "Other"))
    }

    @Test fun observeAll_sortedByAlias_caseInsensitive() = runBlocking {
        dao.insert(DbTestUtil.contact(key = "1", alias = "bob"))
        dao.insert(DbTestUtil.contact(key = "2", alias = "Alice"))
        dao.insert(DbTestUtil.contact(key = "3", alias = "Carl"))
        assertEquals(listOf("Alice", "bob", "Carl"), dao.observeAll().first().map { it.alias })
    }

    @Test fun updateAlias_changesOnlyAlias() = runBlocking {
        val id = dao.insert(DbTestUtil.contact())
        dao.updateAlias(id, "Neu")
        assertEquals("Neu", dao.getById(id)!!.alias)
        assertEquals("pk1", dao.getById(id)!!.publicKey)
    }

    @Test fun setTtl_setsAndResetsToNull() = runBlocking {
        val id = dao.insert(DbTestUtil.contact())
        dao.setTtl(id, 777)
        assertEquals(777L, dao.getById(id)!!.ttlMillis)
        dao.setTtl(id, null)
        assertNull(dao.getById(id)!!.ttlMillis)
    }

    @Test fun delete_removesContact() = runBlocking {
        val id = dao.insert(DbTestUtil.contact())
        dao.deleteById(id)
        assertNull(dao.getById(id))
    }

    @Test fun getAll_returnsEveryContact() = runBlocking {
        dao.insert(DbTestUtil.contact(key = "1", alias = "x"))
        dao.insert(DbTestUtil.contact(key = "2", alias = "x"))
        assertEquals(setOf("1", "2"), dao.getAll().map { it.publicKey }.toSet())
    }

    @Test fun sameAlias_isAllowedForDifferentKeys() = runBlocking {
        dao.insert(DbTestUtil.contact(key = "1", alias = "Max"))
        dao.insert(DbTestUtil.contact(key = "2", alias = "Max"))
        assertEquals(2, dao.observeAll().first().size)
    }
}
