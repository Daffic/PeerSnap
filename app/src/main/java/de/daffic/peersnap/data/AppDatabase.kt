package de.daffic.peersnap.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(entities = [Contact::class, Message::class], version = 1)
abstract class AppDatabase : RoomDatabase() {
    abstract fun contactDao(): ContactDao
    abstract fun messageDao(): MessageDao

    companion object {
        const val DEFAULT_NAME = "peersnap.db"

        /**
         * Öffnet die mit [passphrase] verschlüsselte Datenbank.
         * [name] = null erzeugt eine In-Memory-DB (nur für Tests).
         */
        fun create(context: Context, passphrase: ByteArray, name: String? = DEFAULT_NAME): AppDatabase {
            System.loadLibrary("sqlcipher")
            val factory = SupportOpenHelperFactory(passphrase)
            val app = context.applicationContext
            val builder = if (name == null) {
                Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java)
            } else {
                Room.databaseBuilder(app, AppDatabase::class.java, name)
            }
            return builder.openHelperFactory(factory).build()
        }
    }
}
