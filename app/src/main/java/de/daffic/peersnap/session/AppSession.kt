package de.daffic.peersnap.session

import android.util.Log
import de.daffic.peersnap.AppContainer
import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.data.Contact
import de.daffic.peersnap.expiry.ExpiryCleaner
import de.daffic.peersnap.media.EncryptedMediaStore
import de.daffic.peersnap.expiry.FileShredder
import de.daffic.peersnap.expiry.OverwriteFileShredder
import de.daffic.peersnap.messaging.IncomingHandler
import de.daffic.peersnap.security.AppSecrets
import de.daffic.peersnap.security.AuthRequiredException
import de.daffic.peersnap.security.DeviceNotSecureException
import de.daffic.peersnap.security.KeyInvalidatedException
import de.daffic.peersnap.security.SecretCorruptedException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import uniffi.peersnap_core.CoreException
import uniffi.peersnap_core.MessageListener
import uniffi.peersnap_core.NetworkMode
import uniffi.peersnap_core.Node

/**
 * Entsperrt die App: Secrets laden, DB öffnen, Cleanup, Scheduler. Ein Fehler hinterlässt nie einen halb offenen Zustand.
 * Alle Abhängigkeiten sind injiziert (siehe [AppSessionFactory] für die echte Verdrahtung).
 */
class AppSession(
    private val loadSecrets: () -> AppSecrets,
    private val openDatabase: (passphrase: ByteArray) -> AppDatabase,
    private val scheduleExpiry: () -> Unit,
    private val wipeAll: () -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
    private val shredder: FileShredder = OverwriteFileShredder(),
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val onNewMessage: (Contact) -> Unit = {},
    private val mediaStore: EncryptedMediaStore? = null,
    private val startNode: suspend (identitySecret: ByteArray, listener: MessageListener) -> Node =
        { secret, listener -> uniffi.peersnap_core.startNode(secret, listener, NetworkMode.DEFAULT) },
) {
    private val _state = MutableStateFlow<SessionState>(SessionState.Locked)
    val state: StateFlow<SessionState> = _state
    private val mutex = Mutex()

    /** Idempotent und thread-sicher. Das Ergebnis steht in [state]. */
    suspend fun unlock() = mutex.withLock {
        if (_state.value is SessionState.Unlocked) return@withLock
        _state.value = withContext(dispatcher) { attemptUnlock() }
    }

    suspend fun lock() = mutex.withLock {
        AppContainer.cleaner = null
        (_state.value as? SessionState.Unlocked)?.let {
            it.node.shutdown()
            it.db.close()
            it.secrets.wipe()
        }
        _state.value = SessionState.Locked
    }

    /** Löscht ALLE lokalen Daten. Nur erlaubt, wenn sie ohnehin unlesbar sind. */
    suspend fun reset() = mutex.withLock {
        check(_state.value == SessionState.KeyInvalidated || _state.value == SessionState.Corrupted) {
            "Reset nur bei unlesbaren Daten erlaubt"
        }
        withContext(dispatcher) { wipeAll() }
        _state.value = SessionState.Locked
    }

    private suspend fun attemptUnlock(): SessionState {
        val secrets = try {
            loadSecrets()
        } catch (e: AuthRequiredException) {
            return SessionState.AuthRequired
        } catch (e: DeviceNotSecureException) {
            return SessionState.DeviceNotSecure
        } catch (e: KeyInvalidatedException) {
            return SessionState.KeyInvalidated
        } catch (e: SecretCorruptedException) {
            return SessionState.Corrupted
        }

        var db: AppDatabase? = null
        try {
            db = openDatabase(secrets.dbPassphrase)
            db.openHelper.writableDatabase // erzwingt das Öffnen; falsches Passwort scheitert hier
        } catch (e: Exception) {
            db?.close()
            secrets.wipe()
            return SessionState.Corrupted
        }

        var node: Node? = null
        suspend fun rollback() {
            AppContainer.cleaner = null
            node?.shutdown()
            db.close()
            secrets.wipe()
        }
        try {
            val cleaner = ExpiryCleaner(db.messageDao(), shredder)
            cleaner.run(clock())
            mediaStore?.deletePartials() // Reste unterbrochener Übertragungen
            val started = startNode(secrets.identitySecret, IncomingHandler(db, onNewMessage = onNewMessage, mediaStore = mediaStore, clock = clock))
            node = started
            for (contact in db.contactDao().getAll()) {
                // Ein beschädigter Kontakt darf nicht den ganzen Start verhindern.
                try {
                    started.addContact(contact.publicKey)
                } catch (e: CoreException.InvalidPublicKey) {
                    Log.w(TAG, "Kontakt ${contact.id} hat einen ungültigen Key und wird übersprungen")
                }
            }
            AppContainer.cleaner = cleaner
            scheduleExpiry()
            return SessionState.Unlocked(db, secrets, started, mediaStore)
        } catch (e: CancellationException) {
            rollback()
            throw e
        } catch (e: Exception) {
            rollback()
            return SessionState.StartFailed(e.message ?: e.toString())
        }
    }

    private companion object {
        const val TAG = "AppSession"
    }
}
