package de.daffic.peersnap

import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Das Öffnen eines Mediums zählt sofort als Ansicht. Würde die Activity beim Drehen (oder bei anderen
 * Konfigurationsänderungen) neu erstellt, ginge die geöffnete Ansicht verloren und die Ansicht wäre verbraucht.
 */
class MainActivityConfigTest {
    private val changes: Int get() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        return ctx.packageManager.getActivityInfo(ComponentName(ctx, MainActivity::class.java), PackageManager.MATCH_DEFAULT_ONLY).configChanges
    }

    private fun assertHandles(flag: Int, name: String) = assertTrue("$name wird nicht selbst behandelt", changes and flag == flag)

    @Test fun rotation_doesNotRecreateActivity() {
        assertHandles(ActivityInfo.CONFIG_ORIENTATION, "orientation")
        assertHandles(ActivityInfo.CONFIG_SCREEN_SIZE, "screenSize")
        assertHandles(ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE, "smallestScreenSize")
        assertHandles(ActivityInfo.CONFIG_SCREEN_LAYOUT, "screenLayout")
    }

    @Test fun otherCommonChanges_doNotRecreateActivity() {
        assertHandles(ActivityInfo.CONFIG_KEYBOARD_HIDDEN, "keyboardHidden")
        assertHandles(ActivityInfo.CONFIG_UI_MODE, "uiMode")
        assertHandles(ActivityInfo.CONFIG_DENSITY, "density")
        assertHandles(ActivityInfo.CONFIG_FONT_SCALE, "fontScale")
        assertHandles(ActivityInfo.CONFIG_LOCALE, "locale")
        assertHandles(ActivityInfo.CONFIG_LAYOUT_DIRECTION, "layoutDirection")
    }
}
