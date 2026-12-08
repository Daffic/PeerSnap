package de.daffic.peersnap.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.geometry.Offset
import de.daffic.peersnap.ui.glass.DialogHost
import de.daffic.peersnap.ui.glass.DialogHostState
import de.daffic.peersnap.ui.glass.GlassHost
import de.daffic.peersnap.ui.glass.GlassMenu
import de.daffic.peersnap.ui.glass.GlassSheet
import de.daffic.peersnap.ui.glass.LocalDialogHost
import de.daffic.peersnap.ui.glass.MenuItem
import de.daffic.peersnap.ui.pairing.AppDialog
import de.daffic.peersnap.ui.theme.PeerSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class InWindowUiTest {
    @get:Rule val rule = createComposeRule()

    private fun tag(t: String) = rule.onNodeWithTag(t, useUnmergedTree = true)
    private fun text(t: String) = rule.onNodeWithText(t, useUnmergedTree = true)

    // --- Dialoge im App-Fenster ---

    private var show by mutableStateOf(true)
    private var inner by mutableStateOf("eins")
    private var confirmed = 0
    private var dismissed = 0

    private fun hostedDialog() {
        show = true; inner = "eins"; confirmed = 0; dismissed = 0
        rule.setContent {
            PeerSnapTheme {
                val host = remember { DialogHostState() }
                CompositionLocalProvider(LocalDialogHost provides host) {
                    GlassHost(overlay = { DialogHost(host) }, body = { Text("Hintergrund") })
                    if (show) AppDialog("Titel", { dismissed++ }, "Ja", { confirmed++ }, "ok", "nein") { Text(inner) }
                }
            }
        }
    }

    @Test fun hostedDialog_isShown_andButtonsWork() {
        hostedDialog()
        text("Titel").assertIsDisplayed()
        text("eins").assertIsDisplayed()
        tag("ok").performClick()
        tag("nein").performClick()
        assertEquals(1, confirmed)
        assertEquals(1, dismissed)
    }

    @Test fun hostedDialog_followsCallerState() {
        hostedDialog()
        inner = "zwei"
        rule.waitForIdle()
        text("zwei").assertIsDisplayed()
        text("eins").assertDoesNotExist()
    }

    @Test fun hostedDialog_disappearsWhenCallerStopsShowingIt() {
        hostedDialog()
        show = false
        rule.waitForIdle()
        text("Titel").assertDoesNotExist()
    }

    @Test fun scrimDismisses_cardDoesNot() {
        hostedDialog()
        text("Titel").performClick() // Tipp auf die Karte
        assertEquals(0, dismissed)
        tag("dialog-scrim").performTouchInput { click(Offset(5f, 5f)) }
        assertEquals(1, dismissed)
    }

    // --- Menü ---

    private var menuOpen by mutableStateOf(true)
    private var picked = 0
    private var underneath = 0

    private fun menu() {
        menuOpen = true; picked = 0; underneath = 0
        rule.setContent {
            PeerSnapTheme {
                GlassHost(body = {
                    Button({ underneath++ }, Modifier.testTag("below")) { Text("unten") }
                }, overlay = {
                    GlassMenu(menuOpen, { menuOpen = false }, listOf(MenuItem("Kontakt löschen", "item-delete", destructive = true) { picked++ }))
                })
            }
        }
    }

    @Test fun menu_showsItems_andClickCallsItemAndCloses() {
        menu()
        text("Kontakt löschen").assertIsDisplayed()
        tag("item-delete").performClick()
        rule.waitForIdle()
        assertEquals(1, picked)
        assertEquals(false, menuOpen)
    }

    @Test fun menu_scrimDismisses() {
        menu()
        tag("menu-scrim").performTouchInput { click(Offset(5f, 5f)) }
        assertEquals(false, menuOpen)
        assertEquals(0, picked)
    }

    @Test fun hiddenMenu_doesNotBlockTheContentBelow() {
        menu()
        menuOpen = false
        rule.waitForIdle()
        tag("item-delete").assertDoesNotExist()
        tag("below").performClick()
        assertEquals(1, underneath)
    }

    // --- Sheet ---

    private var sheetOpen by mutableStateOf(true)
    private var tapsInSheet = 0

    private fun sheet() {
        sheetOpen = true; tapsInSheet = 0
        rule.setContent {
            PeerSnapTheme {
                GlassHost(body = { }, overlay = {
                    GlassSheet(sheetOpen, { sheetOpen = false }) {
                        Button({ tapsInSheet++ }, Modifier.testTag("in-sheet")) { Text("Inhalt") }
                    }
                })
            }
        }
    }

    @Test fun sheet_showsContent_whenVisible() {
        sheet()
        text("Inhalt").assertIsDisplayed()
        tag("in-sheet").performClick()
        assertEquals(1, tapsInSheet)
        assertEquals(true, sheetOpen)
    }

    @Test fun sheet_scrimDismisses() {
        sheet()
        tag("sheet-scrim").performTouchInput { click(Offset(5f, 5f)) }
        assertEquals(false, sheetOpen)
    }

    @Test fun sheet_hidden_hasNoContent() {
        sheet()
        sheetOpen = false
        rule.waitForIdle()
        text("Inhalt").assertDoesNotExist()
        tag("sheet-scrim").assertDoesNotExist()
    }
}
