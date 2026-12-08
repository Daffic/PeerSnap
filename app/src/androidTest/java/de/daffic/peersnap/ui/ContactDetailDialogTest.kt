package de.daffic.peersnap.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import de.daffic.peersnap.ui.chats.ContactDetailDialog
import de.daffic.peersnap.ui.theme.PeerSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ContactDetailDialogTest {
    @get:Rule val rule = createComposeRule()
    private val key = "ab".repeat(32)
    private val saved = mutableListOf<Pair<String, String>>()
    private var dismissed = 0

    private fun show(verified: Boolean = true, result: String? = null) {
        saved.clear(); dismissed = 0
        rule.setContent {
            PeerSnapTheme {
                ContactDetailDialog("Bob", "Kollege", key, verified, { a, n -> saved += a to n; result }, { dismissed++ })
            }
        }
    }

    private fun tag(t: String) = rule.onNodeWithTag(t, useUnmergedTree = true)

    @Test fun prefillsAliasAndNote() {
        show()
        tag("detail-alias").assertTextContains("Bob")
        tag("detail-note").assertTextContains("Kollege")
    }

    @Test fun showsVerifiedStatus() {
        show(verified = true)
        rule.onNodeWithText("Verifiziert", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun showsUnverifiedStatus() {
        show(verified = false)
        rule.onNodeWithText("Nicht verifiziert", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun showsKey() {
        show()
        tag("detail-key").assertTextContains(key, substring = true)
    }

    @Test fun save_reportsEditedValues_andCloses() {
        show()
        tag("detail-alias").performTextClearance()
        tag("detail-alias").performTextInput("Robert")
        tag("detail-note").performTextClearance()
        tag("detail-note").performTextInput("Kollege aus Köln")
        tag("detail-save").performClick()
        rule.waitForIdle()
        assertEquals(listOf("Robert" to "Kollege aus Köln"), saved)
        assertEquals(1, dismissed)
    }

    @Test fun save_error_staysOpen_andShowsMessage() {
        show(result = "Alias darf nicht leer sein")
        tag("detail-save").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Alias darf nicht leer sein", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(0, dismissed)
    }

    @Test fun cancel_dismissesWithoutSaving() {
        show()
        tag("detail-cancel").performClick()
        assertEquals(0, saved.size)
        assertEquals(1, dismissed)
    }
}
