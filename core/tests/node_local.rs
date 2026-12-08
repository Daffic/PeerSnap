//! Netzwerk-Tests mit echten iroh-Endpoints auf localhost (kein Internet, kein Relay).

use std::net::{Ipv4Addr, SocketAddr};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

use peersnap_core::{
    public_key_from_secret, start_node_with, start_node_with_timeouts, CoreError, MessageListener,
    NetworkMode, Node, NodeOptions,
};

struct Recorder {
    got: Mutex<Vec<(String, Vec<u8>)>>,
    accept: AtomicBool,
}

impl Recorder {
    fn new() -> Arc<Self> {
        Arc::new(Self {
            got: Mutex::new(vec![]),
            accept: AtomicBool::new(true),
        })
    }
    fn count(&self) -> usize {
        self.got.lock().unwrap().len()
    }
}

impl MessageListener for Recorder {
    fn on_message(&self, peer: String, payload: Vec<u8>) -> bool {
        self.got.lock().unwrap().push((peer, payload));
        self.accept.load(Ordering::SeqCst)
    }
}

fn opts() -> NodeOptions {
    NodeOptions {
        connect_timeout: Duration::from_secs(3),
        ack_timeout: Duration::from_secs(5),
        ..NodeOptions::default()
    }
}

async fn node(byte: u8) -> (Arc<Node>, Arc<Recorder>) {
    node_with(byte, opts()).await
}

async fn node_with(byte: u8, o: NodeOptions) -> (Arc<Node>, Arc<Recorder>) {
    let rec = Recorder::new();
    let n = start_node_with(vec![byte; 32], rec.clone(), NetworkMode::LocalOnly, o)
        .await
        .unwrap();
    (n, rec)
}

/// Loopback-Adresse des Nodes (gebundene Sockets sind 0.0.0.0).
fn hint(n: &Node) -> String {
    for s in n.local_addrs() {
        let a: SocketAddr = s.parse().unwrap();
        if a.is_ipv4() {
            return SocketAddr::new(Ipv4Addr::LOCALHOST.into(), a.port()).to_string();
        }
    }
    panic!("keine IPv4-Adresse gebunden");
}

/// Beide Seiten kennen sich als Kontakt und wissen, wo der andere erreichbar ist.
fn pair(a: &Node, b: &Node) {
    a.add_contact(b.public_key()).unwrap();
    b.add_contact(a.public_key()).unwrap();
    a.add_address_hint(b.public_key(), hint(b)).unwrap();
    b.add_address_hint(a.public_key(), hint(a)).unwrap();
}

#[tokio::test]
async fn public_key_matches_identity_of_secret() {
    let (n, _) = node(5).await;
    assert_eq!(n.public_key(), public_key_from_secret(&[5u8; 32]).unwrap());
}

#[tokio::test]
async fn invalid_secret_is_rejected_at_start() {
    let r = start_node_with(
        vec![1u8; 5],
        Recorder::new(),
        NetworkMode::LocalOnly,
        opts(),
    )
    .await;
    assert!(matches!(r, Err(CoreError::InvalidSecret)));
}

#[tokio::test]
async fn delivers_message_and_send_returns_after_ack() {
    let (a, _) = node(1).await;
    let (b, rb) = node(2).await;
    pair(&a, &b);
    a.send(b.public_key(), b"hallo".to_vec()).await.unwrap();
    let got = rb.got.lock().unwrap().clone();
    assert_eq!(got, vec![(a.public_key(), b"hallo".to_vec())]);
}

#[tokio::test]
async fn delivers_in_both_directions() {
    let (a, ra) = node(1).await;
    let (b, rb) = node(2).await;
    pair(&a, &b);
    a.send(b.public_key(), b"a->b".to_vec()).await.unwrap();
    b.send(a.public_key(), b"b->a".to_vec()).await.unwrap();
    assert_eq!(rb.got.lock().unwrap()[0].1, b"a->b");
    assert_eq!(ra.got.lock().unwrap()[0].1, b"b->a");
}

#[tokio::test]
async fn empty_message_is_delivered() {
    let (a, _) = node(1).await;
    let (b, rb) = node(2).await;
    pair(&a, &b);
    a.send(b.public_key(), vec![]).await.unwrap();
    assert_eq!(rb.got.lock().unwrap()[0].1, Vec::<u8>::new());
}

#[tokio::test]
async fn large_message_arrives_intact() {
    let (a, _) = node(1).await;
    let (b, rb) = node(2).await;
    pair(&a, &b);
    let payload: Vec<u8> = (0..5 * 1024 * 1024).map(|i| (i % 251) as u8).collect();
    a.send(b.public_key(), payload.clone()).await.unwrap();
    assert!(rb.got.lock().unwrap()[0].1 == payload);
}

#[tokio::test]
async fn twenty_parallel_sends_all_arrive() {
    let (a, _) = node(1).await;
    let (b, rb) = node(2).await;
    pair(&a, &b);
    let mut tasks = vec![];
    for i in 0..20u8 {
        let a = a.clone();
        let to = b.public_key();
        tasks.push(tokio::spawn(async move { a.send(to, vec![i; 100]).await }));
    }
    for t in tasks {
        t.await.unwrap().unwrap();
    }
    let mut firsts: Vec<u8> = rb.got.lock().unwrap().iter().map(|(_, p)| p[0]).collect();
    firsts.sort();
    assert_eq!(firsts, (0..20u8).collect::<Vec<_>>());
}

#[tokio::test]
async fn listener_refusal_gives_rejected() {
    let (a, _) = node(1).await;
    let (b, rb) = node(2).await;
    pair(&a, &b);
    rb.accept.store(false, Ordering::SeqCst);
    let r = a.send(b.public_key(), b"x".to_vec()).await;
    assert!(matches!(r, Err(CoreError::Rejected)), "{r:?}");
}

#[tokio::test]
async fn unknown_sender_is_rejected_and_listener_untouched() {
    let (a, _) = node(1).await;
    let (b, rb) = node(2).await;
    // Nur A kennt B; B kennt A nicht.
    a.add_contact(b.public_key()).unwrap();
    a.add_address_hint(b.public_key(), hint(&b)).unwrap();
    let r = a.send(b.public_key(), b"x".to_vec()).await;
    assert!(matches!(r, Err(CoreError::Rejected)), "{r:?}");
    assert_eq!(rb.count(), 0);
}

#[tokio::test]
async fn sending_to_non_contact_fails_without_network() {
    let (a, _) = node(1).await;
    let stranger = public_key_from_secret(&[9u8; 32]).unwrap();
    let start = Instant::now();
    let r = a.send(stranger, b"x".to_vec()).await;
    assert!(matches!(r, Err(CoreError::NotAContact)), "{r:?}");
    assert!(start.elapsed() < Duration::from_millis(500));
}

#[tokio::test]
async fn removing_contact_revokes_access_immediately() {
    let (a, _) = node(1).await;
    let (b, rb) = node(2).await;
    pair(&a, &b);
    a.send(b.public_key(), b"1".to_vec()).await.unwrap();
    b.remove_contact(a.public_key()).unwrap();
    let r = a.send(b.public_key(), b"2".to_vec()).await;
    assert!(matches!(r, Err(CoreError::Rejected)), "{r:?}");
    assert_eq!(rb.count(), 1);
}

#[tokio::test]
async fn offline_peer_gives_offline_within_timeouts() {
    let (a, _) = node(1).await;
    let (b, _) = node(2).await;
    pair(&a, &b);
    b.shutdown().await;
    let start = Instant::now();
    let r = a.send(b.public_key(), b"x".to_vec()).await;
    assert!(matches!(r, Err(CoreError::Offline)), "{r:?}");
    assert!(start.elapsed() < Duration::from_secs(10));
}

#[tokio::test]
async fn oversized_message_fails_before_connecting() {
    let o = NodeOptions {
        max_message: 1024,
        ..opts()
    };
    let (a, _) = node_with(1, o).await;
    let (b, rb) = node(2).await;
    pair(&a, &b);
    let r = a.send(b.public_key(), vec![0u8; 1025]).await;
    assert!(matches!(r, Err(CoreError::TooLarge { max: 1024 })), "{r:?}");
    assert_eq!(rb.count(), 0);
}

#[tokio::test]
async fn receiver_with_smaller_limit_refuses_without_calling_listener() {
    let (a, _) = node(1).await;
    let o = NodeOptions {
        max_message: 1024,
        ..opts()
    };
    let (b, rb) = node_with(2, o).await;
    pair(&a, &b);
    let r = a.send(b.public_key(), vec![0u8; 5000]).await;
    assert!(r.is_err(), "{r:?}");
    assert_eq!(rb.count(), 0);
}

#[tokio::test]
async fn send_after_shutdown_gives_closed() {
    let (a, _) = node(1).await;
    let (b, _) = node(2).await;
    pair(&a, &b);
    a.shutdown().await;
    let r = a.send(b.public_key(), b"x".to_vec()).await;
    assert!(matches!(r, Err(CoreError::Closed)), "{r:?}");
}

#[tokio::test]
async fn invalid_contact_and_hint_inputs_are_rejected() {
    let (a, _) = node(1).await;
    assert!(matches!(
        a.add_contact("kaputt".into()),
        Err(CoreError::InvalidPublicKey)
    ));
    let pk = public_key_from_secret(&[3u8; 32]).unwrap();
    assert!(matches!(
        a.add_address_hint(pk, "nicht-ip".into()),
        Err(CoreError::InvalidAddress(_))
    ));
}

#[tokio::test]
async fn exported_start_with_timeouts_applies_them() {
    let rec = Recorder::new();
    let a = start_node_with_timeouts(vec![1u8; 32], rec.clone(), NetworkMode::LocalOnly, 500, 500)
        .await
        .unwrap();
    let (b, _) = node(2).await;
    pair(&a, &b);
    b.shutdown().await;
    let start = Instant::now();
    let r = a.send(b.public_key(), b"x".to_vec()).await;
    assert!(matches!(r, Err(CoreError::Offline)), "{r:?}");
    assert!(
        start.elapsed() < Duration::from_secs(3),
        "Timeout wurde nicht angewendet"
    );
}
