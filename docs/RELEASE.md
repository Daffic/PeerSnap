# Release

## Signieren

Signierdaten liegen nie im Repository (`keystore.properties`, `*.jks`, `*.keystore` stehen in `.gitignore`).

1. Upload-Schlüssel einmalig erzeugen (an einem sicheren Ort ablegen, mindestens zwei Sicherungen):

   ```
   keytool -genkeypair -v -keystore peersnap-upload.jks -alias peersnap -keyalg RSA -keysize 4096 -validity 10000
   ```

2. Im Projektstamm `keystore.properties` anlegen:

   ```
   storeFile=../peersnap-upload.jks
   storePassword=...
   keyAlias=peersnap
   keyPassword=...
   ```

3. `./gradlew :app:bundleRelease` (Play Store, AAB) bzw. `:app:assembleRelease` (APK).

Ohne `keystore.properties` entsteht ein **unsigniertes** Release-APK. Es gibt bewusst keinen Rückfall auf den Debug-Schlüssel.
Für Play App Signing den Upload-Schlüssel in der Play Console registrieren; der eigentliche App-Schlüssel liegt dann bei Google.

## R8 / Verkleinern

`optimization.enable = true`, Regeln in `app/proguard-rules.pro` (JNA/UniFFI, SQLCipher, Tink). Ein Release-Build (mit Debug-Schlüssel signiert) lief auf dem Emulator: Start, Entsperren, Node-Start und Hintergrunddienst ohne Absturz.
Vor jeder Veröffentlichung auf einem echten Gerät durchspielen: Pairing (NFC und QR), Text, Foto, Video senden und ansehen, App-Sperre, Neustart. R8 verändert Reflection-Zugriffe, Fehler zeigen sich oft erst zur Laufzeit.

## Play-Richtlinien (Stand der Recherche, vor Einreichung gegenprüfen)

- **Foreground-Service-Typ `remoteMessaging`**: Bei Ziel-SDK 34+ ist eine Deklaration in der Play Console nötig (App-Inhalte): je Typ Beschreibung der Funktion und Auswirkung für Nutzer, falls der Dienst blockiert würde. Die genaue Auswahl für `remoteMessaging` in der Console prüfen. Quelle: [Hilfe-Artikel](https://support.google.com/googleplay/android-developer/answer/13392821).
- **`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`**: eingeschränkte Berechtigung. Messenger-Apps zählen laut Sekundärquellen zu den zulässigen Fällen, die offizielle Liste konnte nicht gelesen werden. Fallback ohne die Berechtigung: Nutzer zur Akku-Einstellung leiten (`ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`). Vor Einreichung die Richtlinie "Berechtigungen und APIs, die auf vertrauliche Informationen zugreifen" lesen.
- **Relay-Server**: Der P2P-Kern nutzt iroh; wenn Relay-Server der iroh-Betreiber verwendet werden, im Datenschutz-Formular und in der Datenschutzerklärung nennen (Metadaten wie IP-Adressen und Schlüssel, keine Inhalte).
- **Datensicherheit-Formular**: Keine Konten, kein Server der App; Daten bleiben auf dem Gerät. Kamera, Mikrofon, Benachrichtigungen werden nur lokal genutzt.
- **Boot-Empfänger**: dient nur der Benachrichtigung "Bitte entsperren" nach Neustart (Empfang erst nach dem Entsperren, Modell A).
