package de.daffic.peersnap.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.daffic.peersnap.ui.pairing.PairingChoice
import de.daffic.peersnap.ui.settings.SettingsScreen
import de.daffic.peersnap.ui.shell.Tab
import de.daffic.peersnap.ui.shell.TabBar
import de.daffic.peersnap.ui.theme.PeerSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ShellPartsTest {
    @get:Rule val rule = createComposeRule()

    private fun tag(t: String) = rule.onNodeWithTag(t, useUnmergedTree = true)
    private fun text(t: String) = rule.onNodeWithText(t, useUnmergedTree = true)

    // --- TabBar ---

    @Test fun tabBar_marksTheSelectedTab() {
        rule.setContent { PeerSnapTheme { TabBar(Tab.SETTINGS, {}) } }
        tag("tab-settings").assertIsSelected()
        tag("tab-chats").assertIsNotSelected()
    }

    @Test fun tabBar_reportsTaps() {
        val picked = mutableListOf<Tab>()
        rule.setContent { PeerSnapTheme { TabBar(Tab.CHATS, { picked += it }) } }
        tag("tab-settings").performClick()
        tag("tab-chats").performClick()
        assertEquals(listOf(Tab.SETTINGS, Tab.CHATS), picked)
    }

    @Test fun tabBar_showsLabels() {
        rule.setContent { PeerSnapTheme { TabBar(Tab.CHATS, {}) } }
        text("Chats").assertIsDisplayed()
        text("Einstellungen").assertIsDisplayed()
    }

    // --- SettingsScreen ---

    @Test fun settings_showsTitleAndKey_andCopyCallsBack() {
        var copied = 0
        rule.setContent { PeerSnapTheme { SettingsScreen("abc123key", { copied++ }) } }
        text("Einstellungen").assertIsDisplayed()
        text("abc123key").assertIsDisplayed()
        tag("copy-key").performClick()
        assertEquals(1, copied)
    }

    @Test fun settings_showsNotificationSwitch() {
        rule.setContent { PeerSnapTheme { SettingsScreen("k", {}) } }
        text("Absender in Benachrichtigung zeigen").assertIsDisplayed()
    }

    // --- PairingChoice ---

    @Test fun pairingChoice_offersBothWays_andReports() {
        var nfc = 0; var qr = 0
        rule.setContent { PeerSnapTheme { PairingChoice(true, { nfc++ }, { qr++ }) } }
        tag("pair-nfc").performClick()
        tag("pair-qr").performClick()
        assertEquals(1, nfc)
        assertEquals(1, qr)
    }

    @Test fun pairingChoice_withoutNfc_disablesNfcAndExplainsWhy() {
        var nfc = 0; var qr = 0
        rule.setContent { PeerSnapTheme { PairingChoice(false, { nfc++ }, { qr++ }) } }
        tag("pair-nfc").assertIsNotEnabled()
        text("Auf diesem Gerät nicht verfügbar").assertIsDisplayed()
        tag("pair-qr").performClick()
        assertEquals(0, nfc)
        assertEquals(1, qr)
    }
}
