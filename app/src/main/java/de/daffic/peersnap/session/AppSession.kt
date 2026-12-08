package de.daffic.peersnap.session

import de.daffic.peersnap.AppContainer
import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.expiry.ExpiryCleaner
import de.daffic.peersnap.expiry.FileShredder
import de.daffic.peersnap.expiry.OverwriteFileShredder
import de.daffic.peersnap.security.AppSecrets
import de.daffic.peersnap.security.AuthRequiredException
import de.daffic.peersnap.security.DeviceNotSecureException
import de.daffic.peersnap.security.KeyInvalidatedException
import de.daffic.peersnap.security.SecretCorruptedException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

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

        try {
            val cleaner = ExpiryCleaner(db.messageDao(), shredder)
            cleaner.run(clock())
            AppContainer.cleaner = cleaner
            scheduleExpiry()
        } catch (e: Throwable) {
            AppContainer.cleaner = null
            db.close()
            secrets.wipe()
            throw e
        }
        return SessionState.Unlocked(db, secrets)
    }
}
