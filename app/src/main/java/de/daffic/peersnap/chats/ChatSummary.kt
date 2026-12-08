package de.daffic.peersnap.chats

import de.daffic.peersnap.data.Contact
import de.daffic.peersnap.data.Direction
import de.daffic.peersnap.data.Message
import de.daffic.peersnap.data.MessagePolicy
import de.daffic.peersnap.data.MessageStatus
import de.daffic.peersnap.data.MessageType
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

enum class OutState { WAITING, DELIVERED, OPENED }

/** Was die Chatliste unter dem Namen zeigt. Enthält keine UI-Texte. */
sealed interface Preview {
    data object Empty : Preview

    /** [text] nur für bereits geöffneten Text; ungeöffneter Text wird nicht verraten (Öffnen startet den Timer). */
    data class Incoming(val type: MessageType, val opened: Boolean, val text: String?) : Preview
    data class Outgoing(val type: MessageType, val state: OutState) : Preview
}

data class ChatSummary(val contact: Contact, val preview: Preview, val lastAt: Long?, val unread: Int)

sealed interface TimeBucket {
    data class Today(val time: LocalTime) : TimeBucket
    data object Yesterday : TimeBucket
    data class ThisWeek(val day: DayOfWeek) : TimeBucket
    data class Older(val date: LocalDate) : TimeBucket
}

object ChatSummaries {
    /**
     * Eine Zeile pro Kontakt. Abgelaufene Nachrichten zählen nicht. Sortierung: letzte Aktivität zuerst,
     * Kontakte ohne Nachrichten danach nach Alias.
     */
    fun build(contacts: List<Contact>, messages: List<Message>, now: Long): List<ChatSummary> {
        val byContact = messages.filterNot { MessagePolicy.isExpired(it, now) }.groupBy { it.contactId }
        return contacts
            .map { contact ->
                val own = byContact[contact.id].orEmpty()
                val last = own.maxWithOrNull(compareBy<Message>({ it.createdAt }, { it.id }))
                ChatSummary(
                    contact = contact,
                    preview = last?.let(::previewOf) ?: Preview.Empty,
                    lastAt = last?.createdAt,
                    unread = own.count { it.direction == Direction.INCOMING && it.openedAt == null },
                )
            }
            .sortedWith(
                compareByDescending<ChatSummary> { it.lastAt ?: Long.MIN_VALUE }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.contact.alias },
            )
    }

    private fun previewOf(m: Message): Preview =
        if (m.direction == Direction.INCOMING) {
            val opened = m.openedAt != null
            Preview.Incoming(m.type, opened, if (opened && m.type == MessageType.TEXT) m.content else null)
        } else {
            Preview.Outgoing(
                m.type,
                when {
                    m.openedAt != null -> OutState.OPENED
                    m.status == MessageStatus.DELIVERED -> OutState.DELIVERED
                    else -> OutState.WAITING
                },
            )
        }

    /** Gruppiert einen Zeitpunkt für die Anzeige in der Liste (heute, gestern, diese Woche, älter). */
    fun bucket(at: Long, now: Long, zone: ZoneId): TimeBucket {
        val date = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return when (val days = ChronoUnit.DAYS.between(date, today)) {
            in Long.MIN_VALUE..0L -> TimeBucket.Today(Instant.ofEpochMilli(at).atZone(zone).toLocalTime().truncatedTo(ChronoUnit.MINUTES))
            1L -> TimeBucket.Yesterday
            in 2L..6L -> TimeBucket.ThisWeek(date.dayOfWeek)
            else -> TimeBucket.Older(date)
        }
    }
}
