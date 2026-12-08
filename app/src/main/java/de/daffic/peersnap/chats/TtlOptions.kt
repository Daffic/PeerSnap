package de.daffic.peersnap.chats

/** Auswahl und Beschriftung der Nachrichten-Lebensdauer pro Chat. */
object TtlOptions {
    private const val MIN = 60_000L
    private const val HOUR = 60 * MIN
    private const val DAY = 24 * HOUR

    /** Aufsteigend. Der globale Standard (24 h) ist enthalten. */
    val all: List<Long> = listOf(HOUR, 6 * HOUR, DAY, 3 * DAY, 7 * DAY)

    /** "1 Stunde", "24 Stunden", "7 Tage"; für ungewöhnliche Werte "n min" / "n h" / "n d". */
    fun label(millis: Long): String = when {
        millis <= 0 -> "–"
        millis == HOUR -> "1 Stunde"
        millis in all && millis % DAY == 0L -> "${millis / DAY} ${if (millis == DAY) "Tag" else "Tage"}".let { if (millis == DAY) "24 Stunden" else it }
        millis in all -> "${millis / HOUR} Stunden"
        millis % DAY == 0L -> "${millis / DAY} d"
        millis % HOUR == 0L -> "${millis / HOUR} h"
        else -> "${millis / MIN} min"
    }

    /** Zeile im Chat-Menü: "Timer: 24 Stunden" (null = globaler Standard, wird mit [default] aufgelöst). */
    fun menuLabel(ttl: Long?, default: Long): String = "Timer: ${label(ttl ?: default)}"
}
