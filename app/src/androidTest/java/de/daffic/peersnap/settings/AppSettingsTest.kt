package de.daffic.peersnap.settings

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AppSettingsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val prefsName = "settings-test"

    @Before fun clear() { context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().clear().commit() }

    @Test fun senderInNotifications_isOffByDefault() {
        assertFalse(AppSettings(context, prefsName).showSenderInNotifications)
    }

    @Test fun senderInNotifications_isPersisted() {
        AppSettings(context, prefsName).showSenderInNotifications = true
        assertTrue(AppSettings(context, prefsName).showSenderInNotifications)
        AppSettings(context, prefsName).showSenderInNotifications = false
        assertFalse(AppSettings(context, prefsName).showSenderInNotifications)
    }

    @Test fun autostartHint_isNotDismissedByDefault_andPersistsWhenDismissed() {
        assertFalse(AppSettings(context, prefsName).autostartHintDismissed)
        AppSettings(context, prefsName).autostartHintDismissed = true
        assertTrue(AppSettings(context, prefsName).autostartHintDismissed)
    }

    @Test fun lockTimeout_defaultsToEveryOpening_andPersists() {
        assertEquals(0L, AppSettings(context, prefsName).lockTimeoutMillis)
        AppSettings(context, prefsName).lockTimeoutMillis = 5 * 60_000L
        assertEquals(5 * 60_000L, AppSettings(context, prefsName).lockTimeoutMillis)
    }

    @Test fun lockTimeout_rejectsValuesOutsideTheOptions() {
        val settings = AppSettings(context, prefsName)
        assertThrows(IllegalArgumentException::class.java) { settings.lockTimeoutMillis = 7_000L }
        assertThrows(IllegalArgumentException::class.java) { settings.lockTimeoutMillis = -1L }
        assertEquals(0L, settings.lockTimeoutMillis)
    }

    @Test fun lockTimeout_corruptStoredValue_fallsBackToStrictest() {
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().putLong("lock_timeout_millis", 99_999_999L).commit()
        assertEquals(0L, AppSettings(context, prefsName).lockTimeoutMillis)
    }
}
