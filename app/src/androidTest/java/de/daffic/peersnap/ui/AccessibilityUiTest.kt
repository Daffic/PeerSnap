package de.daffic.peersnap.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import de.daffic.peersnap.chats.BubbleModel
import de.daffic.peersnap.data.MessageType
import de.daffic.peersnap.ui.chats.ChatScreen
import de.daffic.peersnap.ui.theme.PeerSnapTheme
import de.daffic.peersnap.ui.viewer.VideoControls
import de.daffic.peersnap.ui.viewer.ViewerChrome
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AccessibilityUiTest {
    @get:Rule val rule = createComposeRule()
    private fun node(t: String) = rule.onNodeWithTag(t, useUnmergedTree = true)
    private fun assertTouchTarget(tag: String) {
        val size = node(tag).fetchSemanticsNode().size
        val min = with(rule.density) { 48.dp.roundToPx() }
        assertTrue("$tag ${size.width}x${size.height} < 48dp", size.width >= min && size.height >= min)
    }

    @Test fun bubbles_readDirectionAndStatus() {
        val bubbles = listOf(
            BubbleModel(1, true, MessageType.TEXT, "Hallo", null, null, "Zugestellt"),
            BubbleModel(2, false, MessageType.TEXT, "Hi", null, null, null),
        )
        rule.setContent { PeerSnapTheme { ChatScreen("Alice", "k1", bubbles, false, {}, {}, {}, {}, {}, {}) } }
        node("bubble-1").assertContentDescriptionEquals("Du: Hallo, Zugestellt")
        node("bubble-2").assertContentDescriptionEquals("Alice: Hi")
    }

    @Test fun viewerButtons_haveMinimumTouchTarget() {
        rule.setContent {
            PeerSnapTheme { Box(Modifier.fillMaxSize()) { ViewerChrome("Info", {}); VideoControls(true, false, 0, 1000, {}, {}) } }
        }
        assertTouchTarget("viewer-close")
        assertTouchTarget("play-toggle")
    }

    @Test fun captureButtons_haveMinimumTouchTarget() {
        rule.setContent {
            PeerSnapTheme { CaptureControls(CaptureMode.PHOTO, false, 0, null, {}, {}, {}, {}) }
        }
        assertTouchTarget("cap-close")
        assertTouchTarget("cap-flip")
        assertTouchTarget("cap-shutter")
    }
}
