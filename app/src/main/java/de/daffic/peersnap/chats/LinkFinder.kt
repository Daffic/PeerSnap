package de.daffic.peersnap.chats

/** Ein Link im Text: Zeichenbereich [start, end) und die zu öffnende Adresse. */
data class LinkSpan(val start: Int, val end: Int, val url: String)

/** Findet anklickbare Links in Nachrichtentext. Nur http und https; "www." wird zu https ergänzt. */
object LinkFinder {
    private val candidate = Regex("""(?<!\w)(?:https?://|www\.)[^\s<>]+""", RegexOption.IGNORE_CASE)
    private val trailing = charArrayOf('.', ',', ';', ':', '!', '?', ')', ']', '}', '"', '\'')
    private val host = Regex("""^[\p{L}\p{N}][\p{L}\p{N}.-]*""")

    fun find(text: String): List<LinkSpan> = candidate.findAll(text).mapNotNull { m ->
        val raw = m.value.trimEnd(*trailing)
        val hasScheme = raw.startsWith("http", ignoreCase = true)
        val rest = if (hasScheme) raw.substringAfter("://") else raw
        val hostPart = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        val valid = host.containsMatchIn(hostPart) && (hasScheme || hostPart.removePrefix("www.").isNotEmpty() && hostPart.length > 4)
        if (!valid) null else LinkSpan(m.range.first, m.range.first + raw.length, if (hasScheme) raw else "https://$raw")
    }.toList()
}
