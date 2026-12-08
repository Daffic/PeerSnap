package de.daffic.peersnap.security

import android.app.KeyguardManager
import android.content.Context
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.security.KeyStore
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory

/**
 * Brauchen ein Gerät MIT Displaysperre (secure-Tests) bzw. OHNE (notSecure-Test);
 * die jeweils nicht passenden werden übersprungen. Auf dem Emulator: `adb shell locksettings set-pin 1234`.
 */
class KeystoreAuthWrapperTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val alias = "peersnap-test-auth"
    private val secret = ByteArray(32) { it.toByte() }
    private val secure get() = context.getSystemService(KeyguardManager::class.java).isDeviceSecure

    private fun wrapper(validitySeconds: Int = 30) =
        KeystoreSecretWrapper(alias, UserAuth(context, validitySeconds))

    /** Fenster von 1 s abwarten, damit eine kurz zuvor erfolgte Entsperrung das Ergebnis nicht verfälscht. */
    private fun shortWrapperAfterAuthWindow(): KeystoreSecretWrapper =
        wrapper(validitySeconds = 1).also { Thread.sleep(2000) }

    @After fun cleanUp() {
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias)
    }

    @Test fun notSecureDevice_throwsDeviceNotSecure() {
        assumeFalse("Gerät hat Displaysperre", secure)
        assertThrows(DeviceNotSecureException::class.java) { wrapper().wrap(secret) }
    }

    @Test fun secureDevice_wrapWithoutRecentAuth_throwsAuthRequired() {
        assumeTrue("Gerät hat keine Displaysperre", secure)
        assertThrows(AuthRequiredException::class.java) { shortWrapperAfterAuthWindow().wrap(secret) }
    }

    @Test fun secureDevice_keyHasExpectedAuthProperties() {
        assumeTrue("Gerät hat keine Displaysperre", secure)
        runCatching { wrapper().wrap(secret) }
        val key = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getKey(alias, null) as SecretKey
        val info = SecretKeyFactory.getInstance(key.algorithm, "AndroidKeyStore")
            .getKeySpec(key, KeyInfo::class.java) as KeyInfo
        assertTrue(info.isUserAuthenticationRequired)
        assertFalse(info.isInvalidatedByBiometricEnrollment)
        assertEquals(30, info.userAuthenticationValidityDurationSeconds)
        val expected = KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL
        assertEquals(expected, info.userAuthenticationType)
    }

    @Test fun secureDevice_unwrapWithoutRecentAuth_throwsAuthRequired() {
        assumeTrue("Gerät hat keine Displaysperre", secure)
        // Schlüssel muss vorher existieren, sonst wird er erst beim unwrap erzeugt
        val w = shortWrapperAfterAuthWindow()
        assertThrows(AuthRequiredException::class.java) { w.unwrap(ByteArray(64)) }
    }

    /**
     * Positivfall. Nur aussagekräftig direkt nach einer Entsperrung (Fenster 30 s), sonst übersprungen:
     * `adb shell input keyevent 26; sleep 1; adb shell input keyevent 82; adb shell input text 1234; adb shell input keyevent 66`
     */
    @Test fun secureDevice_rightAfterUnlock_roundtripWorks() {
        assumeTrue("Gerät hat keine Displaysperre", secure)
        val w = wrapper()
        val blob = try {
            w.wrap(secret)
        } catch (e: AuthRequiredException) {
            assumeTrue("Keine frische Entsperrung", false); return
        }
        assertEquals(secret.toList(), w.unwrap(blob).toList())
    }
}
