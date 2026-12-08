package de.daffic.peersnap.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ContactDao {
    /** Wirft [android.database.sqlite.SQLiteConstraintException] bei doppeltem publicKey. */
    @Insert
    suspend fun insert(contact: Contact): Long

    @Query("SELECT * FROM contacts WHERE id = :id")
    suspend fun getById(id: Long): Contact?

    @Query("SELECT * FROM contacts WHERE publicKey = :publicKey")
    suspend fun getByPublicKey(publicKey: String): Contact?

    @Query("SELECT * FROM contacts")
    suspend fun getAll(): List<Contact>

    @Query("SELECT * FROM contacts ORDER BY alias COLLATE NOCASE")
    fun observeAll(): Flow<List<Contact>>

    @Query("UPDATE contacts SET alias = :alias WHERE id = :id")
    suspend fun updateAlias(id: Long, alias: String)

    @Query("UPDATE contacts SET ttlMillis = :ttlMillis WHERE id = :id")
    suspend fun setTtl(id: Long, ttlMillis: Long?)

    @Query("UPDATE contacts SET note = :note WHERE id = :id")
    suspend fun setNote(id: Long, note: String)

    @Query("DELETE FROM contacts WHERE id = :id")
    suspend fun deleteById(id: Long)
}
