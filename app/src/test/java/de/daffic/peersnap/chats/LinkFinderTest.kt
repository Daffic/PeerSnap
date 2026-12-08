package de.daffic.peersnap.chats

import org.junit.Assert.assertEquals
import org.junit.Test

class LinkFinderTest {
    private fun urls(text: String) = LinkFinder.find(text).map { it.url }

    @Test fun noLinks() = assertEquals(emptyList<LinkSpan>(), LinkFinder.find("Hallo Welt, wie geht es?"))

    @Test fun httpsLink_withRange() {
        val text = "Schau https://example.com/a?b=1 an"
        val span = LinkFinder.find(text).single()
        assertEquals("https://example.com/a?b=1", span.url)
        assertEquals("https://example.com/a?b=1", text.substring(span.start, span.end))
    }

    @Test fun httpLink() = assertEquals(listOf("http://example.org"), urls("http://example.org"))

    @Test fun wwwLink_getsHttps_butKeepsDisplayRange() {
        val text = "siehe www.example.com ok"
        val span = LinkFinder.find(text).single()
        assertEquals("https://www.example.com", span.url)
        assertEquals("www.example.com", text.substring(span.start, span.end))
    }

    @Test fun trailingPunctuation_isNotPartOfLink() {
        assertEquals(listOf("https://example.com"), urls("Besuch https://example.com."))
        assertEquals(listOf("https://example.com/x"), urls("(siehe https://example.com/x)"))
        assertEquals(listOf("https://example.com"), urls("Was ist https://example.com?!"))
        assertEquals(listOf("https://example.com"), urls("\"https://example.com\""))
    }

    @Test fun multipleLinks_inOrder() {
        assertEquals(listOf("https://a.de", "https://b.de/x"), urls("https://a.de und https://b.de/x"))
    }

    @Test fun linkOnMultipleLines() {
        assertEquals(listOf("https://a.de", "https://b.de"), urls("https://a.de\nhttps://b.de"))
    }

    @Test fun otherSchemes_areIgnored() {
        assertEquals(emptyList<String>(), urls("javascript:alert(1) und file:///etc/passwd und intent://x und tel:123"))
    }

    @Test fun schemeIsCaseInsensitive() = assertEquals(listOf("HTTPS://Example.com"), urls("HTTPS://Example.com"))

    @Test fun schemeWithoutHost_isNotALink() {
        assertEquals(emptyList<String>(), urls("https:// und http://."))
    }

    @Test fun wwwInsideWord_isNotALink() = assertEquals(emptyList<String>(), urls("awww.example.com"))

    @Test fun plainDomainWithoutScheme_isNotALink() = assertEquals(emptyList<String>(), urls("example.com"))

    @Test fun emptyText() = assertEquals(emptyList<LinkSpan>(), LinkFinder.find(""))
}
