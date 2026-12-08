package de.daffic.peersnap.chats

import de.daffic.peersnap.data.MessageType
import java.time.DayOfWeek

/** Anzeigetexte der Chatliste (vorerst nur Deutsch). */
object ChatTexts {
    fun preview(p: Preview): String = when (p) {
        Preview.Empty -> "Tippe zum Chatten"
        is Preview.Incoming ->
            if (!p.opened) {
                when (p.type) {
                    MessageType.TEXT -> "Neue Nachricht"
                    MessageType.IMAGE -> "Neues Foto"
                    MessageType.VIDEO -> "Neues Video"
                }
            } else {
                p.text ?: "${noun(p.type)} geöffnet"
            }
        is Preview.Outgoing -> "${noun(p.type)} · " + when (p.state) {
            OutState.WAITING -> "Wartet"
            OutState.DELIVERED -> "Zugestellt"
            OutState.OPENED -> "Geöffnet"
        }
    }

    fun time(b: TimeBucket): String = when (b) {
        is TimeBucket.Today -> "%02d:%02d".format(b.time.hour, b.time.minute)
        TimeBucket.Yesterday -> "Gestern"
        is TimeBucket.ThisWeek -> when (b.day) {
            DayOfWeek.MONDAY -> "Mo"
            DayOfWeek.TUESDAY -> "Di"
            DayOfWeek.WEDNESDAY -> "Mi"
            DayOfWeek.THURSDAY -> "Do"
            DayOfWeek.FRIDAY -> "Fr"
            DayOfWeek.SATURDAY -> "Sa"
            DayOfWeek.SUNDAY -> "So"
        }
        is TimeBucket.Older -> "%02d.%02d.%02d".format(b.date.dayOfMonth, b.date.monthValue, b.date.year % 100)
    }

    private fun noun(t: MessageType) = when (t) {
        MessageType.TEXT -> "Nachricht"
        MessageType.IMAGE -> "Foto"
        MessageType.VIDEO -> "Video"
    }
}
