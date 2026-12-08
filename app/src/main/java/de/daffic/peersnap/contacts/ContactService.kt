package de.daffic.peersnap.contacts

import android.database.sqlite.SQLiteConstraintException
import android.util.Log
import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.data.Contact
import de.daffic.peersnap.expiry.FileShredder
import de.daffic.peersnap.expiry.OverwriteFileShredder
import java.io.IOException
import uniffi.peersnap_core.Node

class DuplicateContactException(val publicKey: String) : Exception("Kontakt existiert bereits")

/** Hält Datenbank und Allow-List des Nodes konsistent. Aliasse müssen nicht eindeutig sein, der Public Key ist es. */
class ContactService(
    private val db: AppDatabase,
    private val node: Node,
    private val clock: () -> Long = System::currentTimeMillis,
    private val shredder: FileShredder = OverwriteFileShredder(),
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
        // Der Cascade löscht nur die Zeilen: die Mediendateien (eingehend wie ausgehend) müssen wir selbst vernichten.
        for (message in db.messageDao().getMediaFiles(contactId)) {
            try {
                shredder.shred(message.content)
            } catch (e: IOException) {
                // Mit der Zeile verschwindet der Schlüssel, die Datei ist dann ohnehin nicht mehr lesbar.
                Log.w(TAG, "Mediendatei konnte nicht vernichtet werden: ${e.message}")
            }
        }
        db.contactDao().deleteById(contactId)
        return true
    }

    suspend fun rename(contactId: Long, alias: String): Boolean {
        val name = validAlias(alias)
        if (db.contactDao().getById(contactId) == null) return false
        db.contactDao().updateAlias(contactId, name)
        return true
    }

    /** Lebensdauer neuer Nachrichten in diesem Chat; `null` = globaler Standard. Bereits gesendete bleiben unverändert. */
    suspend fun setTtl(contactId: Long, ttlMillis: Long?): Boolean {
        require(ttlMillis == null || ttlMillis > 0) { "Lebensdauer muss positiv sein" }
        if (db.contactDao().getById(contactId) == null) return false
        db.contactDao().setTtl(contactId, ttlMillis)
        return true
    }

    /** Lokale Notiz (getrimmt, höchstens [MAX_NOTE_LENGTH] Zeichen, leer erlaubt). */
    suspend fun setNote(contactId: Long, note: String): Boolean {
        val text = note.trim()
        require(text.length <= MAX_NOTE_LENGTH) { "Notiz darf höchstens $MAX_NOTE_LENGTH Zeichen haben" }
        if (db.contactDao().getById(contactId) == null) return false
        db.contactDao().setNote(contactId, text)
        return true
    }

    private fun validAlias(alias: String): String {
        val name = alias.trim()
        require(name.isNotEmpty()) { "Alias darf nicht leer sein" }
        require(name.length <= MAX_ALIAS_LENGTH) { "Alias darf höchstens $MAX_ALIAS_LENGTH Zeichen haben" }
        return name
    }

    companion object {
        private const val TAG = "ContactService"
        const val MAX_ALIAS_LENGTH = 40
        const val MAX_NOTE_LENGTH = 200
    }
}
