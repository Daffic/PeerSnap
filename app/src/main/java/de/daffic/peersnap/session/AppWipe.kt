package de.daffic.peersnap.session

import android.content.Context
import java.io.File
import java.security.KeyStore

/** Löscht alle lokalen Daten der App. Idempotent. */
class AppWipe(
    private val context: Context,
    private val secretsDir: File,
    private val mediaDir: File,
    private val dbName: String,
    private val keyAlias: String,
) {
    fun wipeAll() {
        secretsDir.deleteRecursively()
        mediaDir.deleteRecursively()
        context.deleteDatabase(dbName)
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(keyAlias)
    }
}
