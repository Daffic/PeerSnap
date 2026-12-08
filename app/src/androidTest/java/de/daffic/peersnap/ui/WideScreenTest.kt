package de.daffic.peersnap.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import de.daffic.peersnap.ui.chats.ChatListScreen
import de.daffic.peersnap.ui.chats.ChatScreen
import de.daffic.peersnap.ui.glass.ContentMaxWidth
import de.daffic.peersnap.ui.theme.PeerSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Auf Tablets und im Querformat darf der Inhalt nicht über den ganzen Bildschirm gezogen werden. */
class WideScreenTest {
    @get:Rule val rule = createComposeRule()

    private fun widthOf(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().size.width
    private fun centerOf(tag: String) = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center.x

    @Test fun chat_isLimitedAndCentered() {
        rule.setContent {
            PeerSnapTheme { Box(Modifier.requiredSize(1200.dp, 700.dp).testTag("outer")) { ChatScreen("Alice", "k1", emptyList(), false, {}, {}, {}, {}, {}, {}) } }
        }
        val max = with(rule.density) { ContentMaxWidth.roundToPx() }
        for (tag in listOf("messages", "input", "back")) assertTrue("$tag zu breit", widthOf(tag) <= max)
        for (tag in listOf("messages")) assertTrue("$tag nicht mittig", kotlin.math.abs(centerOf(tag) - centerOf("outer")) < 2f)
        assertEquals(max, widthOf("messages"))
    }

    @Test fun chatList_isLimited() {
        rule.setContent {
            PeerSnapTheme { Box(Modifier.requiredSize(1200.dp, 700.dp)) { ChatListScreen(emptyList(), 0L, {}, {}) } }
        }
        val max = with(rule.density) { ContentMaxWidth.roundToPx() }
        assertEquals(max, widthOf("chat-list"))
    }

    @Test fun narrowScreen_isNotAffected() {
        rule.setContent {
            PeerSnapTheme { Box(Modifier.requiredSize(360.dp, 700.dp)) { ChatScreen("Alice", "k1", emptyList(), false, {}, {}, {}, {}, {}, {}) } }
        }
        assertEquals(with(rule.density) { 360.dp.roundToPx() }, widthOf("messages"))
    }
}
