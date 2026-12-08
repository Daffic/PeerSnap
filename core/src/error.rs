/// Fehler, die über die UniFFI-Grenze nach Kotlin gehen.
#[derive(Debug, thiserror::Error, uniffi::Error)]
pub enum CoreError {
    #[error("ungültiges Identity-Secret (erwartet 32 Bytes)")]
    InvalidSecret,
    #[error("ungültiger Public Key")]
    InvalidPublicKey,
    #[error("ungültige Adresse: {0}")]
    InvalidAddress(String),
    #[error("Nachricht zu groß (max {max} Bytes)")]
    TooLarge { max: u64 },
    #[error("Absender/Empfänger ist kein gekoppelter Kontakt")]
    NotAContact,
    #[error("Kontakt nicht erreichbar")]
    Offline,
    #[error("Kontakt hat die Nachricht abgelehnt")]
    Rejected,
    #[error("ungültiges Nachrichtenformat: {0}")]
    InvalidEnvelope(String),
    #[error("Protokollfehler: {0}")]
    Protocol(String),
    #[error("Node ist beendet")]
    Closed,
    #[error("interner Fehler: {0}")]
    Internal(String),
}
