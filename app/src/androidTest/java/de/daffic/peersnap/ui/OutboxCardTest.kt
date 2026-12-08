package de.daffic.peersnap.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import de.daffic.peersnap.chats.OutboxItem
import de.daffic.peersnap.data.MessageType
import de.daffic.peersnap.ui.settings.MAX_SHOWN
import de.daffic.peersnap.ui.settings.OutboxCard
import de.daffic.peersnap.ui.theme.PeerSnapTheme
import org.junit.Rule
import org.junit.Test

class OutboxCardTest {
    @get:Rule val rule = createComposeRule()
    private val h = 3_600_000L
    private val d = 24 * h

    private fun item(id: Long, type: MessageType = MessageType.TEXT, text: String? = "Hallo", progress: Int? = null, alias: String = "Bob") =
        OutboxItem(id, alias, type, text, 2 * h, 29 * d, progress, 3)

    private fun show(items: List<OutboxItem>) = rule.setContent { PeerSnapTheme { OutboxCard(items) } }
    private fun tag(t: String) = rule.onNodeWithTag(t, useUnmergedTree = true)
    private fun text(t: String) = rule.onNodeWithText(t, useUnmergedTree = true)

    @Test fun empty_showsAllDelivered() {
        show(emptyList())
        text("Alles zugestellt").assertIsDisplayed()
        tag("outbox-1").assertDoesNotExist()
    }

    @Test fun showsSummaryAndRows() {
        show(listOf(item(1), item(2, MessageType.IMAGE, null, alias = "Carl")))
        text("2 Nachrichten warten").assertIsDisplayed()
        tag("outbox-1").assertIsDisplayed()
        text("Hallo").assertIsDisplayed()
        text("Foto").assertIsDisplayed()
        text("Carl").assertIsDisplayed()
    }

    @Test fun row_showsWaitingAndExpiry() {
        show(listOf(item(1)))
        rule.onNodeWithText("seit 2 h", substring = true, useUnmergedTree = true).assertIsDisplayed()
        rule.onNodeWithText("verfällt in 29 Tagen", substring = true, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun mediaProgress_isShown() {
        show(listOf(item(1, MessageType.VIDEO, null, progress = 40)))
        rule.onNodeWithText("40 %", substring = true, useUnmergedTree = true).assertIsDisplayed()
    }

    @Test fun longList_isCut_withMoreHint() {
        show((1L..(MAX_SHOWN + 3L)).map { item(it) })
        text("${MAX_SHOWN + 3} Nachrichten warten").assertIsDisplayed()
        tag("outbox-$MAX_SHOWN").assertIsDisplayed()
        tag("outbox-${MAX_SHOWN + 1}").assertDoesNotExist()
        text("… und 3 weitere").assertIsDisplayed()
    }
}
