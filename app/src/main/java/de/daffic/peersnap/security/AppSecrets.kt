package de.daffic.peersnap.security

/** Die beim Start geladenen Geheimnisse. Bleiben im Speicher, solange der Prozess läuft (Modell A). */
class AppSecrets(val dbPassphrase: ByteArray, val identitySecret: ByteArray) {
    /** Überschreibt die Geheimnisse im Speicher (beim Sperren). */
    fun wipe() {
        dbPassphrase.fill(0)
        identitySecret.fill(0)
    }

    companion object {
        const val SECRET_SIZE = 32

        /** Wirft [AuthRequiredException] & Co. unverändert; die UI zeigt den Prompt und ruft erneut auf. */
        fun load(store: SecretStore) = AppSecrets(
            dbPassphrase = store.getOrCreate("db", SECRET_SIZE),
            identitySecret = store.getOrCreate("identity", SECRET_SIZE),
        )
    }
}
