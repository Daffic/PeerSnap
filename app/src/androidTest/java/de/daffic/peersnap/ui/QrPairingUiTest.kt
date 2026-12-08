package de.daffic.peersnap.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import de.daffic.peersnap.data.Contact
import de.daffic.peersnap.ui.pairing.AddContactDialog
import de.daffic.peersnap.ui.pairing.QrPairingPanel
import de.daffic.peersnap.ui.theme.PeerSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class QrPairingUiTest {
    @get:Rule val rule = createComposeRule()

    private val own = "ab12".repeat(16)
    private val bob = "cd34".repeat(16)
    private fun tag(t: String) = rule.onNodeWithTag(t, useUnmergedTree = true)
    private fun text(t: String) = rule.onNodeWithText(t, useUnmergedTree = true)

    // --- AddContactDialog ---

    @Test fun dialog_confirm_callsAdd_andClosesOnSuccess() {
        val added = mutableListOf<Pair<String, String>>()
        var dismissed = 0
        rule.setContent { PeerSnapTheme { AddContactDialog(bob, { k, a -> added += k to a; null }, { dismissed++ }) } }
        tag("alias-input").performTextInput("Bob")
        tag("add-confirm").performClick()
        rule.waitForIdle()
        assertEquals(listOf(bob to "Bob"), added)
        assertEquals(1, dismissed)
    }

    @Test fun dialog_showsError_andStaysOpen() {
        var dismissed = 0
        rule.setContent { PeerSnapTheme { AddContactDialog(bob, { _, _ -> "Alias fehlt" }, { dismissed++ }) } }
        tag("add-confirm").performClick()
        rule.waitForIdle()
        text("Alias fehlt").assertIsDisplayed()
        assertEquals(0, dismissed)
    }

    @Test fun dialog_cancel_dismisses_withoutAdding() {
        var added = 0; var dismissed = 0
        rule.setContent { PeerSnapTheme { AddContactDialog(bob, { _, _ -> added++; null }, { dismissed++ }) } }
        tag("add-cancel").performClick()
        assertEquals(0, added)
        assertEquals(1, dismissed)
    }

    @Test fun dialog_showsShortenedKey() {
        rule.setContent { PeerSnapTheme { AddContactDialog(bob, { _, _ -> null }, {}) } }
        text("Key: ${bob.take(8)}…${bob.takeLast(4)}").assertIsDisplayed()
    }

    // --- QrPairingPanel ---

    private val added = mutableListOf<Pair<String, String>>()

    private fun panel(contacts: List<Contact> = emptyList()) {
        rule.setContent {
            PeerSnapTheme {
                QrPairingPanel(own, contacts, { k, a -> added += k to a; null }) { onCode ->
                    // Der echte Scanner füllt eine Fläche; der Fake legt seine Knöpfe untereinander.
                    Column {
                        Button({ onCode("peersnap:$bob") }, Modifier.testTag("fake-valid")) { Text("valid") }
                        Button({ onCode("hallo") }, Modifier.testTag("fake-invalid")) { Text("invalid") }
                        Button({ onCode("peersnap:$own") }, Modifier.testTag("fake-own")) { Text("own") }
                    }
                }
            }
        }
    }

    @Test fun startsWithOwnCode_scannerNotActive() {
        panel()
        tag("qr-image").assertIsDisplayed()
        tag("fake-valid").assertDoesNotExist()
    }

    @Test fun switchingToScan_showsScanner_andHidesCode() {
        panel()
        tag("qr-mode-scan").performClick()
        tag("fake-valid").assertIsDisplayed()
        tag("qr-image").assertDoesNotExist()
        tag("qr-mode-show").performClick()
        tag("qr-image").assertIsDisplayed()
        tag("fake-valid").assertDoesNotExist()
    }

    @Test fun validScan_opensDialog_andAddsContact() {
        panel()
        tag("qr-mode-scan").performClick()
        tag("fake-valid").performClick()
        tag("alias-input").performTextInput("Bob")
        tag("add-confirm").performClick()
        rule.waitForIdle()
        assertEquals(listOf(bob to "Bob"), added)
        tag("alias-input").assertDoesNotExist()
    }

    @Test fun invalidScan_showsMessage_noDialog() {
        panel()
        tag("qr-mode-scan").performClick()
        tag("fake-invalid").performClick()
        text("Das ist kein PeerSnap-Code.").assertIsDisplayed()
        tag("alias-input").assertDoesNotExist()
    }

    @Test fun ownCode_isRefused() {
        panel()
        tag("qr-mode-scan").performClick()
        tag("fake-own").performClick()
        text("Das ist dein eigener Code.").assertIsDisplayed()
    }

    @Test fun existingContact_isReported() {
        panel(listOf(Contact(id = 1, publicKey = bob, alias = "Bobby", pairedAt = 0, verified = true)))
        tag("qr-mode-scan").performClick()
        tag("fake-valid").performClick()
        text("Schon als Kontakt gespeichert: Bobby").assertIsDisplayed()
        tag("alias-input").assertDoesNotExist()
    }

    @Test fun messageDisappears_whenSwitchingBackToTheCode() {
        panel()
        tag("qr-mode-scan").performClick()
        tag("fake-invalid").performClick()
        tag("qr-mode-show").performClick()
        text("Das ist kein PeerSnap-Code.").assertDoesNotExist()
    }
}
