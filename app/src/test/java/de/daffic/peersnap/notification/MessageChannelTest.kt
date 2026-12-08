package de.daffic.peersnap.notification

import android.app.Notification
import android.app.NotificationManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageChannelTest {
    @Test fun importance_isHigh_soTheMessagePopsUp() = assertEquals(NotificationManager.IMPORTANCE_HIGH, MessageChannel.IMPORTANCE)

    @Test fun newChannelId_differsFromAllLegacyOnes() {
        assertFalse(MessageChannel.ID in MessageChannel.LEGACY_IDS)
        assertTrue("messages" in MessageChannel.LEGACY_IDS)
    }

    @Test fun categoryIsMessage() = assertEquals(Notification.CATEGORY_MESSAGE, MessageChannel.CATEGORY)

    @Test fun nameIsNotBlank() = assertTrue(MessageChannel.NAME.isNotBlank())
}
