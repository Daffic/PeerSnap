package de.daffic.peersnap.service

import android.app.ForegroundServiceStartNotAllowedException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Startet nach dem Neustart den Dienst. Der Dienst versucht selbst zu entsperren und fordert sonst
 * per Benachrichtigung zum Entsperren auf (siehe [MessagingService]).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        try {
            MessagingService.start(context)
        } catch (e: ForegroundServiceStartNotAllowedException) {
            Log.w(TAG, "Dienst konnte nach dem Neustart nicht gestartet werden: ${e.message}")
        }
    }

    private companion object {
        const val TAG = "BootReceiver"
    }
}
