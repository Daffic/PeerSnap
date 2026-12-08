package de.daffic.peersnap.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.daffic.peersnap.ui.theme.PeerSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class CaptureControlsTest {
    @get:Rule val rule = createComposeRule()

    private fun tag(t: String) = rule.onNodeWithTag(t, useUnmergedTree = true)
    private fun text(t: String) = rule.onNodeWithText(t, useUnmergedTree = true)

    private val modes = mutableListOf<CaptureMode>()
    private var shutter = 0; private var flip = 0; private var close = 0

    private fun show(mode: CaptureMode = CaptureMode.PHOTO, recording: Boolean = false, elapsed: Long = 0, error: String? = null) {
        modes.clear(); shutter = 0; flip = 0; close = 0
        rule.setContent {
            PeerSnapTheme { Box(Modifier.fillMaxSize()) { CaptureControls(mode, recording, elapsed, error, { modes += it }, { shutter++ }, { flip++ }, { close++ }) } }
        }
    }

    @Test fun idle_showsAllControls_andReportsTaps() {
        show()
        tag("cap-shutter").assertIsDisplayed().performClick()
        tag("cap-flip").performClick()
        tag("cap-close").performClick()
        tag("cap-mode-video").performClick()
        assertEquals(1, shutter); assertEquals(1, flip); assertEquals(1, close)
        assertEquals(listOf(CaptureMode.VIDEO), modes)
        tag("cap-timer").assertDoesNotExist()
    }

    @Test fun recording_showsTimer_hidesModes_andBlocksFlip() {
        show(CaptureMode.VIDEO, recording = true, elapsed = 7_000)
        tag("cap-timer").assertIsDisplayed()
        text("0:07").assertIsDisplayed()
        tag("cap-mode-photo").assertDoesNotExist()
        tag("cap-mode-video").assertDoesNotExist()
        tag("cap-flip").assertIsNotEnabled()
    }

    @Test fun shutter_whileRecording_isDisabledUntilMinimumDuration() {
        show(CaptureMode.VIDEO, recording = true, elapsed = 500)
        tag("cap-shutter").assertIsNotEnabled()
    }

    @Test fun shutter_whileRecording_worksAfterMinimumDuration() {
        show(CaptureMode.VIDEO, recording = true, elapsed = 1_000)
        tag("cap-shutter").assertIsEnabled().performClick()
        assertEquals(1, shutter)
    }

    @Test fun photoShutter_isNeverBlocked() {
        show(CaptureMode.PHOTO, recording = false, elapsed = 0)
        tag("cap-shutter").assertIsEnabled()
    }

    @Test fun error_isShown() {
        show(error = "Aufnahme zu kurz (Code 8)")
        text("Aufnahme zu kurz (Code 8)").assertIsDisplayed()
    }

    @Test fun shutter_describesItsAction() {
        show(CaptureMode.PHOTO)
        tag("cap-shutter").assertContentDescriptionEquals("Foto aufnehmen")
    }
}
