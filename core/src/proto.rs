//! Wire-Protokoll: `[u32 BE Länge][Payload]`, Antwort: ein Ack-Byte (1 = gespeichert, 0 = abgelehnt).

use crate::error::CoreError;
use tokio::io::{AsyncRead, AsyncReadExt, AsyncWrite, AsyncWriteExt};

pub const ALPN: &[u8] = b"peersnap/msg/1";
pub const DEFAULT_MAX_MESSAGE: usize = 16 * 1024 * 1024;

fn io_err(what: &str, e: std::io::Error) -> CoreError {
    CoreError::Protocol(format!("{what}: {e}"))
}

pub async fn write_message<W: AsyncWrite + Unpin>(
    w: &mut W,
    payload: &[u8],
    max: usize,
) -> Result<(), CoreError> {
    if payload.len() > max {
        return Err(CoreError::TooLarge { max: max as u64 });
    }
    let len = u32::try_from(payload.len()).map_err(|_| CoreError::TooLarge { max: max as u64 })?;
    w.write_all(&len.to_be_bytes())
        .await
        .map_err(|e| io_err("Header schreiben", e))?;
    w.write_all(payload)
        .await
        .map_err(|e| io_err("Payload schreiben", e))?;
    w.flush().await.map_err(|e| io_err("flush", e))
}

/// Liest eine Nachricht. Die Längenangabe wird geprüft, bevor Speicher reserviert wird.
pub async fn read_message<R: AsyncRead + Unpin>(
    r: &mut R,
    max: usize,
) -> Result<Vec<u8>, CoreError> {
    let mut header = [0u8; 4];
    r.read_exact(&mut header)
        .await
        .map_err(|e| io_err("Header lesen", e))?;
    let len = u32::from_be_bytes(header) as usize;
    if len > max {
        return Err(CoreError::TooLarge { max: max as u64 });
    }
    let mut buf = Vec::new();
    r.take(len as u64)
        .read_to_end(&mut buf)
        .await
        .map_err(|e| io_err("Payload lesen", e))?;
    if buf.len() != len {
        return Err(CoreError::Protocol(format!(
            "Payload abgeschnitten ({} von {len} Bytes)",
            buf.len()
        )));
    }
    Ok(buf)
}

pub async fn write_ack<W: AsyncWrite + Unpin>(w: &mut W, ok: bool) -> Result<(), CoreError> {
    w.write_all(&[ok as u8])
        .await
        .map_err(|e| io_err("Ack schreiben", e))?;
    w.flush().await.map_err(|e| io_err("flush", e))
}

pub async fn read_ack<R: AsyncRead + Unpin>(r: &mut R) -> Result<bool, CoreError> {
    let mut b = [0u8; 1];
    r.read_exact(&mut b)
        .await
        .map_err(|e| io_err("Ack lesen", e))?;
    match b[0] {
        1 => Ok(true),
        0 => Ok(false),
        other => Err(CoreError::Protocol(format!("ungültiges Ack-Byte {other}"))),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use tokio::io::{duplex, AsyncWriteExt};

    const MAX: usize = 1024;

    async fn roundtrip(payload: &[u8]) -> Vec<u8> {
        let (mut a, mut b) = duplex(64 * 1024);
        write_message(&mut a, payload, MAX).await.unwrap();
        drop(a);
        read_message(&mut b, MAX).await.unwrap()
    }

    #[tokio::test]
    async fn roundtrip_empty_one_byte_and_max() {
        assert_eq!(roundtrip(b"").await, b"");
        assert_eq!(roundtrip(b"x").await, b"x");
        let max = vec![5u8; MAX];
        assert_eq!(roundtrip(&max).await, max);
    }

    #[tokio::test]
    async fn write_rejects_oversized_payload_without_writing() {
        let (mut a, mut b) = duplex(64 * 1024);
        let r = write_message(&mut a, &vec![0u8; MAX + 1], MAX).await;
        assert!(matches!(r, Err(CoreError::TooLarge { max }) if max == MAX as u64));
        drop(a);
        let mut rest = Vec::new();
        tokio::io::AsyncReadExt::read_to_end(&mut b, &mut rest)
            .await
            .unwrap();
        assert!(rest.is_empty());
    }

    #[tokio::test]
    async fn read_rejects_oversized_declared_length_before_reading_payload() {
        let (mut a, mut b) = duplex(64);
        a.write_all(&u32::MAX.to_be_bytes()).await.unwrap();
        // Es folgt keine Payload; die Ablehnung muss allein anhand der Länge erfolgen.
        let r = read_message(&mut b, MAX).await;
        assert!(matches!(r, Err(CoreError::TooLarge { .. })));
    }

    #[tokio::test]
    async fn read_truncated_header_is_protocol_error() {
        let (mut a, mut b) = duplex(64);
        a.write_all(&[0, 0]).await.unwrap();
        drop(a);
        assert!(matches!(
            read_message(&mut b, MAX).await,
            Err(CoreError::Protocol(_))
        ));
    }

    #[tokio::test]
    async fn read_truncated_payload_is_protocol_error() {
        let (mut a, mut b) = duplex(64);
        a.write_all(&10u32.to_be_bytes()).await.unwrap();
        a.write_all(b"abc").await.unwrap();
        drop(a);
        assert!(matches!(
            read_message(&mut b, MAX).await,
            Err(CoreError::Protocol(_))
        ));
    }

    #[tokio::test]
    async fn ack_roundtrip_true_and_false() {
        for ok in [true, false] {
            let (mut a, mut b) = duplex(64);
            write_ack(&mut a, ok).await.unwrap();
            assert_eq!(read_ack(&mut b).await.unwrap(), ok);
        }
    }

    #[tokio::test]
    async fn missing_ack_is_protocol_error() {
        let (a, mut b) = duplex(64);
        drop(a);
        assert!(matches!(
            read_ack(&mut b).await,
            Err(CoreError::Protocol(_))
        ));
    }

    #[tokio::test]
    async fn invalid_ack_byte_is_protocol_error() {
        let (mut a, mut b) = duplex(64);
        a.write_all(&[2]).await.unwrap();
        assert!(matches!(
            read_ack(&mut b).await,
            Err(CoreError::Protocol(_))
        ));
    }
}
