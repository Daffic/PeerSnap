package de.daffic.peersnap.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import de.daffic.peersnap.chats.BubbleModel
import de.daffic.peersnap.chats.MediaAction
import de.daffic.peersnap.data.MessageType
import de.daffic.peersnap.ui.chats.ChatScreen
import de.daffic.peersnap.ui.theme.PeerSnapTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ChatScreenTest {
    @get:Rule val rule = createComposeRule()

    private class Calls {
        var back = 0; var camera = 0; var pick = 0; var deleted = 0
        val sent = mutableListOf<String>(); val media = mutableListOf<Long>()
    }

    private val calls = Calls()

    private fun text(id: Long, outgoing: Boolean, text: String, status: String? = null) =
        BubbleModel(id, outgoing, MessageType.TEXT, text, null, null, status)

    private fun media(id: Long, label: String, action: MediaAction?, outgoing: Boolean = false, status: String? = null) =
        BubbleModel(id, outgoing, MessageType.IMAGE, null, label, action, status)

    private fun show(bubbles: List<BubbleModel> = emptyList(), busy: Boolean = false) {
        rule.setContent {
            PeerSnapTheme {
                ChatScreen(
                    alias = "Alice", contactKey = "k1", bubbles = bubbles, busy = busy,
                    onBack = { calls.back++ }, onSend = { calls.sent += it }, onCamera = { calls.camera++ },
                    onPick = { calls.pick++ }, onMedia = { calls.media += it }, onDeleteContact = { calls.deleted++ },
                )
            }
        }
    }

    private fun tag(t: String) = rule.onNodeWithTag(t, useUnmergedTree = true)
    private fun text(t: String) = rule.onNodeWithText(t, useUnmergedTree = true)

    @Test fun showsAliasAndBothKindsOfBubbles() {
        show(listOf(text(1, false, "Hallo"), text(2, true, "Hi du", status = "Zugestellt")))
        text("Alice").assertIsDisplayed()
        text("Hallo").assertIsDisplayed()
        text("Hi du").assertIsDisplayed()
        tag("bubble-1").assertIsDisplayed()
        tag("bubble-2").assertIsDisplayed()
    }

    @Test fun incomingBubble_isLeftOfOutgoing_horizontally() {
        show(listOf(text(1, false, "links"), text(2, true, "rechts")))
        val left = tag("bubble-1").fetchSemanticsNode().boundsInRoot
        val right = tag("bubble-2").fetchSemanticsNode().boundsInRoot
        assertTrue("links ${left.left} rechts ${right.left}", left.left < right.left)
        assertTrue(left.right < right.right)
    }

    @Test fun outgoingStatus_isShown() {
        show(listOf(text(2, true, "Hi", status = "Gelesen")))
        tag("status-2").assertIsDisplayed()
        text("Gelesen").assertIsDisplayed()
    }

    @Test fun mediaBubble_showsLabelAndViewButton_thatCallsBack() {
        show(listOf(media(5, "Foto · aus Galerie", MediaAction.VIEW)))
        text("Foto · aus Galerie").assertIsDisplayed()
        text("Ansehen").assertIsDisplayed()
        tag("media-5").performClick()
        assertEquals(listOf(5L), calls.media)
    }

    @Test fun replayButton_andNoButtonWhenUsedUp() {
        show(listOf(media(5, "Video", MediaAction.REPLAY), media(6, "Foto", null)))
        text("Replay").assertIsDisplayed()
        tag("media-6").assertDoesNotExist()
    }

    @Test fun sendButton_disabledWhenBlank_enabledWithText_sendsAndClears() {
        show()
        tag("send").assertIsNotEnabled()
        tag("input").performTextInput("   ")
        tag("send").assertIsNotEnabled()
        tag("input").performTextInput("hallo")
        tag("send").assertIsEnabled().performClick()
        assertEquals(listOf("   hallo"), calls.sent) // wird unverändert übergeben, Trimmen übernimmt der Messenger
        rule.waitForIdle()
        tag("send").assertIsNotEnabled()
    }

    @Test fun cameraAndGallery_callBack() {
        show()
        tag("camera").performClick()
        tag("gallery").performClick()
        assertEquals(1, calls.camera)
        assertEquals(1, calls.pick)
    }

    @Test fun busy_disablesMediaButtons_andShowsHint() {
        show(busy = true)
        tag("camera").assertIsNotEnabled()
        tag("gallery").assertIsNotEnabled()
        text("Wird verarbeitet…").assertIsDisplayed()
    }

    @Test fun backButton_callsBack() {
        show()
        tag("back").performClick()
        assertEquals(1, calls.back)
    }

    @Test fun emptyChat_showsHint() {
        show()
        tag("chat-empty").assertIsDisplayed()
    }

    @Test fun deleteContact_needsConfirmation() {
        show()
        tag("menu").performClick()
        text("Kontakt löschen").performClick()
        assertEquals(0, calls.deleted)
        tag("delete-confirm").performClick()
        assertEquals(1, calls.deleted)
    }

    @Test fun deleteContact_canBeCancelled() {
        show()
        tag("menu").performClick()
        text("Kontakt löschen").performClick()
        tag("delete-cancel").performClick()
        assertEquals(0, calls.deleted)
        tag("delete-confirm").assertDoesNotExist()
    }
}
