package de.daffic.peersnap.applock

import android.app.Activity
import android.app.Application
import android.os.Bundle

/** Meldet der [AppLock], wenn die letzte sichtbare Activity verschwindet bzw. die erste wieder erscheint. */
class LockLifecycle(private val lock: () -> AppLock) : Application.ActivityLifecycleCallbacks {
    private var started = 0

    override fun onActivityStarted(activity: Activity) {
        if (started++ == 0) lock().onForeground()
    }

    override fun onActivityStopped(activity: Activity) {
        // Neuerstellung wegen Konfigurationswechsel ist kein Verlassen der App.
        started = maxOf(0, started - 1)
        if (started == 0 && !activity.isChangingConfigurations) lock().onBackground()
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
