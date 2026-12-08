package de.daffic.peersnap.ui.chats

import androidx.compose.ui.text.LinkAnnotation
import org.junit.Assert.assertEquals
import org.junit.Test

class LinkifyTest {
    private fun links(text: String) = linkify(text).getLinkAnnotations(0, text.length)

    @Test fun textIsUnchanged() {
        val text = "Schau www.example.com und https://a.de/x."
        assertEquals(text, linkify(text).text)
    }

    @Test fun linksBecomeUrlAnnotations_withRanges() {
        val text = "Schau www.example.com und https://a.de/x."
        val found = links(text)
        assertEquals(2, found.size)
        assertEquals("https://www.example.com", (found[0].item as LinkAnnotation.Url).url)
        assertEquals("www.example.com", text.substring(found[0].start, found[0].end))
        assertEquals("https://a.de/x", (found[1].item as LinkAnnotation.Url).url)
        assertEquals("https://a.de/x", text.substring(found[1].start, found[1].end))
    }

    @Test fun plainText_hasNoAnnotations() = assertEquals(0, links("Hallo").size)
}
