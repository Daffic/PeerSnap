//! P2P-Node: iroh-Endpoint, Allow-List (nur gekoppelte Kontakte), Senden/Empfangen mit Ack.

use std::collections::{HashMap, HashSet};
use std::net::SocketAddr;
use std::sync::{Arc, RwLock};
use std::time::Duration;

use iroh::endpoint::{presets, Connection, ConnectionError, VarInt};
use iroh::{Endpoint, EndpointAddr, PublicKey, RelayMode};
use tokio::time::timeout;

use crate::error::CoreError;
use crate::identity::{parse_public_key, secret_key};
use crate::proto::{read_ack, read_message, write_ack, write_message, ALPN, DEFAULT_MAX_MESSAGE};

/// QUIC-Close-Code: Absender ist kein Kontakt.
const CODE_UNAUTHORIZED: u32 = 1;
/// Stream-Reset-Code: Protokollverletzung (z. B. Nachricht zu groß).
const CODE_PROTOCOL: u32 = 2;
const CODE_DONE: u32 = 0;

#[derive(Clone, Copy, Debug, uniffi::Enum)]
pub enum NetworkMode {
    /// n0-Relays und -Adress-Lookup (nur für Entwicklung/Tests empfohlen, siehe docs/PLAN.md).
    Default,
    /// Nur direkte Adressen, kein Relay, keine Discovery (Tests, LAN).
    LocalOnly,
}

/// Wird für jede eingehende Nachricht eines Kontakts aufgerufen (auf einem Hintergrund-Thread).
#[uniffi::export(with_foreign)]
pub trait MessageListener: Send + Sync {
    /// `true` = Nachricht ist gespeichert, der Absender bekommt sein Ack. `false` = abgelehnt.
    fn on_message(&self, peer: String, payload: Vec<u8>) -> bool;
}

#[derive(Clone, Debug)]
pub struct NodeOptions {
    pub max_message: usize,
    pub connect_timeout: Duration,
    pub ack_timeout: Duration,
    pub receive_timeout: Duration,
}

impl Default for NodeOptions {
    fn default() -> Self {
        Self {
            max_message: DEFAULT_MAX_MESSAGE,
            connect_timeout: Duration::from_secs(20),
            ack_timeout: Duration::from_secs(30),
            receive_timeout: Duration::from_secs(60),
        }
    }
}

type Contacts = Arc<RwLock<HashSet<PublicKey>>>;

#[derive(uniffi::Object)]
pub struct Node {
    endpoint: Endpoint,
    contacts: Contacts,
    hints: RwLock<HashMap<PublicKey, Vec<SocketAddr>>>,
    options: NodeOptions,
}

#[uniffi::export(async_runtime = "tokio")]
pub async fn start_node(
    secret: Vec<u8>,
    listener: Arc<dyn MessageListener>,
    mode: NetworkMode,
) -> Result<Arc<Node>, CoreError> {
    start_node_with(secret, listener, mode, NodeOptions::default()).await
}

/// Wie [`start_node`], mit eigenen Timeouts in Millisekunden (für Tests und langsame Netze).
#[uniffi::export(async_runtime = "tokio")]
pub async fn start_node_with_timeouts(
    secret: Vec<u8>,
    listener: Arc<dyn MessageListener>,
    mode: NetworkMode,
    connect_timeout_ms: u64,
    ack_timeout_ms: u64,
) -> Result<Arc<Node>, CoreError> {
    let options = NodeOptions {
        connect_timeout: Duration::from_millis(connect_timeout_ms),
        ack_timeout: Duration::from_millis(ack_timeout_ms),
        ..NodeOptions::default()
    };
    start_node_with(secret, listener, mode, options).await
}

pub async fn start_node_with(
    secret: Vec<u8>,
    listener: Arc<dyn MessageListener>,
    mode: NetworkMode,
    options: NodeOptions,
) -> Result<Arc<Node>, CoreError> {
    let secret = secret_key(&secret)?;
    let builder = match mode {
        NetworkMode::Default => Endpoint::builder(presets::N0),
        NetworkMode::LocalOnly => {
            Endpoint::builder(presets::Minimal).relay_mode(RelayMode::Disabled)
        }
    };
    let endpoint = builder
        .secret_key(secret)
        .alpns(vec![ALPN.to_vec()])
        .bind()
        .await
        .map_err(|e| CoreError::Internal(format!("bind: {e}")))?;

    let contacts: Contacts = Arc::default();
    tokio::spawn(accept_loop(
        endpoint.clone(),
        contacts.clone(),
        listener,
        options.clone(),
    ));

    Ok(Arc::new(Node {
        endpoint,
        contacts,
        hints: RwLock::default(),
        options,
    }))
}

#[uniffi::export(async_runtime = "tokio")]
impl Node {
    /// Eigener Public Key (64 Zeichen Hex).
    pub fn public_key(&self) -> String {
        self.endpoint.id().to_string()
    }

    /// Lokal gebundene Sockets (Adresse für direkte Verbindungen, z. B. im LAN).
    pub fn local_addrs(&self) -> Vec<String> {
        self.endpoint
            .bound_sockets()
            .iter()
            .map(|a| a.to_string())
            .collect()
    }

    pub fn add_contact(&self, peer: String) -> Result<(), CoreError> {
        let id = parse_public_key(&peer)?;
        self.contacts.write().expect("contacts lock").insert(id);
        Ok(())
    }

    pub fn remove_contact(&self, peer: String) -> Result<(), CoreError> {
        let id = parse_public_key(&peer)?;
        self.contacts.write().expect("contacts lock").remove(&id);
        Ok(())
    }

    pub fn contacts(&self) -> Vec<String> {
        self.contacts
            .read()
            .expect("contacts lock")
            .iter()
            .map(|k| k.to_string())
            .collect()
    }

    /// Merkt sich eine direkte Adresse (`ip:port`) für einen Kontakt, zusätzlich zur Discovery.
    pub fn add_address_hint(&self, peer: String, addr: String) -> Result<(), CoreError> {
        let id = parse_public_key(&peer)?;
        let addr: SocketAddr = addr.parse().map_err(|_| CoreError::InvalidAddress(addr))?;
        let mut hints = self.hints.write().expect("hints lock");
        let list = hints.entry(id).or_default();
        if !list.contains(&addr) {
            list.push(addr);
        }
        Ok(())
    }

    /// Sendet eine Nachricht und kehrt erst zurück, wenn der Kontakt sie gespeichert hat (Ack).
    pub async fn send(&self, peer: String, payload: Vec<u8>) -> Result<(), CoreError> {
        if self.endpoint.is_closed() {
            return Err(CoreError::Closed);
        }
        let id = parse_public_key(&peer)?;
        if !self.contacts.read().expect("contacts lock").contains(&id) {
            return Err(CoreError::NotAContact);
        }
        let max = self.options.max_message;
        if payload.len() > max {
            return Err(CoreError::TooLarge { max: max as u64 });
        }

        let mut addr = EndpointAddr::new(id);
        if let Some(list) = self.hints.read().expect("hints lock").get(&id) {
            for a in list {
                addr = addr.with_ip_addr(*a);
            }
        }

        let conn = match timeout(
            self.options.connect_timeout,
            self.endpoint.connect(addr, ALPN),
        )
        .await
        {
            Ok(Ok(conn)) => conn,
            _ if self.endpoint.is_closed() => return Err(CoreError::Closed),
            _ => return Err(CoreError::Offline),
        };

        let result = self.exchange(&conn, &payload).await;
        conn.close(VarInt::from_u32(CODE_DONE), b"done");
        result
    }

    /// Beendet den Node; laufende Verbindungen werden geschlossen.
    pub async fn shutdown(&self) {
        self.endpoint.close().await;
    }
}

impl Node {
    async fn exchange(&self, conn: &Connection, payload: &[u8]) -> Result<(), CoreError> {
        let max = self.options.max_message;
        let (mut send, mut recv) = conn
            .open_bi()
            .await
            .map_err(|e| classify(conn, CoreError::Protocol(format!("Stream öffnen: {e}"))))?;
        write_message(&mut send, payload, max)
            .await
            .map_err(|e| classify(conn, e))?;
        send.finish()
            .map_err(|e| CoreError::Protocol(format!("finish: {e}")))?;

        match timeout(self.options.ack_timeout, read_ack(&mut recv)).await {
            Ok(Ok(true)) => Ok(()),
            Ok(Ok(false)) => Err(CoreError::Rejected),
            Ok(Err(e)) => Err(classify(conn, e)),
            Err(_) => Err(CoreError::Offline),
        }
    }
}

/// Hat der Kontakt die Verbindung wegen fehlender Kopplung geschlossen, ist das `Rejected`.
fn classify(conn: &Connection, err: CoreError) -> CoreError {
    if let Some(ConnectionError::ApplicationClosed(c)) = conn.close_reason() {
        if c.error_code == VarInt::from_u32(CODE_UNAUTHORIZED) {
            return CoreError::Rejected;
        }
    }
    err
}

async fn accept_loop(
    endpoint: Endpoint,
    contacts: Contacts,
    listener: Arc<dyn MessageListener>,
    options: NodeOptions,
) {
    while let Some(incoming) = endpoint.accept().await {
        tokio::spawn(handle_connection(
            incoming,
            contacts.clone(),
            listener.clone(),
            options.clone(),
        ));
    }
}

async fn handle_connection(
    incoming: iroh::endpoint::Incoming,
    contacts: Contacts,
    listener: Arc<dyn MessageListener>,
    options: NodeOptions,
) {
    let Ok(conn) = incoming.await else { return };
    let remote = conn.remote_id(); // durch den TLS-Handshake authentifiziert
    if !is_contact(&contacts, &remote) {
        conn.close(VarInt::from_u32(CODE_UNAUTHORIZED), b"not a contact");
        return;
    }
    while let Ok((send, recv)) = conn.accept_bi().await {
        tokio::spawn(handle_stream(
            conn.clone(),
            send,
            recv,
            remote,
            contacts.clone(),
            listener.clone(),
            options.clone(),
        ));
    }
}

async fn handle_stream(
    conn: Connection,
    mut send: iroh::endpoint::SendStream,
    mut recv: iroh::endpoint::RecvStream,
    remote: PublicKey,
    contacts: Contacts,
    listener: Arc<dyn MessageListener>,
    options: NodeOptions,
) {
    // Kontakt könnte seit Verbindungsaufbau entfernt worden sein.
    if !is_contact(&contacts, &remote) {
        conn.close(VarInt::from_u32(CODE_UNAUTHORIZED), b"not a contact");
        return;
    }
    let payload = match timeout(
        options.receive_timeout,
        read_message(&mut recv, options.max_message),
    )
    .await
    {
        Ok(Ok(p)) => p,
        _ => {
            let _ = send.reset(VarInt::from_u32(CODE_PROTOCOL));
            return;
        }
    };
    let peer = remote.to_string();
    let accepted = tokio::task::spawn_blocking(move || listener.on_message(peer, payload))
        .await
        .unwrap_or(false);
    if write_ack(&mut send, accepted).await.is_ok() {
        let _ = send.finish();
    }
}

fn is_contact(contacts: &Contacts, id: &PublicKey) -> bool {
    contacts.read().expect("contacts lock").contains(id)
}
