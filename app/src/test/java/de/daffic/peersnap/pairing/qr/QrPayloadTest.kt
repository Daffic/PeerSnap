package de.daffic.peersnap.pairing.qr

import de.daffic.peersnap.data.Contact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QrPayloadTest {
    private val key = "ab12".repeat(16)
    private val other = "cd34".repeat(16)

    private fun contact(k: String, alias: String) = Contact(id = 1, publicKey = k, alias = alias, pairedAt = 0, verified = true)

    @Test fun encode_addsPrefix_andLowercases() {
        assertEquals("peersnap:$key", QrPayload.encode(key))
        assertEquals("peersnap:$key", QrPayload.encode(key.uppercase()))
    }

    @Test fun decode_roundtrip() = assertEquals(key, QrPayload.decode(QrPayload.encode(key)))

    @Test fun decode_trimsWhitespace_andNormalizesCase() {
        assertEquals(key, QrPayload.decode("  peersnap:${key.uppercase()}\n"))
    }

    @Test fun decode_acceptsBareKey_lenient() = assertEquals(key, QrPayload.decode(key))

    @Test fun decode_rejectsGarbage() {
        assertNull(QrPayload.decode(null))
        assertNull(QrPayload.decode(""))
        assertNull(QrPayload.decode("   "))
        assertNull(QrPayload.decode("https://example.com/$key"))
        assertNull(QrPayload.decode("peersnap:"))
        assertNull(QrPayload.decode("peersnap:${key.dropLast(1)}"))     // 63 Zeichen
        assertNull(QrPayload.decode("peersnap:${key}0"))                // 65 Zeichen
        assertNull(QrPayload.decode("peersnap:${"g".repeat(64)}"))      // kein Hex
        assertNull(QrPayload.decode("PEERSNAP2:$key"))
        assertNull(QrPayload.decode("peersnap:$key peersnap:$other"))   // zwei Codes in einem
    }

    @Test fun decode_prefixIsCaseInsensitive() = assertEquals(key, QrPayload.decode("PeerSnap:$key"))

    @Test fun classify_valid() = assertEquals(QrScanResult.Valid(other), QrScanResult.classify("peersnap:$other", key, emptyList()))

    @Test fun classify_invalid() = assertEquals(QrScanResult.Invalid, QrScanResult.classify("hallo", key, emptyList()))

    @Test fun classify_ownKey() = assertEquals(QrScanResult.Own, QrScanResult.classify("peersnap:${key.uppercase()}", key, emptyList()))

    @Test fun classify_existingContact_reportsAlias() {
        assertEquals(QrScanResult.Existing("Bob"), QrScanResult.classify("peersnap:$other", key, listOf(contact(other, "Bob"))))
    }

    @Test fun classify_ownKeyWins_overExisting() {
        assertEquals(QrScanResult.Own, QrScanResult.classify(key, key, listOf(contact(key, "Ich"))))
    }

    @Test fun classify_null_isInvalid() = assertEquals(QrScanResult.Invalid, QrScanResult.classify(null, key, emptyList()))
}
