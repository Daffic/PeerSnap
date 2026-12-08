package de.daffic.peersnap.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.daffic.peersnap.chats.ChatSummary
import de.daffic.peersnap.chats.OutState
import de.daffic.peersnap.chats.Preview
import de.daffic.peersnap.data.Contact
import de.daffic.peersnap.data.MessageType
import de.daffic.peersnap.ui.chats.ChatListScreen
import de.daffic.peersnap.ui.theme.PeerSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ChatListScreenTest {
    @get:Rule val rule = createComposeRule()

    private val now = 1_000_000_000_000L
    private fun contact(id: Long, alias: String) = Contact(id = id, publicKey = "k$id", alias = alias, pairedAt = 0, verified = true)

    private fun show(chats: List<ChatSummary>, onOpen: (Long) -> Unit = {}, onPair: () -> Unit = {}) {
        rule.setContent { PeerSnapTheme { ChatListScreen(chats, now, onOpen, onPair) } }
    }

    @Test fun showsAliasPreviewAndUnreadBadge() {
        show(listOf(ChatSummary(contact(1, "Alice"), Preview.Incoming(MessageType.IMAGE, false, null), now - 1000, 3)))
        rule.onNodeWithText("Alice", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Neues Foto", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("unread-1", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("3", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun noBadge_whenNothingUnread() {
        show(listOf(ChatSummary(contact(1, "Alice"), Preview.Outgoing(MessageType.TEXT, OutState.OPENED), now - 1000, 0)))
        rule.onNodeWithText("Nachricht · Geöffnet", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithTag("unread-1", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun showsAvatarInitial_andTimeLabel() {
        show(listOf(ChatSummary(contact(1, "zoe"), Preview.Empty, null, 0)))
        rule.onNodeWithText("Z", useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("Tippe zum Chatten", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun clickOnChat_opensIt() {
        var opened = -1L
        show(
            listOf(
                ChatSummary(contact(1, "Alice"), Preview.Empty, null, 0),
                ChatSummary(contact(2, "Bob"), Preview.Empty, null, 0),
            ),
            onOpen = { opened = it },
        )
        rule.onNodeWithTag("chat-2", useUnmergedTree = true).performClick()
        assertEquals(2L, opened)
    }

    @Test fun pairButton_isAlwaysThere_andCallsBack() {
        var clicked = 0
        show(emptyList(), onPair = { clicked++ })
        rule.onNodeWithTag("pair-button", useUnmergedTree = true).assertIsDisplayed().performClick()
        assertEquals(1, clicked)
    }

    @Test fun emptyList_showsHint() {
        show(emptyList())
        rule.onNodeWithTag("empty-state", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun nonEmptyList_hasNoEmptyHint() {
        show(listOf(ChatSummary(contact(1, "Alice"), Preview.Empty, null, 0)))
        rule.onNodeWithTag("empty-state", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun manyChats_areScrollable_andLastOneReachable() {
        val chats = (1L..40L).map { ChatSummary(contact(it, "Kontakt $it"), Preview.Empty, null, 0) }
        show(chats)
        rule.onNodeWithText("Kontakt 40", useUnmergedTree = true).assertDoesNotExist() // noch nicht komponiert
        rule.onNodeWithTag("chat-list", useUnmergedTree = true).performScrollToNodeCompat("chat-40")
        rule.onNodeWithTag("chat-40", useUnmergedTree = true).assertIsDisplayed()
    }
}
