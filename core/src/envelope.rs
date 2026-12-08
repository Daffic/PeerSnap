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
pub const SHA256_LEN: usize = 32;
/// Größtes erlaubtes Medium (komprimiert).
pub const MAX_MEDIA_BYTES: u64 = 64 * 1024 * 1024;
/// Größter erlaubter Chunk (Sender nutzt 256 KiB, das bleibt weit unter der Nachrichtengrenze des Nodes).
pub const MAX_CHUNK_BYTES: usize = 1024 * 1024;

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
    /// Die message_id des Envelopes ist die Medien-ID.
    MediaOffer {
        kind: MediaKind,
        source: MediaSource,
        total_size: u64,
        sha256: Vec<u8>,
        ttl_millis: u64,
    },
    MediaChunk {
        media_id: Vec<u8>,
        offset: u64,
        data: Vec<u8>,
    },
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum MediaKind {
    Image,
    Video,
}

#[derive(Clone, Copy, Debug, PartialEq, Eq, uniffi::Enum)]
pub enum MediaSource {
    Camera,
    Gallery,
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
        EnvelopeBody::MediaOffer {
            total_size,
            sha256,
            ttl_millis,
            ..
        } => {
            if *total_size == 0 || *total_size > MAX_MEDIA_BYTES {
                return Err(invalid(format!(
                    "Mediengröße muss in 1..={MAX_MEDIA_BYTES} Bytes liegen"
                )));
            }
            if sha256.len() != SHA256_LEN {
                return Err(invalid(format!(
                    "sha256 hat {} statt {SHA256_LEN} Bytes",
                    sha256.len()
                )));
            }
            if *ttl_millis == 0 || *ttl_millis > MAX_TTL_MILLIS {
                return Err(invalid(format!(
                    "ttl muss in 1..={MAX_TTL_MILLIS} ms liegen"
                )));
            }
        }
        EnvelopeBody::MediaChunk { media_id, data, .. } => {
            check_id(media_id, "media_id")?;
            if data.is_empty() || data.len() > MAX_CHUNK_BYTES {
                return Err(invalid(format!(
                    "Chunk muss 1..={MAX_CHUNK_BYTES} Bytes haben"
                )));
            }
        }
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
        EnvelopeBody::MediaOffer {
            kind,
            source,
            total_size,
            sha256,
            ttl_millis,
        } => wire::envelope::Body::MediaOffer(wire::MediaOffer {
            kind: match kind {
                MediaKind::Image => wire::MediaKind::Image,
                MediaKind::Video => wire::MediaKind::Video,
            } as i32,
            source: match source {
                MediaSource::Camera => wire::MediaSource::Camera,
                MediaSource::Gallery => wire::MediaSource::Gallery,
            } as i32,
            total_size,
            sha256,
            ttl_millis,
        }),
        EnvelopeBody::MediaChunk {
            media_id,
            offset,
            data,
        } => wire::envelope::Body::MediaChunk(wire::MediaChunk {
            media_id,
            offset,
            data,
        }),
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
        wire::envelope::Body::MediaOffer(o) => {
            let kind = match wire::MediaKind::try_from(o.kind) {
                Ok(wire::MediaKind::Image) => MediaKind::Image,
                Ok(wire::MediaKind::Video) => MediaKind::Video,
                _ => return Err(invalid(format!("unbekannte Medienart {}", o.kind))),
            };
            let source = match wire::MediaSource::try_from(o.source) {
                Ok(wire::MediaSource::Camera) => MediaSource::Camera,
                Ok(wire::MediaSource::Gallery) => MediaSource::Gallery,
                _ => return Err(invalid(format!("unbekannte Medienquelle {}", o.source))),
            };
            EnvelopeBody::MediaOffer {
                kind,
                source,
                total_size: o.total_size,
                sha256: o.sha256,
                ttl_millis: o.ttl_millis,
            }
        }
        wire::envelope::Body::MediaChunk(c) => EnvelopeBody::MediaChunk {
            media_id: c.media_id,
            offset: c.offset,
            data: c.data,
        },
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

    // --- Medien ---

    const SHA: [u8; 32] = [9; 32];

    fn offer(kind: MediaKind, source: MediaSource, size: u64) -> Envelope {
        Envelope {
            message_id: ID.to_vec(),
            body: EnvelopeBody::MediaOffer {
                kind,
                source,
                total_size: size,
                sha256: SHA.to_vec(),
                ttl_millis: 1000,
            },
        }
    }

    fn chunk(offset: u64, data: Vec<u8>) -> Envelope {
        Envelope {
            message_id: [2; 16].to_vec(),
            body: EnvelopeBody::MediaChunk {
                media_id: ID.to_vec(),
                offset,
                data,
            },
        }
    }

    #[test]
    fn media_offer_roundtrips_for_all_kinds_and_sources() {
        for kind in [MediaKind::Image, MediaKind::Video] {
            for source in [MediaSource::Camera, MediaSource::Gallery] {
                let e = offer(kind, source, 300);
                assert_eq!(roundtrip(&e), e);
            }
        }
    }

    #[test]
    fn media_chunk_roundtrips() {
        let e = chunk(262_144, vec![1, 2, 3, 0, 255]);
        assert_eq!(roundtrip(&e), e);
    }

    #[test]
    fn golden_bytes_for_media_offer() {
        let mut expected = vec![0x08, 0x01, 0x12, 0x10];
        expected.extend_from_slice(&ID);
        expected.extend_from_slice(&[0x62, 0x2c, 0x08, 0x01, 0x10, 0x01, 0x18, 0xac, 0x02, 0x22, 0x20]);
        expected.extend_from_slice(&SHA);
        expected.extend_from_slice(&[0x28, 0xe8, 0x07]);
        assert_eq!(
            encode_envelope(offer(MediaKind::Image, MediaSource::Camera, 300)).unwrap(),
            expected
        );
    }

    #[test]
    fn golden_bytes_for_media_chunk() {
        let mut expected = vec![0x08, 0x01, 0x12, 0x10];
        expected.extend_from_slice(&[2; 16]);
        expected.extend_from_slice(&[0x6a, 0x19, 0x0a, 0x10]);
        expected.extend_from_slice(&ID);
        expected.extend_from_slice(&[0x10, 0x05, 0x1a, 0x03, b'a', b'b', b'c']);
        assert_eq!(encode_envelope(chunk(5, b"abc".to_vec())).unwrap(), expected);
    }

    #[test]
    fn offer_size_must_be_positive_and_within_limit() {
        let ok = |size| encode_envelope(offer(MediaKind::Video, MediaSource::Camera, size)).is_ok();
        assert!(!ok(0));
        assert!(ok(1));
        assert!(ok(MAX_MEDIA_BYTES));
        assert!(!ok(MAX_MEDIA_BYTES + 1));
    }

    #[test]
    fn offer_requires_32_byte_hash() {
        for len in [0usize, 31, 33] {
            let mut e = offer(MediaKind::Image, MediaSource::Camera, 10);
            if let EnvelopeBody::MediaOffer { sha256, .. } = &mut e.body {
                *sha256 = vec![1; len];
            }
            assert!(invalid(encode_envelope(e)), "len {len}");
        }
    }

    #[test]
    fn offer_ttl_follows_the_text_limits() {
        for (ttl, ok) in [(0, false), (1, true), (MAX_TTL_MILLIS, true), (MAX_TTL_MILLIS + 1, false)] {
            let mut e = offer(MediaKind::Image, MediaSource::Camera, 10);
            if let EnvelopeBody::MediaOffer { ttl_millis, .. } = &mut e.body {
                *ttl_millis = ttl;
            }
            assert_eq!(encode_envelope(e).is_ok(), ok, "ttl {ttl}");
        }
    }

    #[test]
    fn chunk_requires_valid_media_id_and_bounded_nonempty_data() {
        for len in [0usize, 15, 17] {
            let mut e = chunk(0, vec![1]);
            if let EnvelopeBody::MediaChunk { media_id, .. } = &mut e.body {
                *media_id = vec![1; len];
            }
            assert!(invalid(encode_envelope(e)), "media_id len {len}");
        }
        assert!(invalid(encode_envelope(chunk(0, vec![]))));
        assert!(encode_envelope(chunk(0, vec![7; MAX_CHUNK_BYTES])).is_ok());
        assert!(invalid(encode_envelope(chunk(0, vec![7; MAX_CHUNK_BYTES + 1]))));
    }

    #[test]
    fn decode_rejects_unknown_media_kind_and_source() {
        let good = encode_envelope(offer(MediaKind::Image, MediaSource::Camera, 300)).unwrap();
        let body_start = 4 + 16 + 2; // Header + message_id + Tag/Länge des Bodys
        for (idx, name) in [(body_start + 1, "kind"), (body_start + 3, "source")] {
            for bad in [0u8, 9] {
                let mut bytes = good.clone();
                bytes[idx] = bad;
                assert!(invalid(decode_envelope(bytes)), "{name}={bad}");
            }
        }
    }

    #[test]
    fn decode_enforces_media_limits() {
        // total_size = 0 direkt auf der Leitung
        let mut bytes = encode_envelope(offer(MediaKind::Image, MediaSource::Camera, 300)).unwrap();
        let size_idx = 4 + 16 + 2 + 4; // Tag 0x18 steht an diesem Index
        assert_eq!(bytes[size_idx], 0x18);
        bytes.splice(size_idx + 1..size_idx + 3, [0x00]);
        bytes[4 + 16 + 1] -= 1; // Body-Länge um ein Byte kürzer
        assert!(invalid(decode_envelope(bytes)));
    }
}
