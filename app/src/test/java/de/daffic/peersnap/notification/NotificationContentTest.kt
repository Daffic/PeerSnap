package de.daffic.peersnap.notification

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class NotificationContentTest {
    @Test fun hiddenSender_showsGenericText_withoutAlias() {
        val n = NotificationContent.forNewMessage(showSender = false, alias = "Alice")
        assertEquals("PeerSnap", n.title)
        assertEquals("Neue Nachricht", n.text)
        assertFalse("Alice" in n.title + n.text)
    }

    @Test fun shownSender_putsAliasInTitle() {
        val n = NotificationContent.forNewMessage(showSender = true, alias = "Alice")
        assertEquals("Alice", n.title)
        assertEquals("Neue Nachricht", n.text)
    }

    @Test fun lockScreenVersion_isGeneric() {
        val n = NotificationContent.publicVersion()
        assertEquals(NotificationText("PeerSnap", "Neue Nachricht"), n)
    }

    @Test fun hiddenSender_usesOneSharedId_soCountDoesNotLeak() {
        assertEquals(
            NotificationContent.notificationId(false, contactId = 1),
            NotificationContent.notificationId(false, contactId = 2),
        )
    }

    @Test fun shownSender_usesOneIdPerContact() {
        assertNotEquals(
            NotificationContent.notificationId(true, contactId = 1),
            NotificationContent.notificationId(true, contactId = 2),
        )
        assertEquals(
            NotificationContent.notificationId(true, contactId = 1),
            NotificationContent.notificationId(true, contactId = 1),
        )
    }

    @Test fun unlockPrompt_isGeneric_andHasOwnId() {
        assertEquals(NotificationText("PeerSnap entsperren", "Tippen, um Nachrichten zu empfangen"), NotificationContent.unlockPrompt())
        assertNotEquals(NotificationContent.SERVICE_NOTIFICATION_ID, NotificationContent.UNLOCK_NOTIFICATION_ID)
        val ids = listOf(false, true).flatMap { s -> listOf(0L, 1L, 1000L).map { NotificationContent.notificationId(s, it) } }
        assertFalse(NotificationContent.UNLOCK_NOTIFICATION_ID in ids)
    }

    @Test fun ids_neverCollideWithServiceNotification() {
        val ids = listOf(false, true).flatMap { s -> listOf(0L, 1L, 2L, 1000L, Int.MAX_VALUE.toLong() * 2).map { NotificationContent.notificationId(s, it) } }
        assertFalse(NotificationContent.SERVICE_NOTIFICATION_ID in ids)
    }
}
