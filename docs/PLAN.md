# PeerSnap – Plan

P2P-Messenger (Android), 1:1, Snapchat-ähnliche Logik. Kein zentraler Chat-Server.

## Festlegungen

| Thema | Entscheidung |
|---|---|
| Chat | 1:1, nur online (beide Seiten aktiv) |
| Kopplung | NFC einmalig (HCE + Reader Mode, Rollenwechsel). Debug-Fallback per QR/Key-Eingabe (Emulator kann kein NFC zwischen Instanzen) |
| Netzwerk | Rust-Kern (iroh/QUIC, Relay-Fallback), per UniFFI an Kotlin gebunden |
| Inhalte | Text, Bild, Video (max. 60 s) |
| Medien | Keine Vorschau. Einmal ansehen + ein Replay, nur solange Timer läuft |
| Timer | Startet beim Öffnen (Text: beim Ansehen des Verlaufs). Danach sicheres Löschen. Dauer: TODO (Konfigwert, Text/Medien getrennt) |
| Text | Sichtbar bis Ablauf |
| Zustellung | Lokale Queue mit Retry + Postausgang-Screen. Verwerfen nach 1 Monat |
| Kamera | Eigene Kamera (CameraX). Galerie-Import möglich, beim Empfänger als "Galerie" gekennzeichnet |
| Kompression | Bilder skalieren (WebP/JPEG), Video via Media3 Transformer (H.264, reduzierte Auflösung/Bitrate) |
| Schutz | FLAG_SECURE, verschlüsselte DB (SQLCipher), Medien verschlüsselt im internen Speicher, Keys im Keystore, App-Sperre (PIN/Biometrie) am Ende |
| Tests | Echte Geräte Android 15 + 17; Emulator für alles außer NFC |
| minSdk | 30 (wegen Auth-gebundenem Keystore-Schlüssel) |

## Arbeitspakete

1. Setup: Kotlin/Compose, Rust-Workspace, cargo-ndk, UniFFI
2. Fundament: verschlüsselte Room-DB (Kontakt, Nachricht mit openedAt/expiresAt/viewState, Outbox), Schlüsselverwaltung, Ablauf-Worker
3. NFC-Kopplung + Debug-Fallback (TODO später: QR-Code-Fallback für Geräte ohne NFC; Kontakt-Notizfeld gegen gleiche Aliase)
4. Rust-P2P-Kern: Verbindung nur zu bekannten Keys; connect/send/onReceive/status
5. Text-Messaging: Protokoll mit Ack, Retry, Postausgang, Foreground Service
6. Medien: CameraX, Galerie-Kennzeichnung, Kompression, Chunk-Übertragung mit Resume, Einmal-Ansicht + Replay
7. Schutz & Ablauf: FLAG_SECURE überall, Timer-Logik, sicheres Löschen
8. UI: Kontaktliste, Chat, Pairing, Kamera, Postausgang
9. Tests & Härtung: NAT (WLAN/Mobilfunk), Offline/Retry, Ablauflogik, Akku
10. Abschluss: App-Sperre, Signing, Release

## Hintergrundbetrieb (Paket 5)

- Foreground Service mit Typ `remoteMessaging` (Android 14+; im Gegensatz zu `dataSync` ohne Laufzeitlimit), dauerhafte Notification.
- Permissions: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_REMOTE_MESSAGING`, `POST_NOTIFICATIONS` (Laufzeit-Abfrage ab Android 13).
- Akku-Ausnahme: `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` + Nutzer-Dialog. Play-Store-Richtlinie vorab prüfen; Hersteller-Sonderfälle (Samsung, Xiaomi …) manuell testen.
- Nach Neustart kein Empfang bis zum Entsperren (Modell A), daher kein BOOT_COMPLETED-Start nötig.

## Bekannte Grenzen

- FLAG_SECURE verhindert kein Abfotografieren des Bildschirms.
- Auf gerooteten Geräten sind Medien nicht vollständig vor Kopieren schützbar.
