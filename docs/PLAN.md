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
| Timer | Startet beim Öffnen (Text: beim Ansehen des Verlaufs). Danach sicheres Löschen. Eine gemeinsame Dauer pro Chat für Text und Medien (Standard 24 h, vom Sender bestimmt) |
| Text | Sichtbar bis Ablauf |
| Zustellung | Lokale Queue mit Retry + Postausgang-Screen. Verwerfen nach 1 Monat |
| Kamera | Eigene Kamera (CameraX). Galerie-Import möglich, beim Empfänger als "Galerie" gekennzeichnet |
| Kompression | Bilder: 1920 px lange Seite, WebP lossy q80. Video: Media3 Transformer, 720p, H.264, ca. 2 Mbit/s, max. 60 s |
| Eigene Kopie | Sender sieht gesendete Medien nicht erneut. Datei wird nach Zustellung beim Sender gelöscht, es bleibt nur der Status |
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
9. Tests & Härtung: NAT (WLAN/Mobilfunk: auf echten Geräten getestet, ok), Offline/Retry, Ablauflogik, Akku; Sperr-/Reset-Bildschirm im App-Stil (erledigt)
10. Abschluss: App-Sperre (erledigt, Zeit einstellbar, Standard bei jedem Öffnen), Signing und R8 (erledigt, siehe docs/RELEASE.md), Play-Richtlinien (Recherche in docs/RELEASE.md, vor Einreichung gegenprüfen)

## Paket 6: Medien (Teilschritte)

Übertragung: `MediaOffer` (Art, Quelle, Größe, SHA-256, TTL; deren `message_id` ist die Medien-ID) gefolgt von `MediaChunk` (media_id, offset, data), je Chunk ein Stream mit Ack (max. 256 KiB, Protokollgrenze 1 MiB, Medium max. 64 MiB).
Resume: Der Sender merkt sich den zuletzt bestätigten Offset. Chunks mit bereits vorhandenem Offset werden als Duplikat bestätigt, Chunks mit Lücke abgelehnt (Sender beginnt dann neu bei 0, z. B. nach Prozess-Tod des Empfängers). Der Empfänger prüft am Ende die SHA-256.

1. Protokoll: Envelope um MediaOffer/MediaChunk erweitern (Rust, Golden-Tests)
2. Empfang: Chunks entgegennehmen, verschlüsselt speichern (EncryptedMediaStore), Prüfsumme, Message-Zeile erst bei Vollständigkeit (DB v4)
3. Senden: Medien-Postausgang mit Offset, Resume, Datei nach Zustellung löschen
4. Kompression: Bild (Skalieren, WebP), Video (Media3 Transformer)
5. Aufnahme: CameraX (Foto, Video max. 60 s), Galerie-Import mit Kennzeichnung
6. Ansicht: Einmal + ein Replay, Wiedergabe ohne Klartextdatei, FLAG_SECURE

## Paket 8: UI (Teilschritte)

Design: modern, schlicht, Glas-Optik (Unschärfe + Tönung + heller Rand, Haze), Referenz Snapchat/Apple. Dunkel als Hauptmodus, eigene Farben statt Dynamic Color. Animationen: federnde Druck-Effekte, Slide/Fade zwischen Screens, `animateItem` in Listen.

1. Fundament: Theme, Glas-Modifier, Shell mit Tabs (Chats, Einstellungen), Chatliste, Chat mit Blasen, Pairing-Sheet (Auswahl NFC/QR) — erledigt
2. QR-Pairing: eigenen Key als QR zeigen, scannen (CameraX + ZXing), Alias vergeben — erledigt. Beide Seiten scannen jeweils den Code der anderen; der eigene Code ist durch FLAG_SECURE nicht als Screenshot teilbar
3. Einstellungen ausbauen: Timer pro Chat (Chat-Menü → Timer, 1 h bis 7 Tage, "Standard" = 24 h; gilt nur für neue Nachrichten) — erledigt; Kontaktdetails (Alias ändern, Notiz, Verifiziert-Status; DB v5) — erledigt; Postausgang-Ansicht im Einstellungs-Tab (nur Anzeige) — erledigt
4. Feinschliff — erledigt: Medienansicht übersteht Drehen (configChanges), Inhaltsbreite 640 dp auf Tablets/Querformat, Screenreader-Texte (Chatzeilen, Blasen), 48-dp-Touchflächen. Offen: Animationen nach Gerätetest nachjustieren

Regel: Eingehende Nachrichten, die 30 Tage ungeöffnet bleiben, werden verworfen (Empfänger wie Sender).

## Hintergrundbetrieb (Paket 5)

- Foreground Service mit Typ `remoteMessaging` (Android 14+; im Gegensatz zu `dataSync` ohne Laufzeitlimit), dauerhafte Notification.
- Permissions: `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_REMOTE_MESSAGING`, `POST_NOTIFICATIONS` (Laufzeit-Abfrage ab Android 13).
- Akku-Ausnahme: `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` + Nutzer-Dialog. Play-Store-Richtlinie vorab prüfen; Hersteller-Sonderfälle (Samsung, Xiaomi …) manuell testen.
- Nach Neustart kein Empfang bis zum Entsperren (Modell A), daher kein BOOT_COMPLETED-Start nötig.

## Bekannte Grenzen

- FLAG_SECURE verhindert kein Abfotografieren des Bildschirms.
- Auf gerooteten Geräten sind Medien nicht vollständig vor Kopieren schützbar.

## Vermerke für später

- Erledigt: Benachrichtigungen erscheinen jetzt oben am Bildschirm (Kanal `messages_v2`, Wichtigkeit hoch; der alte Kanal wird entfernt). Der Inhalt bleibt weiterhin generisch.
- Erledigt: Nachrichtentext lässt sich markieren und kopieren, http/https-Links sind anklickbar.
