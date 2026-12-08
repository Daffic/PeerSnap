package de.daffic.peersnap.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "contacts", indices = [Index(value = ["publicKey"], unique = true)])
data class Contact(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    /** Öffentlicher Schlüssel des Kontakts (aus dem NFC-Austausch). */
    val publicKey: String,
    val alias: String,
    val pairedAt: Long,
    val verified: Boolean,
    /** Chat-spezifische Lebensdauer; null = globaler Default. */
    val ttlMillis: Long? = null,
    /** Eigene Notiz zum Kontakt (nur lokal, wird nie gesendet). */
    @ColumnInfo(defaultValue = "''")
    val note: String = "",
) {
    fun effectiveTtl(default: Long): Long = ttlMillis ?: default
}
