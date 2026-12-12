# TesserApp

Android-App, die ein älteres Android-Gerät (Ziel: **LineageOS 17.1 = Android 10 / API 29, 32-bit ARM**)
als Display-Umgebung für [Tessera](https://github.com/MaxGramser/homeassistant_espscreen) bereitstellt.
Gegenüber Home Assistant gibt sich die App als **ESPHome-Gerät** aus (native API, Port 6053, mDNS `_esphomelib._tcp`).

> **Status: Grundgerüst mit Protokollschicht.** ESPHome-API-Server, mDNS und der Empfänger für Tesseras
> „Protokoll 2" (`screen_message`: hello, begin, page, tile, value, commit, ping) sind angelegt. Es fehlen
> der Kachel-Renderer, die Einstellungs-Entitäten und die Verschlüsselung. Der Code wurde beim Erstellen
> **nicht kompiliert und nicht gegen Home Assistant oder das Add-on getestet**.

## Wie Tessera einen Screen anspricht (aus dem Quellcode)

* Das Add-on findet Screens über Home Assistants Entity-Registry: ESPHome-Gerät mit Text-Entität
  **„Tile settings"** plus Diagnose-Sensoren **„Screen firmware"**, **„Device name"**, **„IP address"**,
  **„Screen layout"** (`1280x800 4x4 160dpi`), **„Screen language"**. Die App stellt genau diese bereit.
* Layouts und Werte gehen als JSON-Text (max. 4096 Byte) in die ESPHome-Action **`screen_message(message)`**,
  die mit Antwort (`supports_response`) aufgerufen wird. Antwort: `status` („Session:…", „Loading tiles",
  „Synced", „Resend needed", „Error: …"), `rev`, Fähigkeits-Flags. Ablauf: `hello` → `begin` → `page`* → `tile`* →
  `commit`, danach `value`/`ping`. Quellen: `screen_manager/app/page_delivery.py` (Sender),
  `components/smart_display/page_receiver.cpp` (Empfänger).

Der Icon-Font `app/src/main/assets/fonts/materialdesignicons-webfont.ttf` stammt aus dem Tessera-Repo (Lizenz: `MDI-LICENSE.txt` daneben).

## Aufbau

| Pfad | Inhalt |
|---|---|
| `app/src/main/proto/api.proto` | Reduzierte ESPHome-API-Definition (Hello, DeviceInfo, Entities, Switch, Services, Ping) |
| `net/FrameCodec.kt` | Klartext-Framing: `0x00 · varint Größe · varint Typ · Payload` |
| `net/ApiConnection.kt` | Nachrichten-Handler pro Verbindung (Hello → DeviceInfo → ListEntities → SubscribeStates …) |
| `net/EspHomeServer.kt` | TCP-Server auf Port 6053 |
| `net/NsdAdvertiser.kt` | mDNS-Ankündigung, damit HA das Gerät findet |
| `net/ScreenProtocol.kt` | Empfänger für Tesseras Protokoll 2 (Session-Lease, Sequenzen, begin/page/tile/value/commit/ping) |
| `net/TesseraProtocol.kt` | Registriert die Action `screen_message` und reicht Aufrufe an `ScreenProtocol` |
| `service/DisplayService.kt` | Foreground-Service (Server + mDNS + Multicast-/Wake-Lock) |
| `service/BootReceiver.kt` | Startet den Service nach dem Booten |
| `ui/MainActivity.kt` | Vollbild; zeigt die Statusseite, bis ein Layout committet ist, dann `DisplayView` |
| `ui/DisplayView.kt` | Titelzeile, Kachelraster einer Seite, Seitenpunkte, Wischen zwischen Seiten |
| `ui/TileView.kt` | Zeichnet eine Kachel (Karte, MDI-Icon, Wert, Name; `screen.clock` als Uhr) |
| `ui/TileModel.kt` | Kachel-JSON → Modell, Platzierung (Slot → Seite/Spalte/Zeile/Spanne), Werttexte je Domäne, Pastellfarben |

Als Beispiel-Entität gibt es einen Schalter „Dark mode". Die App enthält keinen nativen Code und läuft
damit unverändert auf `armeabi-v7a`.

## Bauen

```bash
gradle wrapper --gradle-version 8.9   # einmalig, danach Wrapper-Dateien committen
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Voraussetzungen: JDK 17, Android SDK (Platform 34, Build-Tools 34). Ohne Wrapper funktioniert auch ein
installiertes `gradle` 8.9.

## GitHub Actions (`.github/workflows/android.yml`)

* **Jeder Push / PR:** Unit-Tests + Debug-APK als Build-Artefakt.
  Debug-APKs sind pro CI-Lauf mit einem anderen Schlüssel signiert, ein Update über eine ältere Version
  geht deshalb nur nach Deinstallation.
* **Tag `v*`** (z. B. `v0.1.0`): signiertes Release-APK, wird an ein GitHub Release angehängt.

Einmalig einen Release-Schlüssel anlegen und als Repository-Secrets hinterlegen:

```bash
keytool -genkeypair -v -keystore release.jks -alias tesserapp -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 release.jks     # Ausgabe als Secret ANDROID_KEYSTORE_BASE64
```

Secrets: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.
Den Keystore selbst nicht committen (steht in `.gitignore`).

## Mit Home Assistant ausprobieren

1. App starten, auf der Statusseite stehen Gerätename und `IP:6053`.
2. In Home Assistant: Einstellungen → Geräte & Dienste → ESPHome. Das Gerät sollte automatisch
   auftauchen, sonst „Hinzufügen" und `IP:6053` eintragen.
3. Verbindungsversuche zeigt `adb logcat -s ApiConnection EspHomeServer NsdAdvertiser`.

## Offene Punkte (in dieser Reihenfolge angehen)

1. **Gegen die Realität prüfen.** `api.proto` ist von Hand nachgebaut (Nachrichten-IDs, Feldnummern, u. a.
   `supports_response`, `ExecuteServiceResponse` = 131, Text/TextSensor). Mit `esphome/components/api/api.proto`
   abgleichen. Ebenso `TESSERA_FIRMWARE = "0.75.0"` (das Add-on schaltet Funktionen nach „Screen firmware"
   frei) und die Platzhalter-Grenzen in `ScreenProtocol.grids()`.
2. **Gerät in HA hinzufügen.** Zuerst per Hand (Einstellungen → Geräte & Dienste → ESPHome → `IP:6053`), dann
   prüfen, ob das Add-on den Screen unter „Tile settings" listet und ein erstes `hello` ankommt
   (`adb logcat -s ApiConnection`).
3. **Board bekannt machen.** Das Add-on kennt Boards aus `boards.json`/`boards.yaml` (`docs/ADDING_A_BOARD.md`);
   „Screen board" fehlt hier bewusst, ein unbekanntes Board bekommt vermutlich keine passende Vorschau/Grid-Vorgabe.
   Entweder in Tessera ein Android-Board ergänzen (Pull Request) oder ein vorhandenes Board vortäuschen.
4. **Renderer ausbauen.** Erste Stufe ist da (Raster, Seiten, Karten, Icons, Werttexte für sensor, light, climate, weather, Uhr, Seitenwechsel-Kacheln). Es fehlen: Bedienung (Tippen, Regler, Kartentypen wie Medienplayer, Karte, Energie, Kalender), Top-Bar, Bedside-Uhr, Alarme/Alerts, Bilder, Animationen. Details zum Schema: `DeviceState.layout` enthält die committeten Seiten und Kacheln als rohes JSON. Aufbau der Kacheln:
   `screen_manager/app/core.py` (`state_message`, `extras`), `page_layout.py` (`compile_tiles`). Seiten, Kacheln,
   Karten nativ in Android-Views/Canvas zeichnen (bewusst ohne Compose, damit es auf einem alten 32-bit-Gerät
   schlank bleibt). Beim Tippen auf Kacheln ruft die Firmware HA-Aktionen auf; das Gegenstück
   (`HomeassistantServiceResponse`, Nachricht 35) fehlt noch.
5. **Einstellungen als Entitäten** (Helligkeit, Standby, Nachtzeiten …): `docs/SETTINGS.md`, `SETTING_ENTITIES`.
6. **API-Verschlüsselung (Noise).** Für den Weg über Home Assistant vermutlich nicht nötig (die App meldet
   „keine Verschlüsselung"); die Entwickler-Skripte und das Add-on-Pairing nutzen sie bei Tessera-Geräten.
   Auf API 29 fehlt X25519 im System-Provider, dafür wird BouncyCastle oder Tink gebraucht.
7. **Kiosk-Betrieb.** Nach dem Boot die Activity starten (ab Android 10 nur mit „Über anderen Apps
   einblenden" oder als Home-App), Standby/Helligkeit.
8. **mDNS.** `NsdManager` ist auf Android 10 gelegentlich zickig; Alternative ist JmDNS (reines Java).

## Lizenz

Noch nicht festgelegt, aber: `ScreenProtocol` und die Entity-Namen sind aus dem **AGPL-3.0**-Quellcode von
Tessera abgeleitet. Nimm für TesserApp daher am besten ebenfalls **AGPL-3.0** (oder kläre die Lizenz mit dem
Tessera-Autor), bevor Du veröffentlichst, und füge eine `LICENSE`-Datei hinzu.
