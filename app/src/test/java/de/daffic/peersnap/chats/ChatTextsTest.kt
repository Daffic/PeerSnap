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
}
