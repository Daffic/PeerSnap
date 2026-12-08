package de.daffic.peersnap.chats

import de.daffic.peersnap.data.MessageType
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatTextsTest {
    @Test fun empty() = assertEquals("Tippe zum Chatten", ChatTexts.preview(Preview.Empty))

    @Test fun unopenedIncoming() {
        assertEquals("Neue Nachricht", ChatTexts.preview(Preview.Incoming(MessageType.TEXT, false, null)))
        assertEquals("Neues Foto", ChatTexts.preview(Preview.Incoming(MessageType.IMAGE, false, null)))
        assertEquals("Neues Video", ChatTexts.preview(Preview.Incoming(MessageType.VIDEO, false, null)))
    }

    @Test fun openedIncoming() {
        assertEquals("Hallo!", ChatTexts.preview(Preview.Incoming(MessageType.TEXT, true, "Hallo!")))
        assertEquals("Foto geöffnet", ChatTexts.preview(Preview.Incoming(MessageType.IMAGE, true, null)))
        assertEquals("Video geöffnet", ChatTexts.preview(Preview.Incoming(MessageType.VIDEO, true, null)))
    }

    @Test fun openedTextWithoutTextFallsBackToGenericLabel() {
        assertEquals("Nachricht geöffnet", ChatTexts.preview(Preview.Incoming(MessageType.TEXT, true, null)))
    }

    @Test fun outgoing() {
        assertEquals("Nachricht · Wartet", ChatTexts.preview(Preview.Outgoing(MessageType.TEXT, OutState.WAITING)))
        assertEquals("Foto · Zugestellt", ChatTexts.preview(Preview.Outgoing(MessageType.IMAGE, OutState.DELIVERED)))
        assertEquals("Video · Geöffnet", ChatTexts.preview(Preview.Outgoing(MessageType.VIDEO, OutState.OPENED)))
    }

    @Test fun time_today_isPaddedClockTime() {
        assertEquals("09:05", ChatTexts.time(TimeBucket.Today(LocalTime.of(9, 5))))
        assertEquals("00:00", ChatTexts.time(TimeBucket.Today(LocalTime.of(0, 0))))
        assertEquals("23:59", ChatTexts.time(TimeBucket.Today(LocalTime.of(23, 59))))
    }

    @Test fun time_yesterday() = assertEquals("Gestern", ChatTexts.time(TimeBucket.Yesterday))

    @Test fun time_weekdays_allSeven() {
        val expected = listOf("Mo", "Di", "Mi", "Do", "Fr", "Sa", "So")
        DayOfWeek.values().forEachIndexed { i, d -> assertEquals(expected[i], ChatTexts.time(TimeBucket.ThisWeek(d))) }
    }

    @Test fun time_olderDate_isGermanShortDate() {
        assertEquals("02.12.26", ChatTexts.time(TimeBucket.Older(LocalDate.of(2026, 12, 2))))
        assertEquals("01.01.25", ChatTexts.time(TimeBucket.Older(LocalDate.of(2025, 1, 1))))
    }

    @Test fun rowDescription_withoutUnread() =
        assertEquals("Bob, Neues Foto, 12:30", ChatTexts.rowDescription("Bob", "Neues Foto", "12:30", 0))

    @Test fun rowDescription_unreadSingularAndPlural() {
        assertEquals("Bob, 1 ungelesene Nachricht, Neue Nachricht, Gestern", ChatTexts.rowDescription("Bob", "Neue Nachricht", "Gestern", 1))
        assertEquals("Bob, 3 ungelesene Nachrichten, Neue Nachricht, Gestern", ChatTexts.rowDescription("Bob", "Neue Nachricht", "Gestern", 3))
    }

    @Test fun rowDescription_withoutTime() =
        assertEquals("Bob, Tippe zum Chatten", ChatTexts.rowDescription("Bob", "Tippe zum Chatten", null, 0))

    private fun bubble(outgoing: Boolean, text: String? = null, label: String? = null, status: String? = null, type: de.daffic.peersnap.data.MessageType = de.daffic.peersnap.data.MessageType.TEXT) =
        BubbleModel(1, outgoing, type, text, label, null, status)

    @Test fun bubbleDescription_outgoingText() =
        assertEquals("Du: Hallo, Zugestellt", ChatTexts.bubbleDescription(bubble(true, text = "Hallo", status = "Zugestellt"), "Bob"))

    @Test fun bubbleDescription_incomingText_usesAlias() =
        assertEquals("Bob: Hallo", ChatTexts.bubbleDescription(bubble(false, text = "Hallo"), "Bob"))

    @Test fun bubbleDescription_media() {
        val t = de.daffic.peersnap.data.MessageType.VIDEO
        assertEquals("Bob: Video · aus Galerie", ChatTexts.bubbleDescription(bubble(false, label = "Video · aus Galerie", type = t), "Bob"))
        assertEquals("Du: Foto, Wartet…", ChatTexts.bubbleDescription(bubble(true, label = "Foto", status = "Wartet…", type = de.daffic.peersnap.data.MessageType.IMAGE), "Bob"))
    }
}
