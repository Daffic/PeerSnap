package de.daffic.peersnap.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import de.daffic.peersnap.session.SessionState
import de.daffic.peersnap.ui.gate.GateScreen
import de.daffic.peersnap.ui.theme.PeerSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class GateScreenTest {
    @get:Rule val rule = createComposeRule()
    private var unlocks = 0
    private var resets = 0

    private fun show(state: SessionState) {
        unlocks = 0; resets = 0
        rule.setContent { PeerSnapTheme { GateScreen(state, { unlocks++ }, { resets++ }) } }
    }

    private fun tag(t: String) = rule.onNodeWithTag(t, useUnmergedTree = true)

    @Test fun authRequired_offersUnlock() {
        show(SessionState.AuthRequired)
        tag("gate-unlock").performClick()
        assertEquals(1, unlocks)
        tag("gate-reset").assertDoesNotExist()
    }

    @Test fun locked_showsMessageOnly() {
        show(SessionState.Locked)
        tag("gate-message").assertIsDisplayed()
        tag("gate-unlock").assertDoesNotExist()
    }

    @Test fun deviceNotSecure_explainsScreenLock() {
        show(SessionState.DeviceNotSecure)
        tag("gate-message").assertIsDisplayed()
        tag("gate-unlock").assertDoesNotExist()
    }

    @Test fun startFailed_showsReason() {
        show(SessionState.StartFailed("kaputt"))
        rule.onNodeWithTag("gate-message", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("gate-message", useUnmergedTree = true)
            .assertTextContains("kaputt", substring = true)
    }

    private fun resetFlow(state: SessionState) {
        show(state)
        tag("gate-message").assertIsDisplayed()
        tag("gate-reset").performClick()
        // Erst die Rückfrage, nichts wird ohne Bestätigung gelöscht.
        tag("reset-confirm").assertIsDisplayed()
        assertEquals(0, resets)
        tag("reset-cancel").performClick()
        assertEquals(0, resets)
        tag("reset-confirm").assertDoesNotExist()
        tag("gate-reset").performClick()
        tag("reset-confirm").performClick()
        assertEquals(1, resets)
    }

    @Test fun keyInvalidated_resetNeedsConfirmation() = resetFlow(SessionState.KeyInvalidated)

    @Test fun corrupted_resetNeedsConfirmation() = resetFlow(SessionState.Corrupted)
}
