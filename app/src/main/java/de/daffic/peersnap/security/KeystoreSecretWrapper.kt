package de.daffic.peersnap.security

import android.app.KeyguardManager
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.UserNotAuthenticatedException
import java.security.KeyStore
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Schlüssel nur nutzbar, wenn sich der Nutzer in den letzten [validitySeconds] per Biometrie oder Geräte-PIN entsperrt hat. */
class UserAuth(val context: Context, val validitySeconds: Int = 30)

/**
 * AES-256-GCM mit nicht exportierbarem Schlüssel im Android Keystore. Blob = IV (12 Byte) + Ciphertext/Tag.
 * Mit [userAuth] ist der Schlüssel an die Nutzer-Authentifizierung gebunden.
 */
class KeystoreSecretWrapper(
    private val alias: String,
    private val userAuth: UserAuth? = null,
) : SecretWrapper {

    override fun wrap(plain: ByteArray): ByteArray = mapAuthErrors {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        cipher.iv + cipher.doFinal(plain)
    }

    override fun unwrap(blob: ByteArray): ByteArray {
        if (blob.size < IV_SIZE + TAG_BITS / 8) throw AEADBadTagException("Blob zu kurz")
        return mapAuthErrors {
            val cipher = Cipher.getInstance(TRANSFORMATION).apply {
                init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, blob, 0, IV_SIZE))
            }
            cipher.doFinal(blob, IV_SIZE, blob.size - IV_SIZE)
        }
    }

    private fun <T> mapAuthErrors(block: () -> T): T = try {
        block()
    } catch (e: UserNotAuthenticatedException) {
        throw AuthRequiredException(e)
    } catch (e: KeyPermanentlyInvalidatedException) {
        throw KeyInvalidatedException(e)
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        if (userAuth != null && !isDeviceSecure(userAuth.context)) throw DeviceNotSecureException()
        val builder = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
        if (userAuth != null) {
            builder.setUserAuthenticationRequired(true)
                .setUserAuthenticationParameters(
                    userAuth.validitySeconds,
                    KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
                )
                // Neuer Fingerabdruck darf die Daten nicht unlesbar machen.
                .setInvalidatedByBiometricEnrollment(false)
        }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
            .apply { init(builder.build()) }
            .generateKey()
    }

    private fun isDeviceSecure(context: Context) =
        context.getSystemService(KeyguardManager::class.java).isDeviceSecure

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
        const val TAG_BITS = 128
    }
}
