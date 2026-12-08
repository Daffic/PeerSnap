package de.daffic.peersnap.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import de.daffic.peersnap.chats.TtlOptions
import de.daffic.peersnap.ui.chats.ChatScreen
import de.daffic.peersnap.ui.theme.PeerSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ChatTimerUiTest {
    @get:Rule val rule = createComposeRule()
    private val picks = mutableListOf<Long?>()

    private fun show(ttl: Long?) {
        picks.clear()
        rule.setContent {
            PeerSnapTheme {
                ChatScreen("Alice", "k1", emptyList(), false, {}, {}, {}, {}, {}, {}, ttlMillis = ttl, onSetTtl = { picks += it })
            }
        }
    }

    private fun tag(t: String) = rule.onNodeWithTag(t, useUnmergedTree = true)

    @Test fun menu_showsCurrentTimer_andPickingReports() {
        show(null)
        tag("menu").performClick()
        tag("menu-timer").assertIsDisplayed()
        tag("menu-timer").performClick()
        tag("ttl-${TtlOptions.all.first()}").performClick()
        assertEquals(listOf<Long?>(TtlOptions.all.first()), picks)
    }

    @Test fun menu_showsChatSpecificTimer() {
        show(7 * 86_400_000L)
        tag("menu").performClick()
        rule.onNodeWithTag("menu-timer", useUnmergedTree = true).assertIsDisplayed()
        rule.onNode(androidx.compose.ui.test.hasText("Timer: 7 Tage"), useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun menu_detailsSavesAliasAndNote() {
        val saved = mutableListOf<Pair<String, String>>()
        rule.setContent {
            PeerSnapTheme {
                ChatScreen("Alice", "k1", emptyList(), false, {}, {}, {}, {}, {}, {}, note = "alt", verified = true, onSaveContact = { a, n -> saved += a to n; null })
            }
        }
        tag("menu").performClick()
        tag("menu-details").performClick()
        tag("detail-save").performClick()
        rule.waitForIdle()
        assertEquals(listOf("Alice" to "alt"), saved)
    }
}
