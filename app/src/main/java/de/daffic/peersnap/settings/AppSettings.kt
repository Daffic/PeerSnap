package de.daffic.peersnap.settings

import android.content.Context
import de.daffic.peersnap.applock.LockTimeouts

/** Einfache Nutzereinstellungen (SharedPreferences). Enthält nichts Geheimes. */
class AppSettings(context: Context, name: String = DEFAULT_NAME) {
    private val prefs = context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)

    var showSenderInNotifications: Boolean
        get() = prefs.getBoolean(KEY_SHOW_SENDER, false)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_SENDER, value).apply()

    var autostartHintDismissed: Boolean
        get() = prefs.getBoolean(KEY_AUTOSTART_DISMISSED, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTOSTART_DISMISSED, value).apply()

    /** Zeit im Hintergrund, nach der die App wieder gesperrt wird. Unbekannte gespeicherte Werte gelten als "bei jedem Öffnen". */
    var lockTimeoutMillis: Long
        get() = prefs.getLong(KEY_LOCK_TIMEOUT, LockTimeouts.DEFAULT).takeIf { it in LockTimeouts.options } ?: LockTimeouts.DEFAULT
        set(value) {
            require(value in LockTimeouts.options) { "Unbekannte Sperrzeit: $value" }
            prefs.edit().putLong(KEY_LOCK_TIMEOUT, value).apply()
        }

    companion object {
        const val DEFAULT_NAME = "settings"
        private const val KEY_AUTOSTART_DISMISSED = "autostart_hint_dismissed"
        private const val KEY_LOCK_TIMEOUT = "lock_timeout_millis"
        private const val KEY_SHOW_SENDER = "notification_show_sender"
    }
}
