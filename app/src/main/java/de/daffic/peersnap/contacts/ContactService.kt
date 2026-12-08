package de.daffic.peersnap.contacts

import android.database.sqlite.SQLiteConstraintException
import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.data.Contact
import uniffi.peersnap_core.Node

class DuplicateContactException(val publicKey: String) : Exception("Kontakt existiert bereits")

/** Hält Datenbank und Allow-List des Nodes konsistent. Aliasse müssen nicht eindeutig sein, der Public Key ist es. */
class ContactService(
    private val db: AppDatabase,
    private val node: Node,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /**
     * @throws uniffi.peersnap_core.CoreException.InvalidPublicKey bei ungültigem Key
     * @throws DuplicateContactException wenn der Key schon gespeichert ist
     * @throws IllegalArgumentException bei ungültigem Alias oder dem eigenen Key
     */
    suspend fun add(publicKey: String, alias: String, verified: Boolean = false): Long {
        val key = publicKey.trim().lowercase()
        val name = validAlias(alias)
        require(key != node.publicKey()) { "Der eigene Key kann nicht als Kontakt hinzugefügt werden" }
        val dao = db.contactDao()
        if (dao.getByPublicKey(key) != null) throw DuplicateContactException(key)

        node.addContact(key) // prüft nebenbei das Key-Format
        try {
            return dao.insert(Contact(publicKey = key, alias = name, pairedAt = clock(), verified = verified))
        } catch (e: Exception) {
            // Nur zurückrollen, wenn kein anderer Aufruf den Kontakt inzwischen angelegt hat.
            if (dao.getByPublicKey(key) == null) node.removeContact(key)
            if (e is SQLiteConstraintException) throw DuplicateContactException(key)
            throw e
        }
    }

    /** Entzieht zuerst den Zugriff, löscht dann Kontakt und (per Cascade) seine Nachrichten. */
    suspend fun remove(contactId: Long): Boolean {
        val contact = db.contactDao().getById(contactId) ?: return false
        node.removeContact(contact.publicKey)
        // TODO(Paket 6): Mediendateien der gelöschten Nachrichten vernichten (Cascade löscht nur die Zeilen).
        db.contactDao().deleteById(contactId)
        return true
    }

    suspend fun rename(contactId: Long, alias: String): Boolean {
        val name = validAlias(alias)
        if (db.contactDao().getById(contactId) == null) return false
        db.contactDao().updateAlias(contactId, name)
        return true
    }

    private fun validAlias(alias: String): String {
        val name = alias.trim()
        require(name.isNotEmpty()) { "Alias darf nicht leer sein" }
        require(name.length <= MAX_ALIAS_LENGTH) { "Alias darf höchstens $MAX_ALIAS_LENGTH Zeichen haben" }
        return name
    }

    companion object {
        const val MAX_ALIAS_LENGTH = 40
    }
}
