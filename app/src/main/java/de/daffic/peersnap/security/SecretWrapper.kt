package de.daffic.peersnap.security

/** Verschlüsselt/entschlüsselt kleine Geheimnisse; Implementierung: Android Keystore. */
interface SecretWrapper {
    fun wrap(plain: ByteArray): ByteArray

    /** Wirft bei manipulierten oder fremden Daten eine Exception. */
    fun unwrap(blob: ByteArray): ByteArray
}

/** Gespeichertes Geheimnis ist nicht lesbar. Bewusst kein stilles Neuerzeugen (Datenverlust). */
class SecretCorruptedException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Zugriff erfordert eine Nutzer-Authentifizierung (Biometrie/PIN). Die UI zeigt den Prompt und wiederholt. */
class AuthRequiredException(cause: Throwable? = null) : Exception("User authentication required", cause)

/** Der Schlüssel wurde dauerhaft ungültig (z. B. Displaysperre entfernt). Daten unwiederbringlich; UI bietet Reset an. */
class KeyInvalidatedException(cause: Throwable? = null) : Exception("Keystore key permanently invalidated", cause)

/** Auth-gebundene Schlüssel brauchen eine eingerichtete Displaysperre (PIN/Muster/Passwort). */
class DeviceNotSecureException : Exception("Device has no secure lock screen")
