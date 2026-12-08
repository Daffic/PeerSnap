package de.daffic.peersnap

import android.app.Application
import de.daffic.peersnap.notification.AppForeground
import de.daffic.peersnap.session.AppSession
import de.daffic.peersnap.session.AppSessionFactory
import de.daffic.peersnap.settings.AppSettings

class PeerSnapApp : Application() {
    val settings: AppSettings by lazy { AppSettings(this) }
    val session: AppSession by lazy { AppSessionFactory.create(this, settings) }

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(AppForeground)
    }
}
