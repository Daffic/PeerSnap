// Proc-Macro-Variante von UniFFI: Annotationen statt separater .udl-Datei.
uniffi::setup_scaffolding!();

mod error;
mod identity;
mod proto;

pub use error::CoreError;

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
