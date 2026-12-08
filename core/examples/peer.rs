//! Entwicklungswerkzeug: ein zweiter Teilnehmer auf dem PC, z. B. um die App über echte Relays zu testen.
//!
//!   cargo run --example peer -- <secret-byte> <kontakt-public-key> [nachricht] [warte-sekunden]
//!
//! Gibt den eigenen Public Key aus, nimmt den Kontakt in die Allow-List auf, sendet optional eine Nachricht
//! (als Envelope) und gibt danach empfangene Nachrichten aus.

use std::sync::Arc;
use std::time::Duration;

use peersnap_core::{
    decode_envelope, encode_envelope, public_key_from_secret, start_node, Envelope, EnvelopeBody, MessageListener,
    NetworkMode,
};

struct Printer;

impl MessageListener for Printer {
    fn on_message(&self, peer: String, payload: Vec<u8>) -> bool {
        match decode_envelope(payload) {
            Ok(e) => {
                println!("EMPFANGEN von {}: {:?}", &peer[..8], e.body);
                true
            }
            Err(err) => {
                println!("UNGÜLTIG von {}: {err}", &peer[..8]);
                false
            }
        }
    }
}

#[tokio::main]
async fn main() {
    let args: Vec<String> = std::env::args().skip(1).collect();
    let byte: u8 = args.first().and_then(|s| s.parse().ok()).expect("secret-byte (0-255) fehlt");
    let contact = args.get(1).expect("kontakt-public-key fehlt").clone();
    let secret = vec![byte; 32];
    println!("MEIN KEY: {}", public_key_from_secret(&secret).unwrap());

    let node = start_node(secret, Arc::new(Printer), NetworkMode::Default).await.expect("Node starten");
    node.add_contact(contact.clone()).expect("Kontakt");
    println!("Node läuft (Default-Modus: n0-Relay + Discovery)");

    if let Some(text) = args.get(2).filter(|t| !t.is_empty()) {
        tokio::time::sleep(Duration::from_secs(3)).await;
        let env = Envelope {
            // Pro Lauf eine neue ID, sonst entdoppelt der Empfänger wiederholte Testnachrichten.
            message_id: std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .unwrap()
                .as_nanos()
                .to_le_bytes()
                .to_vec(),
            body: EnvelopeBody::Text { text: text.clone(), ttl_millis: 86_400_000 },
        };
        let started = std::time::Instant::now();
        let result = node.send(contact, encode_envelope(env).unwrap()).await;
        println!("SENDEN: {result:?} nach {:?}", started.elapsed());
    }

    let wait: u64 = args.get(3).and_then(|s| s.parse().ok()).unwrap_or(60);
    tokio::time::sleep(Duration::from_secs(wait)).await;
    node.shutdown().await;
}
