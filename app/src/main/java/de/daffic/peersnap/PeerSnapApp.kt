package de.daffic.peersnap

import android.app.Application
import android.os.SystemClock
import de.daffic.peersnap.applock.AppLock
import de.daffic.peersnap.applock.LockLifecycle
import de.daffic.peersnap.notification.AppForeground
import de.daffic.peersnap.session.AppSession
import de.daffic.peersnap.session.AppSessionFactory
import de.daffic.peersnap.settings.AppSettings

class PeerSnapApp : Application() {
    val settings: AppSettings by lazy { AppSettings(this) }
    /** Sperre der Oberfläche; der Empfang im Hintergrund läuft unabhängig davon weiter. */
    val appLock: AppLock by lazy { AppLock(SystemClock::elapsedRealtime) { settings.lockTimeoutMillis } }
    val session: AppSession by lazy { AppSessionFactory.create(this, settings) }

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(AppForeground)
        registerActivityLifecycleCallbacks(LockLifecycle { appLock })
        // Reste unverschlüsselter Aufnahmen aus einem abgebrochenen Vorgang (Prozess-Tod) entfernen.
        java.io.File(cacheDir, "media-tmp").deleteRecursively()
    }
}
