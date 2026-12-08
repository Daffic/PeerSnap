// Proc-Macro-Variante von UniFFI: Annotationen statt separater .udl-Datei.
uniffi::setup_scaffolding!();

mod error;
mod identity;
mod node;
mod proto;

pub use error::CoreError;
pub use identity::public_key_from_secret;
pub use node::{start_node, start_node_with, MessageListener, NetworkMode, Node, NodeOptions};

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
