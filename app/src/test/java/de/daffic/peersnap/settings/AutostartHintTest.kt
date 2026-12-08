package de.daffic.peersnap.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutostartHintTest {
    @Test fun restrictiveManufacturers_getHint_caseInsensitive() {
        for (m in listOf("Xiaomi", "xiaomi", "POCO", "Redmi", "HUAWEI", "HONOR", "OPPO", "realme", "vivo")) {
            assertTrue(m, AutostartHint.applies(m, dismissed = false))
        }
    }

    @Test fun otherManufacturers_getNoHint() {
        for (m in listOf("Google", "samsung", "motorola", "", "Xiaomi Inc. Ltd")) {
            assertFalse(m, AutostartHint.applies(m, dismissed = false))
        }
    }

    @Test fun dismissedHint_isNeverShown() {
        assertFalse(AutostartHint.applies("Xiaomi", dismissed = true))
    }

    @Test fun surroundingWhitespace_isIgnored() {
        assertTrue(AutostartHint.applies("  Xiaomi ", dismissed = false))
    }
}
