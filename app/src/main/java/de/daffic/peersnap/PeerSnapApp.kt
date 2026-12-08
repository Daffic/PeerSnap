package de.daffic.peersnap

import android.app.Application
import de.daffic.peersnap.session.AppSession
import de.daffic.peersnap.session.AppSessionFactory

class PeerSnapApp : Application() {
    val session: AppSession by lazy { AppSessionFactory.create(this) }
}
