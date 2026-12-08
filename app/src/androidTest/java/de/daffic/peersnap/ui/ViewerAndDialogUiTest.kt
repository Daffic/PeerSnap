package de.daffic.peersnap.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import de.daffic.peersnap.ui.pairing.AppDialog
import de.daffic.peersnap.ui.theme.PeerSnapTheme
import de.daffic.peersnap.ui.viewer.VideoControls
import de.daffic.peersnap.ui.viewer.ViewerChrome
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ViewerAndDialogUiTest {
    @get:Rule val rule = createComposeRule()

    private fun tag(t: String) = rule.onNodeWithTag(t, useUnmergedTree = true)
    private fun text(t: String) = rule.onNodeWithText(t, useUnmergedTree = true)

    // --- AppDialog ---

    private fun dialog(destructive: Boolean = false, onConfirm: () -> Unit = {}, onDismiss: () -> Unit = {}) {
        rule.setContent {
            PeerSnapTheme {
                AppDialog("Titel", onDismiss, "Ja", onConfirm, "ok", "nein", destructive) { Text("Inhalt") }
            }
        }
    }

    @Test fun dialog_showsTitleContentAndButtons() {
        dialog()
        text("Titel").assertIsDisplayed()
        text("Inhalt").assertIsDisplayed()
        text("Ja").assertIsDisplayed()
        text("Abbrechen").assertIsDisplayed()
    }

    @Test fun dialog_buttonsCallBack() {
        var confirmed = 0; var dismissed = 0
        dialog(onConfirm = { confirmed++ }, onDismiss = { dismissed++ })
        tag("ok").performClick()
        tag("nein").performClick()
        assertEquals(1, confirmed)
        assertEquals(1, dismissed)
    }

    @Test fun dialog_destructiveVariant_rendersToo() {
        dialog(destructive = true)
        tag("ok").assertIsDisplayed()
    }

    // --- ViewerChrome ---

    @Test fun chrome_closeButtonCallsBack() {
        var closed = 0
        rule.setContent { PeerSnapTheme { Box(Modifier.fillMaxSize()) { ViewerChrome("Info", { closed++ }) } } }
        tag("viewer-close").assertIsDisplayed().performClick()
        assertEquals(1, closed)
    }

    @Test fun chrome_infoIsHorizontallyCentered_andNoOldCloseText() {
        rule.setContent { PeerSnapTheme { Box(Modifier.fillMaxSize()) { ViewerChrome("Noch 5 s · letzte Ansicht", {}) } } }
        text("Noch 5 s · letzte Ansicht").assertIsDisplayed()
        text("Schließen").assertDoesNotExist()
        val root = rule.onRoot().fetchSemanticsNode().boundsInRoot
        val info = tag("viewer-info").fetchSemanticsNode().boundsInRoot
        assertTrue("Mitte Info ${info.center.x} vs Root ${root.center.x}", abs(info.center.x - root.center.x) < 2f)
    }

    // --- VideoControls ---

    private fun controls(playing: Boolean = true, ended: Boolean = false, pos: Long = 5_000, dur: Long = 20_000, onToggle: () -> Unit = {}, onSeek: (Float) -> Unit = {}) {
        rule.setContent { PeerSnapTheme { Box(Modifier.fillMaxSize()) { VideoControls(playing, ended, pos, dur, onToggle, onSeek) } } }
    }

    @Test fun controls_showTimes() {
        controls(pos = 5_000, dur = 65_000)
        text("0:05").assertIsDisplayed()
        text("1:05").assertIsDisplayed()
    }

    @Test fun controls_toggleCallsBack() {
        var toggles = 0
        controls(onToggle = { toggles++ })
        tag("play-toggle").performClick()
        assertEquals(1, toggles)
    }

    @Test fun controls_describeStateForAccessibility() {
        controls(playing = true)
        rule.onNodeWithTag("play-toggle", useUnmergedTree = true).assertContentDescriptionEquals("Pause")
    }

    @Test fun controls_whenPaused_offerPlay() {
        controls(playing = false)
        rule.onNodeWithTag("play-toggle", useUnmergedTree = true).assertContentDescriptionEquals("Wiedergabe")
    }

    @Test fun controls_whenEnded_offerRestart() {
        controls(playing = false, ended = true)
        rule.onNodeWithTag("play-toggle", useUnmergedTree = true).assertContentDescriptionEquals("Nochmal abspielen")
    }

    @Test fun controls_seekBarReportsFraction() {
        val seeks = mutableListOf<Float>()
        controls(onSeek = { seeks += it })
        tag("seek-bar").performTouchInput { swipeRight() }
        assertTrue(seeks.isNotEmpty())
        assertTrue(seeks.all { it in 0f..1f })
        assertTrue("letzter Wert ${seeks.last()}", seeks.last() > 0.8f)
    }

    @Test fun controls_unknownDuration_doesNotCrash() {
        controls(pos = 0, dur = 0)
        tag("seek-bar").assertIsDisplayed()
    }
}
