package de.daffic.peersnap.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.graphics.toPixelMap
import de.daffic.peersnap.pairing.NfcAvailability
import de.daffic.peersnap.ui.glass.GlassRoutes
import de.daffic.peersnap.ui.pairing.NfcPairingPanel
import de.daffic.peersnap.ui.theme.PeerSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class RoutesAndNfcPanelTest {
    @get:Rule val rule = createComposeRule()

    private fun tag(t: String) = rule.onNodeWithTag(t, useUnmergedTree = true)
    private fun text(t: String) = rule.onNodeWithText(t, useUnmergedTree = true)

    // --- Routen: Hintergrund steht fest ---

    @Test fun duringTheRouteTransition_noLightWindowBackgroundShinesThrough() {
        var target by mutableStateOf<Long?>(null)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            PeerSnapTheme(darkTheme = true) {
                GlassRoutes(target, body = { Box(Modifier.fillMaxSize()) }, overlay = { })
            }
        }
        rule.mainClock.advanceTimeBy(600)
        target = 1L
        for (ms in listOf(16L, 60L, 80L, 120L)) {
            rule.mainClock.advanceTimeBy(ms)
            val image = rule.onRoot().captureToImage().toPixelMap()
            for ((x, y) in listOf(2 to 2, image.width - 3 to 2, 2 to image.height - 3, image.width / 2 to image.height / 2)) {
                val l = image[x, y].luminance()
                assertTrue("Pixel ($x,$y) zu hell ($l) nach ${ms}ms", l < 0.35f)
            }
        }
    }

    @Test fun routes_showBodyAndOverlay_forTheCurrentTarget() {
        var target by mutableStateOf<Long?>(null)
        rule.setContent {
            PeerSnapTheme {
                GlassRoutes(
                    target,
                    body = { t -> androidx.compose.material3.Text(if (t == null) "Liste" else "Chat $t") },
                    overlay = { t -> androidx.compose.material3.Text(if (t == null) "Tabs" else "Eingabe") },
                )
            }
        }
        text("Liste").assertIsDisplayed()
        text("Tabs").assertIsDisplayed()
        target = 5L
        rule.waitForIdle()
        text("Chat 5").assertIsDisplayed()
        text("Eingabe").assertIsDisplayed()
        text("Liste").assertDoesNotExist()
        text("Tabs").assertDoesNotExist()
    }

    // --- NFC-Knopf ---

    private fun panel(av: NfcAvailability = NfcAvailability.READY, active: Boolean = false, message: String? = null, onToggle: () -> Unit = {}) {
        rule.setContent { PeerSnapTheme { NfcPairingPanel(av, active, onToggle, message) } }
    }

    @Test fun ready_showsRoundStartButton_andReportsTap() {
        var taps = 0
        panel(onToggle = { taps++ })
        tag("nfc-start").assertIsDisplayed().performClick()
        assertEquals(1, taps)
        text("Zum Starten tippen").assertIsDisplayed()
    }

    @Test fun pulse_onlyWhileActive() {
        panel(active = false)
        tag("nfc-pulse").assertDoesNotExist()
    }

    @Test fun active_pulses_andShowsHint_andStillStoppable() {
        var taps = 0
        panel(active = true, onToggle = { taps++ })
        tag("nfc-pulse").assertIsDisplayed()
        text("Handys Rücken an Rücken halten …").assertIsDisplayed()
        tag("nfc-start").performClick()
        assertEquals(1, taps)
    }

    @Test fun unsupported_hasNoButton_andPointsToQr() {
        panel(NfcAvailability.UNSUPPORTED)
        tag("nfc-start").assertDoesNotExist()
        text("Dieses Gerät hat kein NFC. Nutze stattdessen den QR-Code.").assertIsDisplayed()
    }

    @Test fun disabled_hasNoButton_andExplains() {
        panel(NfcAvailability.DISABLED)
        tag("nfc-start").assertDoesNotExist()
        text("NFC ist ausgeschaltet. In den Systemeinstellungen aktivieren.").assertIsDisplayed()
    }

    @Test fun message_isShown() {
        panel(message = "Schon als Kontakt gespeichert: Alice")
        text("Schon als Kontakt gespeichert: Alice").assertIsDisplayed()
    }

    @Test fun noOldDebugTexts() {
        panel()
        text("NFC-Kopplung").assertDoesNotExist()
        text("Per NFC koppeln").assertDoesNotExist()
    }
}
