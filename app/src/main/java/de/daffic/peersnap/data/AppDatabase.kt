package de.daffic.peersnap.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(entities = [Contact::class, Message::class], version = 5)
abstract class AppDatabase : RoomDatabase() {
    abstract fun contactDao(): ContactDao
    abstract fun messageDao(): MessageDao

    companion object {
        const val DEFAULT_NAME = "peersnap.db"

        /** Fügt `messageId` hinzu; bestehende Zeilen bekommen eine zufällige ID. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN messageId TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE messages SET messageId = lower(hex(randomblob(16)))")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_messages_contactId_direction_messageId " +
                        "ON messages (contactId, direction, messageId)",
                )
            }
        }

        /** Fügt `receiptSentAt` hinzu. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Nullable: bereits geöffnete eingehende Nachrichten haben noch kein Receipt gesendet und holen es nach.
                db.execSQL("ALTER TABLE messages ADD COLUMN receiptSentAt INTEGER")
            }
        }

        /** Fügt Resume-Stand und Mediendaten für ausgehende Medien hinzu. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE messages ADD COLUMN sentOffset INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE messages ADD COLUMN mediaSize INTEGER")
                db.execSQL("ALTER TABLE messages ADD COLUMN mediaSha256 TEXT")
            }
        }

        /** Fügt die lokale Notiz zum Kontakt hinzu. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE contacts ADD COLUMN note TEXT NOT NULL DEFAULT ''")
            }
        }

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
            return builder.openHelperFactory(factory).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5).build()
        }
    }
}
