//! Nachrichtenformat (Protobuf, siehe proto/envelope.proto) und Validierung.

use crate::error::CoreError;
use prost::Message;

mod wire {
    include!(concat!(env!("OUT_DIR"), "/peersnap.v1.rs"));
}

pub const VERSION: u32 = 1;
pub const MESSAGE_ID_LEN: usize = 16;
pub const MAX_TEXT_BYTES: usize = 16 * 1024;
pub const MAX_TTL_MILLIS: u64 = 30 * 24 * 60 * 60 * 1000;

#[derive(Clone, Debug, PartialEq, Eq, uniffi::Record)]
pub struct Envelope {
    /// 16 zufällige Bytes; identifiziert die Nachricht (Entdoppeln, Receipts).
    pub message_id: Vec<u8>,
    pub body: EnvelopeBody,
}

#[derive(Clone, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum EnvelopeBody {
    Text {
        text: String,
        ttl_millis: u64,
    },
    Receipt {
        message_id: Vec<u8>,
        kind: ReceiptKind,
    },
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum ReceiptKind {
    Opened,
}

fn invalid(msg: impl Into<String>) -> CoreError {
    CoreError::InvalidEnvelope(msg.into())
}

fn check_id(id: &[u8], what: &str) -> Result<(), CoreError> {
    if id.len() != MESSAGE_ID_LEN {
        return Err(invalid(format!(
            "{what} hat {} statt {MESSAGE_ID_LEN} Bytes",
            id.len()
        )));
    }
    Ok(())
}

/// Gilt für Senden und Empfangen gleichermaßen.
fn validate(e: &Envelope) -> Result<(), CoreError> {
    check_id(&e.message_id, "message_id")?;
    match &e.body {
        EnvelopeBody::Text { text, ttl_millis } => {
            if text.is_empty() {
                return Err(invalid("leerer Text"));
            }
            if text.len() > MAX_TEXT_BYTES {
                return Err(invalid(format!("Text über {MAX_TEXT_BYTES} Bytes")));
            }
            if *ttl_millis == 0 || *ttl_millis > MAX_TTL_MILLIS {
                return Err(invalid(format!(
                    "ttl muss in 1..={MAX_TTL_MILLIS} ms liegen"
                )));
            }
        }
        EnvelopeBody::Receipt { message_id, .. } => check_id(message_id, "Receipt-message_id")?,
    }
    Ok(())
}

#[uniffi::export]
pub fn encode_envelope(envelope: Envelope) -> Result<Vec<u8>, CoreError> {
    validate(&envelope)?;
    let body = match envelope.body {
        EnvelopeBody::Text { text, ttl_millis } => {
            wire::envelope::Body::Text(wire::Text { text, ttl_millis })
        }
        EnvelopeBody::Receipt { message_id, kind } => {
            let kind = match kind {
                ReceiptKind::Opened => wire::ReceiptKind::Opened,
            };
            wire::envelope::Body::Receipt(wire::Receipt {
                message_id,
                kind: kind as i32,
            })
        }
    };
    let msg = wire::Envelope {
        version: VERSION,
        message_id: envelope.message_id,
        body: Some(body),
    };
    Ok(msg.encode_to_vec())
}

#[uniffi::export]
pub fn decode_envelope(bytes: Vec<u8>) -> Result<Envelope, CoreError> {
    let msg =
        wire::Envelope::decode(bytes.as_slice()).map_err(|e| invalid(format!("Protobuf: {e}")))?;
    if msg.version != VERSION {
        return Err(invalid(format!(
            "nicht unterstützte Version {}",
            msg.version
        )));
    }
    let body = match msg.body.ok_or_else(|| invalid("kein Nachrichtentyp"))? {
        wire::envelope::Body::Text(t) => EnvelopeBody::Text {
            text: t.text,
            ttl_millis: t.ttl_millis,
        },
        wire::envelope::Body::Receipt(r) => {
            let kind = match wire::ReceiptKind::try_from(r.kind) {
                Ok(wire::ReceiptKind::Opened) => ReceiptKind::Opened,
                _ => return Err(invalid(format!("unbekannte Receipt-Art {}", r.kind))),
            };
            EnvelopeBody::Receipt {
                message_id: r.message_id,
                kind,
            }
        }
    };
    let envelope = Envelope {
        message_id: msg.message_id,
        body,
    };
    validate(&envelope)?;
    Ok(envelope)
}

#[cfg(test)]
mod tests {
    use super::*;

    const ID: [u8; 16] = [7; 16];

    fn text(t: &str, ttl: u64) -> Envelope {
        Envelope {
            message_id: ID.to_vec(),
            body: EnvelopeBody::Text {
                text: t.into(),
                ttl_millis: ttl,
            },
        }
    }

    fn receipt() -> Envelope {
        Envelope {
            message_id: [1; 16].to_vec(),
            body: EnvelopeBody::Receipt {
                message_id: ID.to_vec(),
                kind: ReceiptKind::Opened,
            },
        }
    }

    fn roundtrip(e: &Envelope) -> Envelope {
        decode_envelope(encode_envelope(e.clone()).unwrap()).unwrap()
    }

    fn invalid(r: Result<impl std::fmt::Debug, CoreError>) -> bool {
        matches!(r, Err(CoreError::InvalidEnvelope(_)))
    }

    // --- Roundtrip ---

    #[test]
    fn text_roundtrips_including_unicode() {
        for t in ["hallo", "ä ö ü ß 😀 日本語", "x"] {
            assert_eq!(roundtrip(&text(t, 86_400_000)), text(t, 86_400_000));
        }
    }

    #[test]
    fn receipt_roundtrips() {
        assert_eq!(roundtrip(&receipt()), receipt());
    }

    // --- Wire-Format festgeschrieben ---

    #[test]
    fn golden_bytes_for_text() {
        let mut expected = vec![0x08, 0x01, 0x12, 0x10];
        expected.extend_from_slice(&ID);
        expected.extend_from_slice(&[0x52, 0x07, 0x0a, 0x02, b'h', b'i', 0x10, 0xe8, 0x07]);
        assert_eq!(encode_envelope(text("hi", 1000)).unwrap(), expected);
    }

    #[test]
    fn golden_bytes_for_receipt() {
        let mut expected = vec![0x08, 0x01, 0x12, 0x10];
        expected.extend_from_slice(&[1; 16]);
        expected.extend_from_slice(&[0x5a, 0x14, 0x0a, 0x10]);
        expected.extend_from_slice(&ID);
        expected.extend_from_slice(&[0x10, 0x01]);
        assert_eq!(encode_envelope(receipt()).unwrap(), expected);
    }

    // --- Encode-Validierung ---

    #[test]
    fn encode_rejects_wrong_message_id_length() {
        for len in [0usize, 15, 17] {
            let mut e = text("x", 1000);
            e.message_id = vec![1; len];
            assert!(invalid(encode_envelope(e)), "len {len}");
        }
    }

    #[test]
    fn encode_rejects_wrong_receipt_target_length() {
        let mut e = receipt();
        e.body = EnvelopeBody::Receipt {
            message_id: vec![1; 3],
            kind: ReceiptKind::Opened,
        };
        assert!(invalid(encode_envelope(e)));
    }

    #[test]
    fn encode_rejects_empty_text() {
        assert!(invalid(encode_envelope(text("", 1000))));
    }

    #[test]
    fn text_length_limit_is_in_bytes() {
        assert!(encode_envelope(text(&"a".repeat(MAX_TEXT_BYTES), 1000)).is_ok());
        assert!(invalid(encode_envelope(text(
            &"a".repeat(MAX_TEXT_BYTES + 1),
            1000
        ))));
        // 4000 Emojis à 4 Bytes überschreiten das Limit, obwohl nur 4000 Zeichen.
        assert!(invalid(encode_envelope(text(
            &"😀".repeat(MAX_TEXT_BYTES / 4 + 1),
            1000
        ))));
    }

    #[test]
    fn ttl_must_be_positive_and_at_most_30_days() {
        assert!(invalid(encode_envelope(text("x", 0))));
        assert!(encode_envelope(text("x", 1)).is_ok());
        assert!(encode_envelope(text("x", MAX_TTL_MILLIS)).is_ok());
        assert!(invalid(encode_envelope(text("x", MAX_TTL_MILLIS + 1))));
    }

    // --- Decode-Validierung ---

    #[test]
    fn decode_rejects_garbage_and_empty_input() {
        assert!(invalid(decode_envelope(vec![])));
        assert!(invalid(decode_envelope(vec![
            0xff, 0xff, 0xff, 0xff, 0xff, 0xff
        ])));
        assert!(invalid(decode_envelope(b"das ist kein protobuf".to_vec())));
    }

    #[test]
    fn decode_rejects_unsupported_version() {
        let mut bytes = encode_envelope(text("x", 1000)).unwrap();
        bytes[1] = 2; // version = 2
        assert!(invalid(decode_envelope(bytes)));
    }

    #[test]
    fn decode_rejects_missing_body() {
        let mut bytes = vec![0x08, 0x01, 0x12, 0x10];
        bytes.extend_from_slice(&ID);
        assert!(invalid(decode_envelope(bytes)));
    }

    #[test]
    fn decode_rejects_wrong_message_id_length() {
        let bytes = [
            &[0x08u8, 0x01, 0x12, 0x03, 1, 2, 3][..],
            &[0x52, 0x04, 0x0a, 0x01, b'x', 0x10, 0x01],
        ]
        .concat();
        assert!(invalid(decode_envelope(bytes)));
    }

    #[test]
    fn decode_rejects_unknown_receipt_kind() {
        let mut bytes = encode_envelope(receipt()).unwrap();
        let last = bytes.len() - 1;
        bytes[last] = 9;
        assert!(invalid(decode_envelope(bytes)));
    }

    #[test]
    fn decode_enforces_the_same_limits_as_encode() {
        // ttl = 0 direkt auf der Leitung
        let mut bytes = vec![0x08, 0x01, 0x12, 0x10];
        bytes.extend_from_slice(&ID);
        bytes.extend_from_slice(&[0x52, 0x03, 0x0a, 0x01, b'x']);
        assert!(invalid(decode_envelope(bytes)));
    }

    #[test]
    fn decode_ignores_unknown_extra_fields() {
        let mut bytes = encode_envelope(text("hi", 1000)).unwrap();
        bytes.extend_from_slice(&[0xf8, 0x06, 0x2a]); // Feld 111, varint 42
        assert_eq!(decode_envelope(bytes).unwrap(), text("hi", 1000));
    }
}
