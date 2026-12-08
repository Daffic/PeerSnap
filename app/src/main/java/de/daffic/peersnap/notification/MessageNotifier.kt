package de.daffic.peersnap.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import de.daffic.peersnap.MainActivity
import de.daffic.peersnap.data.Contact
import de.daffic.peersnap.settings.AppSettings

/** Zeigt "Neue Nachricht" (je nach Einstellung mit Absender). Nie mit Inhalt, am Sperrbildschirm nie mit Absender. */
class MessageNotifier(context: Context, private val settings: AppSettings) {
    private val context = context.applicationContext

    fun notify(contact: Contact) {
        if (AppForeground.isForeground) {
            Log.d(TAG, "keine Benachrichtigung: App im Vordergrund")
            return
        }
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) {
            Log.d(TAG, "keine Benachrichtigung: vom Nutzer deaktiviert")
            return
        }
        MessageChannel.LEGACY_IDS.forEach(manager::deleteNotificationChannel)
        manager.createNotificationChannel(NotificationChannel(MessageChannel.ID, MessageChannel.NAME, MessageChannel.IMPORTANCE))

        val show = settings.showSenderInNotifications
        val text = NotificationContent.forNewMessage(show, contact.alias)
        val public = NotificationContent.publicVersion()
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val publicNotification = Notification.Builder(context, MessageChannel.ID)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(public.title).setContentText(public.text)
            .build()
        val notification = Notification.Builder(context, MessageChannel.ID)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setCategory(MessageChannel.CATEGORY)
            .setContentTitle(text.title).setContentText(text.text)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(publicNotification)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        val id = NotificationContent.notificationId(show, contact.id)
        manager.notify(id, notification)
        Log.d(TAG, "Benachrichtigung gepostet (id=$id, Absender sichtbar=$show)")
    }

    private companion object {
        const val TAG = "MessageNotifier"
    }
}
