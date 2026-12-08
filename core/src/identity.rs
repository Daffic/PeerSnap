//! Identität: Ed25519-Schlüssel aus dem 32-Byte-Secret, das Kotlin aus dem Keystore liefert.

use crate::error::CoreError;
use iroh::{PublicKey, SecretKey};

pub(crate) fn secret_key(secret: &[u8]) -> Result<SecretKey, CoreError> {
    let bytes: [u8; 32] = secret.try_into().map_err(|_| CoreError::InvalidSecret)?;
    Ok(SecretKey::from_bytes(&bytes))
}

/// Public Key als 64 Zeichen Hex (Kontakt-ID, wird per NFC/QR ausgetauscht).
pub fn public_key_from_secret(secret: &[u8]) -> Result<String, CoreError> {
    Ok(secret_key(secret)?.public().to_string())
}

pub(crate) fn parse_public_key(s: &str) -> Result<PublicKey, CoreError> {
    s.parse().map_err(|_| CoreError::InvalidPublicKey)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn same_secret_gives_same_public_key() {
        assert_eq!(
            public_key_from_secret(&[7u8; 32]).unwrap(),
            public_key_from_secret(&[7u8; 32]).unwrap()
        );
    }

    #[test]
    fn different_secrets_give_different_keys() {
        assert_ne!(
            public_key_from_secret(&[1u8; 32]).unwrap(),
            public_key_from_secret(&[2u8; 32]).unwrap()
        );
    }

    #[test]
    fn wrong_secret_length_is_rejected() {
        for len in [0usize, 1, 31, 33, 64] {
            let r = public_key_from_secret(&vec![1u8; len]);
            assert!(matches!(r, Err(CoreError::InvalidSecret)), "len {len}");
        }
    }

    #[test]
    fn public_key_is_64_lowercase_hex() {
        let pk = public_key_from_secret(&[9u8; 32]).unwrap();
        assert_eq!(pk.len(), 64);
        assert!(pk
            .chars()
            .all(|c| c.is_ascii_hexdigit() && !c.is_ascii_uppercase()));
    }

    #[test]
    fn public_key_roundtrips_through_parse() {
        let pk = public_key_from_secret(&[3u8; 32]).unwrap();
        assert_eq!(parse_public_key(&pk).unwrap().to_string(), pk);
    }

    #[test]
    fn garbage_public_key_is_rejected() {
        for bad in ["", "zzzz", "abcd", &"g".repeat(64), &"a".repeat(63)] {
            assert!(
                matches!(parse_public_key(bad), Err(CoreError::InvalidPublicKey)),
                "{bad}"
            );
        }
    }
}
