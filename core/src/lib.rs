// Proc-Macro-Variante von UniFFI: Annotationen statt separater .udl-Datei.
uniffi::setup_scaffolding!();

mod envelope;
mod error;
mod identity;
mod node;
mod proto;

pub use envelope::{decode_envelope, encode_envelope, Envelope, EnvelopeBody, ReceiptKind};
pub use error::CoreError;
pub use identity::public_key_from_secret;
pub use node::{
    start_node, start_node_with, start_node_with_timeouts, MessageListener, NetworkMode, Node,
    NodeOptions,
};

/// Kotlin-Variante mit `ByteArray` (ein `&[u8]` würde in Kotlin einen direkten `ByteBuffer` verlangen).
#[uniffi::export(name = "public_key_from_secret")]
pub fn public_key_from_secret_ffi(secret: Vec<u8>) -> Result<String, CoreError> {
    identity::public_key_from_secret(&secret)
}

/// Roundtrip-Test: Rust -> Kotlin.
#[uniffi::export]
pub fn hello(name: String) -> String {
    format!("Hallo {name}, hier spricht Rust!")
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn hello_greets() {
        assert_eq!(hello("Lena".into()), "Hallo Lena, hier spricht Rust!");
    }
}
