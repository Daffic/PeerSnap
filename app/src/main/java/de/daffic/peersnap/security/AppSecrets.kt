package de.daffic.peersnap.security

/** Die beim Start geladenen Geheimnisse. Bleiben im Speicher, solange der Prozess läuft (Modell A). */
class AppSecrets(val dbPassphrase: ByteArray, val identitySecret: ByteArray) {
    companion object {
        const val SECRET_SIZE = 32

        /** Wirft [AuthRequiredException] & Co. unverändert; die UI zeigt den Prompt und ruft erneut auf. */
        fun load(store: SecretStore) = AppSecrets(
            dbPassphrase = store.getOrCreate("db", SECRET_SIZE),
            identitySecret = store.getOrCreate("identity", SECRET_SIZE),
        )
    }
}
