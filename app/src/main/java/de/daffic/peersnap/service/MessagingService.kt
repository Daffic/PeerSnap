package de.daffic.peersnap.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import de.daffic.peersnap.MainActivity
import de.daffic.peersnap.PeerSnapApp
import de.daffic.peersnap.AppContainer
import de.daffic.peersnap.messaging.FlushLoop
import de.daffic.peersnap.network.NetworkMonitor
import de.daffic.peersnap.network.NetworkStatus
import de.daffic.peersnap.notification.NotificationContent
import de.daffic.peersnap.session.SessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Hält den Prozess (und damit den Node) im Hintergrund am Leben und treibt den Postausgang.
 * Läuft nur, solange die App entsperrt ist; danach beendet er sich selbst. Nach einem Prozess-Tod
 * startet er nicht neu (START_NOT_STICKY), weil dafür erst wieder entsperrt werden muss.
 */
class MessagingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING)
        if (job == null) job = scope.launch { observeSession() }
        return START_NOT_STICKY
    }

    private suspend fun observeSession() {
        val session = (application as PeerSnapApp).session
        // Nach einem Neustart ist die Session gesperrt: erst versuchen zu entsperren (klappt direkt nach der
        // Displayentsperrung), sonst zum Entsperren auffordern. Idempotent, wenn die App schon entsperrt ist.
        Log.i(TAG, "Dienst gestartet, Session: ${session.state.value::class.simpleName}")
        if (session.state.value == SessionState.Locked) session.unlock()
        val current = session.state.value
        Log.i(TAG, "Nach Entsperrversuch: ${current::class.simpleName}")
        if (current !is SessionState.Unlocked) {
            if (ServiceStartPolicy.after(current) == ServiceStart.PROMPT_UNLOCK) showUnlockPrompt()
            stopSelf()
            return
        }
        getSystemService(NotificationManager::class.java).cancel(NotificationContent.UNLOCK_NOTIFICATION_ID)
        session.state.collectLatest { state ->
            if (state is SessionState.Unlocked) {
                runOutbox(state)
            } else {
                stopSelf()
            }
        }
    }

    private suspend fun runOutbox(state: SessionState.Unlocked): Unit = coroutineScope {
        val loop = FlushLoop(FLUSH_INTERVAL_MS, onError = { Log.w(TAG, "Flush fehlgeschlagen", it) }) {
            // Abgelaufene Nachrichten zeitnah vernichten (der Worker läuft nur alle 15 Minuten).
            try {
                AppContainer.cleaner?.run()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Aufräumen fehlgeschlagen", e)
            }
            state.messenger.flush()
        }
        val monitor = NetworkMonitor(this@MessagingService)
        monitor.start()
        launch { monitor.status.collect { if (it == NetworkStatus.ONLINE) loop.poke() } }
        try {
            loop.run()
        } finally {
            monitor.stop()
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun showUnlockPrompt() {
        val manager = getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(
            NotificationChannel(UNLOCK_CHANNEL_ID, "Entsperren", NotificationManager.IMPORTANCE_DEFAULT),
        )
        val text = NotificationContent.unlockPrompt()
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        manager.notify(
            NotificationContent.UNLOCK_NOTIFICATION_ID,
            Notification.Builder(this, UNLOCK_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle(text.title).setContentText(text.text)
                .setContentIntent(open).setAutoCancel(true)
                .build(),
        )
    }

    private fun buildNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Hintergrunddienst", NotificationManager.IMPORTANCE_LOW),
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle("PeerSnap")
            .setContentText("Empfangsbereit")
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val TAG = "MessagingService"
        private const val CHANNEL_ID = "service"
        private const val UNLOCK_CHANNEL_ID = "unlock"
        private const val NOTIFICATION_ID = NotificationContent.SERVICE_NOTIFICATION_ID
        private const val FLUSH_INTERVAL_MS = 30_000L

        fun start(context: Context) {
            context.startForegroundService(Intent(context, MessagingService::class.java))
        }
    }
}
