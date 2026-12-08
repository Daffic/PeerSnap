package de.daffic.peersnap.settings

import android.content.Context

/** Einfache Nutzereinstellungen (SharedPreferences). Enthält nichts Geheimes. */
class AppSettings(context: Context, name: String = DEFAULT_NAME) {
    private val prefs = context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)

    var showSenderInNotifications: Boolean
        get() = prefs.getBoolean(KEY_SHOW_SENDER, false)
        set(value) = prefs.edit().putBoolean(KEY_SHOW_SENDER, value).apply()

    var autostartHintDismissed: Boolean
        get() = prefs.getBoolean(KEY_AUTOSTART_DISMISSED, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTOSTART_DISMISSED, value).apply()

    companion object {
        const val DEFAULT_NAME = "settings"
        private const val KEY_AUTOSTART_DISMISSED = "autostart_hint_dismissed"
        private const val KEY_SHOW_SENDER = "notification_show_sender"
    }
}
