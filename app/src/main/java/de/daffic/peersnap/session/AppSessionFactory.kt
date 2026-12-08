package de.daffic.peersnap.session

import android.content.Context
import de.daffic.peersnap.data.AppDatabase
import de.daffic.peersnap.media.EncryptedMediaStore
import de.daffic.peersnap.expiry.ExpiryScheduler
import de.daffic.peersnap.notification.MessageNotifier
import de.daffic.peersnap.security.AppSecrets
import de.daffic.peersnap.security.KeystoreSecretWrapper
import de.daffic.peersnap.security.SecretStore
import de.daffic.peersnap.security.UserAuth
import de.daffic.peersnap.settings.AppSettings
import java.io.File

/** Echte Verdrahtung der [AppSession]. */
object AppSessionFactory {
    private const val KEY_ALIAS = "peersnap-master"

    fun mediaDir(context: Context) = File(context.filesDir, "media")

    fun create(context: Context, settings: AppSettings = AppSettings(context)): AppSession {
        val app = context.applicationContext
        val secretsDir = File(app.filesDir, "secrets")
        val store = SecretStore(secretsDir, KeystoreSecretWrapper(KEY_ALIAS, UserAuth(app)))
        val wipe = AppWipe(app, secretsDir, mediaDir(app), AppDatabase.DEFAULT_NAME, KEY_ALIAS)
        return AppSession(
            loadSecrets = { AppSecrets.load(store) },
            openDatabase = { pass -> AppDatabase.create(app, pass) },
            scheduleExpiry = { ExpiryScheduler.schedule(app) },
            wipeAll = wipe::wipeAll,
            onNewMessage = MessageNotifier(app, settings)::notify,
            mediaStore = EncryptedMediaStore(mediaDir(app)),
        )
    }
}
