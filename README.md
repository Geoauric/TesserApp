# TesserApp

Android-App, die ein älteres Android-Gerät als Display für [Tessera](https://github.com/MaxGramser/homeassistant_espscreen)
bereitstellt. Gegenüber Home Assistant gibt sich die App als **ESPHome-Gerät** aus (native API, Port 6053,
mDNS `_esphomelib._tcp`). Das Tessera-Add-on erkennt sie als Bildschirm, schickt ihr Layouts und Werte, und die
App zeichnet sie.

Zielgeräte: **LineageOS 17.1 (Android 10, API 29)** und **LineageOS 16.0 (Android 9, API 28)**, jeweils 32-bit ARM;
beide sind getestet.
Die App enthält keinen nativen Code und läuft damit unverändert auf `armeabi-v7a`.

## Stand

Am Gerät geprüft, mit LineageOS 17.1 (Android 10) und LineageOS 16.0 (Android 9):

* Home Assistant entdeckt die App und kann sie als ESPHome-Gerät hinzufügen; der Schalter „Dark mode" wirkt.
* Das Tessera-Add-on listet sie als Bildschirm, Layouts lassen sich senden und werden angezeigt (Uhr in beiden
  zwei Gesichtern der früheren Fassung, Kopfzeile, Seitenwechsel per Wisch, Statusseite, Vollbild, automatische Drehung).
* **Tippen** auf eine Licht-Kachel schaltet das Licht ein und aus.
* **Sensor-Kacheln** mit Verlaufslinie, **Wetter-Kachel** (Tage und Stunden, Zusatzinfos, Niederschlag) und die
  Gesichter der Uhren-Bibliothek (Rim, Dial, Fan, Sun, Wortuhr, LCD und die übrigen).
* Der GitHub-Workflow baut das APK, die Unit-Tests laufen grün.

**Noch nicht am Gerät geprüft:** der Bildschirmschoner, die Tessera-Farben der Kacheln im Dunkelmodus, die Home-Taste, die Sensor-Gesichter „Watch" und „Meter", der Dunkelmodus
nach Tag und Nacht, die Wetter-Karte mit dem Schalter „Täglich | Stündlich", das Datum in der Kopfzeile,
die übrigen Aktionen beim Tippen (Schalter, Szenen, Skripte, Taster, Timer, eigene Aktionen der Kachel), die
Licht-Karte beim langen Druck sowie die Entitäten für Helligkeit, Orientierung, Sensoren, Systemwerte, Standby,
Nachtmodus und „Zurück zu Seite 1" sowie die Flip-Clock (siehe unten).

## Was die App kann

* **Anzeige:** Raster aus Spalten und Zeilen (so wie Tessera es meldet), mehrere Seiten, Kachelgrößen
  (`single`, `wide`, `tall`, `square`, `full`, `CxR`), Pastellfarben, Hell- und Dunkelmodus, MDI-Icons.
* **Kacheln:** Werttexte je Domäne (Sensor mit Einheit, Licht mit Helligkeit in Prozent, Klima, Wetter, sonstige
  Zustände), Verlaufslinie auf Sensor-Kacheln (die 24 Mittelwerte, die Tessera mitschickt), Uhr als klassische
  **Uhr-Kacheln** mit den 14 Gesichtern von Tessera, Einstellung am Gesicht der Kachel im Editor:
  `analog` (Rim: Striche am Kartenrand), `dial` (ruhiges Rund-Zifferblatt, der Tag daneben oder darunter),
  `digital` (Punkte-Anzeige), `stack`, `corner`, `ring`, `fan`, `sun` (Tageslicht auf dem Rand, mit Sonnenauf- und
  -untergang), `words` (Wortuhr, englisch wie bei Tessera), `lcd`, `wander` (wandernde Stunde), `onedot`, `pride` und
  die **Flip-Clock** (`flip`: Stunden und Minuten auf zwei dunklen Blöcken mit Falz, darunter Wochentag und Datum;
  nebeneinander oder gestapelt je nach Form der Kachel). Jedes Gesicht passt sich der Form der Kachel an und nimmt die
  12/24-Stunden-Einstellung von Tessera. Die App meldet dafür `clock_library`; die Schriften sind die des Systems,
  die Maße nach Tesseras Quellcode geschätzt, das Aussehen ist also noch nicht auf Tessera abgeglichen.
  **Sensor-Kacheln** in allen vier Gesichtern: `standard` (Symbol im getönten Kreis und Name oben, darunter der Wert mit der Einheit rechts; auf breiten Kacheln das Symbol
  links, der Name über dem Wert und die Verlaufslinie in der anderen Hälfte), `watch` (großes Symbol im getönten Kreis und Name
  oben, darunter der Wert so groß wie der Rest der Kachel erlaubt, die Einheit klein rechts), `graph` (Verlaufslinie mit Fläche, die Tessera mitschickt) und `meter` (Messuhr, `docs/METER.md`):
  als Ring (offen nach unten, das Symbol in der Mitte), Lineal (Zeiger über einer Skala) oder Balken (schmale
  Zellen); mit Bereich, Zellen (`segments`), Farben und Schwellen, die Farbe nach dem Wert.
  **Wetter-Kachel** mit Vorhersage: in den Kachel-Einstellungen „Vorhersage" (Tage) oder „Stündlich" (Stunden) wählen.
  Das Wetter jetzt (Symbol im getönten Kreis, Temperatur, Zustand in Worten, deutsch auf einem deutschen Gerät) steht bei einer breiten
  Kachel links, sonst oben; daneben bzw. darunter bis zu fünf Spalten mit Zeit oder Wochentag, Wettersymbol, Höchst-
  temperatur und darunter Tiefsttemperatur (Tage) oder Regenwahrscheinlichkeit ab 30 % (Stunden). Passen keine zwei
  Spalten hin, bleibt die kompakte Kachel. Wo Home Assistant sie liefert, stehen **Luftfeuchte, Luftdruck und Wind**
  rechts neben dem Wetter jetzt, und unter jeder Spalte steht die **Niederschlagswahrscheinlichkeit** (bei Stunden
  immer, bei Tagen ab 30 %), ersatzweise die Regenmenge. Bei wenig Höhe entfällt zuerst die Regenzeile, dann die
  Tiefsttemperatur.
  Ein Tipp auf eine Wetter-Kachel öffnet die **Wetter-Karte**: das Wetter jetzt mit Gefühlt, Luftfeuchte, Wind und
  Druck, dazu der Schalter „Täglich | Stündlich" (nur lokal, wie in der Tessera-Firmware; es geht nichts an Home
  Assistant). Täglich zeigt die Tage als Zeilen mit dem Temperaturbereich auf einer gemeinsamen Skala, stündlich die
  Temperatur als Linie mit Uhrzeit und Wettersymbol. Schließen mit dem Kreuz, einem Tipp daneben oder der Zurück-Taste.
* **Kopfzeile:** links Tesseras Zeichen als Home-Taste (vier farbige Quadrate, wenn die Seite `home_control` hat; ein Tipp
  führt zur Startseite), dann der Titel der Seite sowie Uhrzeit und Datum, wenn Tessera sie für die Seite vorsieht.
* **Live-Updates:** Zustandsänderungen aus Home Assistant (`state`, `value`) werden eingearbeitet, ohne das Layout
  neu zu laden.
* **Tippen:** Siehe unten. Ein **langer Druck auf eine Licht-Kachel** öffnet die Licht-Karte: Ein-/Aus-Taste, Helligkeit
  als Schieber (höchstens vier Befehle pro Sekunde beim Ziehen, ein letzter beim Loslassen) und, wo das Licht eine
  Farbtemperatur hat, ein zweiter Schieber dafür. Ohne Helligkeit (reines An/Aus) gibt es nur die Taste. Home
  Assistants Antworten rutschen den Schieber unter dem Finger nicht zurück. Farbwahl fehlt noch.
* **Bildschirmschoner** (`docs/SCREENSAVER.md`): Im Standby zeigt die App, was Tessera dafür vorgibt: die **Uhr**
  (digital oder eines der Gesichter: Glass, Classic, Bauhaus und die der Uhren-Bibliothek, mit Zahlen, Sekunden- und
  Minutenzeiger nach der Einstellung und Hell/Dunkel), das **Cover** der laufenden Musik, eine **Kamera** (alle 15 Sekunden
  neu) oder die **Fotos**. Ein Tipp beendet ihn; er weckt nur. Bilder holt die App wie die Firmware: sie fragt über das
  Ereignis `esphome.screen_camera`, das Add-on antwortet mit einem Link, die App lädt das Bild (JPEG oder BMP).
  Dafür gibt die App sich als das Board `tab5` aus (siehe unten). Tasten im Bildschirmschoner (`saver_keys`) und
  Einträge unter der Uhr (`saver_items`) fehlen noch.
* **Dunkelmodus nach Tag und Nacht:** Mit „Auto dark mode" an (Vorgabe) folgt das Aussehen dem Nachtfenster
  („Night starts" bis „Night ends"): nachts dunkel, tags hell. Mit „Auto dark mode" aus gilt der Schalter „Dark mode".
  Schaltest du „Dark mode" von Hand, geht „Auto dark mode" aus, die Wahl bleibt also stehen.
* **Standby, Nacht, Zurück zu Seite 1:** Nach der eingestellten Zeit ohne Berührung dimmt der Bildschirm auf die
  Standby-Helligkeit; die erste Berührung weckt ihn nur, trifft also keine Kachel. Im Nachtfenster gilt die
  Nacht-Helligkeit (das Fenster darf über Mitternacht gehen). Nach der eingestellten Zeit geht die Anzeige auf Seite 1
  zurück und schließt offene Karten; auf Wunsch auch beim Standby. Alles über Entitäten einstellbar. Die Vorgaben sind
  Tesseras: Standby nach 10 Minuten auf 20 %, Nacht 22:00–07:00 auf 10 %, zurück nach 2 Minuten.
* **Bedienung:** Wischen nach links oder rechts wechselt die Seite, auch vom leeren Hintergrund aus. Die Seitenpunkte
  schweben halbtransparent über den Kacheln, erscheinen bei jeder Berührung und verschwinden nach fünf Sekunden ohne
  Berührung wieder; sie belegen keinen eigenen Platz. Auf der ersten
  Seite öffnet ein Wisch nach rechts die **Statusseite** (Version mit Commit, Gerätename, `IP:6053`, Verbindungen,
  Status von „Tile settings", Raster, Bildschirmgröße). Ein Wisch nach links oder ein Tippen führt zurück.
  Bevor ein Layout angekommen ist, ist die Statusseite die einzige Seite.
* **Vollbild:** Status- und Navigationsleiste sind ausgeblendet (immersiv), die Anzeige nutzt den ganzen Bildschirm ohne
  reservierten Streifen. Wischen vom Rand blendet die Leisten kurz ein.
* **Betrieb:** Foreground-Service (Server, mDNS, Wake- und Multicast-Lock), Start nach dem Booten, Bildschirm bleibt an,
  Drehung des Geräts wird übernommen.

## Wie Tessera einen Screen anspricht (aus dem Tessera-Quellcode)

* Das Add-on findet Screens über Home Assistants Entity-Registry: ESPHome-Gerät mit Text-Entität
  **„Tile settings"** plus Diagnose-Sensoren **„Screen firmware"**, **„Device name"**, **„IP address"**,
  **„Screen layout"** (`1280x800 4x4 160dpi`), **„Screen language"**. Die App stellt genau diese bereit.
* Layouts und Werte gehen als JSON-Text (max. 4096 Byte) in die ESPHome-Action **`screen_message(message)`**,
  die mit Antwort (`supports_response`) aufgerufen wird. Ablauf: `hello` → `begin` → `page`* → `tile`* → `commit`,
  danach `state`, `value`, `bar`, `ping`. Quellen: `screen_manager/app/page_delivery.py` (Sender),
  `components/smart_display/page_receiver.cpp` (Empfänger).
* **Jede Antwort** muss die Felder `request`, `session`, `seq` und `rev` des Pakets zurückgeben und mit `applied`
  sagen, ob das Layout aktiv ist. Fehlt etwas, wertet das Add-on den Versand als gescheitert und wiederholt ihn
  endlos. `ScreenProtocol` setzt das um und folgt der Firmware: ein neues `hello` lässt ein aktives Layout stehen,
  pro Sitzung gibt es ein `begin`, ein `begin` mit gleicher Revision wird als „unverändert" beantwortet.
* Das `hello` nennt, was der Bildschirm zeichnen kann (`features`). Der Editor bietet mehr an, als er sendet: Eine
  Wetter-Kachel mit „Stündlich" bekommt nur dann `display: hourly`, wenn der Bildschirm `weather_hours` meldet, sonst
  schickt das Add-on `forecast` (`catalogue/weather.yaml`, `catalogue.drawn_display`). TesserApp meldet
  `weather_hours`. Weitere Features (z. B. `weather_week`) erst melden, wenn die App sie zeichnet.
* Eine `state`-Nachricht nach dem `commit` enthält keine Optionen. Die Kachel behält deshalb ihre Optionen
  (Größe, Gesicht der Uhr, ...) und ihren Platz.

## Tippen

Ein kurzer Tipp folgt den Regeln der Tessera-Firmware (`tile_controls::tap_route`):

| Kachel | Aktion |
|---|---|
| Licht, Schalter, `input_boolean`, Lüfter, Automation | `turn_on` oder `turn_off` nach dem gezeigten Zustand (nie `toggle`) |
| Szene, Skript | `turn_on` |
| Taster | `press` |
| Timer | `pause` oder `start` |
| „Umschalten" eingestellt | `<domain>.toggle`, bei schaltbaren Domänen wie oben |
| „Aktion ausführen" eingestellt | die eigene Aktion der Kachel |
| Wetter | öffnet die Wetter-Karte (kein Aufruf an Home Assistant) |
| `tap: none`, Sensoren und Kacheln, die ein Panel öffnen (Schloss, Rollladen, Media, Klima, ...) | nichts |

Die App sendet die Aktion als ESPHome-Nachricht 35 an Home Assistant. Danach meldet das Add-on den neuen Zustand
zurück, und die Kachel zeichnet sich neu (eine sofortige Anzeige gibt es noch nicht).

> **Voraussetzung in Home Assistant:** Für das Gerät muss die Option **„Allow the device to perform Home Assistant
> actions"** aktiv sein (Einstellungen → Geräte & Dienste → ESPHome → Gerät → Konfigurieren). Sonst lehnt Home
> Assistant die Aktionen ab.

## Entitäten in Home Assistant

Neben den Entitäten, die Tessera zum Erkennen braucht („Tile settings", „Screen firmware", „Device name",
„IP address", „Screen layout", „Screen language") und dem Schalter „Dark mode" bietet die App an:

| Entität | Art | Bedeutung |
|---|---|---|
| Normal brightness | Zahl 1–100 % (Konfiguration) | Bildschirmhelligkeit setzen; ohne Vorgabe zeigt sie die des Systems. Name wie bei Tessera. |
| Auto standby, Standby after, Standby brightness | Schalter, Zahl (s), Zahl (%) (Konfiguration) | Standby: nach wie vielen Sekunden ohne Berührung auf welche Helligkeit. |
| Night mode, Night starts, Night ends, Night brightness | Schalter, Zeit, Zeit, Zahl (%) (Konfiguration) | Nachtfenster und seine Helligkeit. |
| Back to page 1, Back to page 1 after, Back to page 1 on standby | Schalter, Zahl (s), Schalter (Konfiguration) | Rückkehr auf Seite 1 nach Ruhe bzw. beim Standby. |
| Auto dark mode | Schalter (Konfiguration) | an: das Aussehen folgt dem Nachtfenster; aus: der Schalter „Dark mode" gilt. |
| Screen orientation | Auswahl Auto / Portrait / Landscape (Konfiguration) | Drehung festlegen; Auto überlässt sie Sensor und System. |
| Screen rotation | Text (Diagnose) | aktuelle Drehung: 0°, 90°, 180°, 270°. |
| Ambient light | Sensor, lx | Umgebungshelligkeit; nur mit Lichtsensor. |
| Device position | Text | Lage: Face up, Face down, Top edge up/down, Left/Right edge down, Tilted; nur mit Beschleunigungssensor. |
| Acceleration X / Y / Z | Sensoren, m/s² (in Home Assistant zunächst aus) | gefilterte Beschleunigung samt Schwerkraft. |
| CPU load | Sensor, % (Diagnose) | aus `/proc/stat`; Android 8+ sperrt die Datei oft, dann steht die Load Average des Systems (auf die Kerne umgerechnet) dafür. |
| CPU temperature | Sensor, °C (Diagnose) | aus `/sys/class/thermal`; nur wo lesbar. |
| Battery level, Battery temperature, Battery status | Sensor, Sensor, Text | nur auf Geräten mit Akku. |
| Memory free | Sensor, MB (Diagnose) | freier Arbeitsspeicher. |
| Storage free | Sensor, GB (Diagnose) | freier interner Speicher. |

Diese Namen sind die der Tessera-Einstellungen (`SETTING_ENTITIES`). Sobald eine davon (`Night mode`, `Night starts`,
`Night ends`, `Back to page 1`) existiert, behandelt das Add-on die Einstellungen des Bildschirms als seine eigenen:
es schreibt und liest sie über diese Entitäten und schickt sie nicht mehr im Layout. Einstellungen ohne Entität
(Seitenwischen, Seitenknöpfe, Schleife, Home-Knopf) verwaltet es dann nicht.

Die Werte der Sensoren werden gedrosselt gemeldet (Licht und Beschleunigung nur bei spürbarer Änderung, Systemwerte
alle 15 Sekunden), damit Home Assistants Datenbank nicht überläuft. Helligkeit und Orientierung bleiben über
Neustarts erhalten. „Screen layout" und „IP address" werden nach einer Drehung oder einem Netzwechsel nachgeführt.

## Features im `hello`

Das `hello` der App nennt, was der Bildschirm zeichnen kann (`features`). Das Add-on sendet nur, was dort steht:
ohne `weather_hours` wird aus „Stündlich" ein „Vorhersage". Gemeldet werden `weather_hours`, `clock_library`, `clock_faces`, `screensaver`, `pictures` und `saver_photos`. Die Firmware nennt rund
vierzig weitere; die interessanten für TesserApp (Quelle: `packages/core.yaml`):

| Feature | Was sich ändert | Aufwand |
|---|---|---|
| `short_values` | Ein Sensor sendet nur den neuen Wert (`op: value`); die App versteht das schon. | klein |
| `weather_week` | 48 Stunden und mehr Tage statt 8 und 5; die App liest beide Formate. | klein |
| `battery`, `bar_status` | Akku-, WLAN- und Verbindungs-Symbol in der Kopfzeile. | klein |
| `button` | Tasten-Kachel mit Tipp und langem Druck, meldet das Ereignis `esphome.screen_button`. | mittel |
| `light_presets`, `text_card`, `todo_card`, `text_edit` | weitere Karten und Kacheln. | mittel |
| `saver_keys`, `saver_items`, `saver_menu` | Tasten im Bildschirmschoner, Einträge unter der Uhr, das Menü darin. | mittel |
| `live`, `doorbell`, `call`, `sounds` | Kamera live, Türklingel, Gespräche, Töne. | groß |
| `plugins`, `sections` | Plugin-Kacheln, Abschnitte auf Seiten. | groß |

## Aufbau

| Pfad | Inhalt |
|---|---|
| `app/src/main/proto/api.proto` | Reduzierte ESPHome-API (Hello, DeviceInfo, Entitäten, Services mit Antwort, Aktionen an HA) |
| `net/FrameCodec.kt`, `net/MessageType.kt`, `net/Fnv.kt` | Klartext-Framing, Nachrichten-IDs, FNV-Schlüssel |
| `net/ApiConnection.kt` | Nachrichten-Handler pro Verbindung (Hello, Entitäten, Zustände, Services, Aktionen) |
| `net/EspHomeServer.kt`, `net/NsdAdvertiser.kt` | TCP-Server auf Port 6053, mDNS-Ankündigung |
| `net/ScreenProtocol.kt` | Empfänger für Tesseras Protokoll 2 (Sitzung, Sequenzen, begin/page/tile/state/value/commit/ping) |
| `net/TesseraProtocol.kt` | Action `screen_message`, Protokollzeilen für die Fehlersuche |
| `net/HaActions.kt` | Weg zu Home Assistant: Aktionen von der Oberfläche an die verbundenen Clients |
| `device/` | Gerätename und MAC, gemeinsamer Zustand (Layout, Raster, Status) |
| `service/` | Foreground-Service, Start nach dem Booten |
| `ui/MainActivity.kt` | Vollbild, Statusseite, Wisch zwischen Statusseite und Anzeige |
| `ui/DisplayView.kt` | Kopfzeile, Kachelraster einer Seite, Seitenpunkte, Wischen |
| `ui/TileView.kt` | Zeichnet eine Kachel (Karte, Icon, Wert, Verlauf, Uhr, Druck-Rückmeldung) |
| `ui/TileModel.kt`, `ui/ClockFace.kt` | Kachel-JSON, Platzierung, Werttexte, Farben, Uhr- und Verlaufs-Geometrie |
| `net/Entities.kt` | Entitäten für Helligkeit, Orientierung, Sensoren und Systemwerte (Zahl, Auswahl, Sensor, Text) |
| `device/SensorHub.kt`, `device/SystemStats.kt`, `device/Motion.kt`, `device/DeviceSettings.kt` | Licht- und Beschleunigungssensor, CPU/Akku/Speicher, Lage, Drosselung, gespeicherte Einstellungen |
| `ui/LightModel.kt`, `ui/LightCardView.kt` | Licht-Karte beim langen Druck: Taste, Helligkeits- und Farbtemperatur-Schieber |
| `device/Power.kt` | Nachtfenster, Helligkeit nach Tag/Nacht/Standby, Ruhezeit (rein, getestet) |
| `ui/ClockFaces.kt`, `ui/ClockGeometry.kt` | Die 13 Gesichter der Uhren-Bibliothek, gezeichnet in die Karte; Geometrie, Punkte- und Segmentmuster, Wortuhr (rein, getestet) |
| `ui/Weather.kt` | Vorhersage aus den Extras der Kachel (Stunden, Tage), Wettersymbole und -worte, Spaltenzahl |
| `ui/WeatherCardView.kt` | Wetter-Karte mit Schalter Täglich/Stündlich, Tageszeilen und Stundenlinie |
| `ui/TapRoute.kt` | Was ein Tipp auf eine Kachel auslöst |
| `tools/make_icon.py` | Erzeugt das App-Icon (Würfel im Würfel in Perspektive); Vorschau braucht Pillow |
| `app/debug.keystore` | Fester Debug-Schlüssel, siehe unten |

Der Icon-Font `app/src/main/assets/fonts/materialdesignicons-webfont.ttf` stammt aus dem Tessera-Repo (Lizenz:
`MDI-LICENSE.txt` daneben). Das App-Icon ist eigene Zeichnung.

## Bauen

```bash
gradle wrapper --gradle-version 8.9   # einmalig, danach Wrapper-Dateien committen
./gradlew :app:testDebugUnitTest :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Voraussetzungen: JDK 17, Android SDK (Platform 34, Build-Tools 34). Ohne Wrapper funktioniert auch ein
installiertes `gradle` 8.9. `minSdk` ist 28, `targetSdk` 29 (App wird nur seitengeladen).

## GitHub Actions (`.github/workflows/android.yml`)

* **Jeder Push und jeder Pull Request:** Debug-APK bauen und als Artefakt `TesserApp-debug` hochladen, danach die
  Unit-Tests. Ein roter Test verhindert das APK nicht. Die Testergebnisse stehen auf der Zusammenfassungsseite des
  Laufs; bei einem Fehlschlag gibt es zusätzlich den Testbericht als Artefakt `TesserApp-test-report`.
* **Tag `v*`** (z. B. `v0.1.0`): signiertes Release-APK, wird an ein GitHub Release angehängt.
* Das Debug-APK wird immer mit dem eingecheckten `app/debug.keystore` signiert (er schützt nichts und ist nur für
  Test-Builds gedacht). Dadurch lassen sich Builds mit `adb install -r` aktualisieren, ohne Deinstallation und ohne
  neue Gerätekennung.

Für Releases einmalig einen Schlüssel anlegen und als Repository-Secrets hinterlegen:

```bash
keytool -genkeypair -v -keystore release.jks -alias tesserapp -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 release.jks     # Ausgabe als Secret ANDROID_KEYSTORE_BASE64
```

Secrets: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.
Eigene Keystores gehören nicht ins Repo (`*.jks` und `*.keystore` stehen in `.gitignore`).

## Mit Home Assistant ausprobieren

1. App starten; die Statusseite zeigt Gerätename und `IP:6053`.
2. In Home Assistant: Einstellungen → Geräte & Dienste → ESPHome. Das Gerät sollte automatisch auftauchen, sonst
   „Hinzufügen" und `IP:6053` eintragen. Schlüssel (Verschlüsselung) gibt es nicht.
3. Option „Allow the device to perform Home Assistant actions" einschalten (für das Tippen).
4. Im Tessera-Add-on erscheint der Bildschirm; Layout anlegen und senden.
5. Fehlersuche: `adb logcat -s DisplayService TesseraProtocol ApiConnection EspHomeServer NsdAdvertiser HaActions DisplayView`
   (`TesseraProtocol` schreibt jede Nachricht samt Inhalt, `HaActions` jede Aktion an Home Assistant).

Die Statusseite meldet als „Screen firmware" `0.75.0`. Das Add-on bietet deshalb unter Einstellungen → Updates ein
Firmware-Update für den Bildschirm an. Es gibt nichts zu flashen; nicht ausführen.

## Bekannte Einschränkungen und offene Punkte

1. **Detailansichten und Panels.** Farbwahl in der Licht-Karte, Detailkarten außer Wetter und Licht, Kacheln, die ein
   Panel öffnen (Schlösser, Rollläden, Media, Klima), sowie Kartentypen wie Medienplayer, Karte, Energie, Kalender.
2. **Sofortige Anzeige beim Tippen** (die Firmware zeigt den neuen Wert vor der Antwort von Home Assistant, siehe
   `docs/OPTIMISTIC.md`).
3. **Uhr: Feinschliff und der Rest.** Die Gesichter sind nach dem Quellcode der Firmware gebaut, aber nicht auf der Optik
   abgeglichen (Schriften, Abstände, Größenstufen). Die Wortuhr kennt nur Englisch (Tessera: Niederländisch auf einem
   niederländischen Bildschirm, sonst auch Englisch). Es fehlen die analoge Uhr in der Kopfzeile, die Bedside-Uhr,
   Alarme, Türklingel, Kamera live, Töne und Animationen.
4. **Weitere Einstellungen als Entitäten** (Seitenwischen, Seitenknöpfe, Schleife, Home-Knopf): `docs/SETTINGS.md`.
   Dafür fehlen die Bedienelemente (Seitenleiste mit Zurück/Weiter, Home-Knopf). Standby, Nacht und Helligkeit gibt es.
   Den Bildschirmschoner gibt es; ihm fehlen Tasten, Einträge unter der Uhr und das Menü (siehe Features).
5. **Board.** Das Add-on liefert Bilder nur an Boards, die es in `boards.json` (`BOXES`) kennt; ohne Board stand im Editor
   „Dieser Bildschirm hat keinen Speicher für Bilder", obwohl das Gerät genug hat. Deshalb meldet die App das Board
   **`tab5`** (`ApiConnection.BOARD`). Größe, Raster und Features, die der Bildschirm selbst meldet, gelten weiter vor dem
   Board; Standby, Dimmen und Bilder gelten für `tab5`. Wer ein anderes bekanntes Board vorzieht, ändert die Konstante.
   Sauberer wäre ein eigener Eintrag für Android in Tessera (`docs/ADDING_A_BOARD.md`).
6. **Firmware-Version.** Gemeldet wird `0.75.0` (Stand, nach dem das Protokoll gebaut wurde); Tessera ist inzwischen
   bei 0.77.0. Neue Felder oder Operationen seit 0.75 sind nicht verglichen.
7. **`api.proto` ist von Hand nachgebaut.** Nachrichten-IDs und Feldnummern stimmen für alles, was bisher getestet
   wurde. Die neuesten Teile (Sensor, Zahl, Auswahl, Zeit; Aktionen an HA) mit `esphome/components/api/api.proto`
   abgleichen, falls eine Entität in Home Assistant falsch erscheint.
8. **API-Verschlüsselung (Noise).** Für den Weg über Home Assistant bisher nicht nötig (die App meldet „keine
   Verschlüsselung"). Auf API 28/29 fehlt X25519 im System-Provider; dafür bräuchte es BouncyCastle oder Tink.
9. **Kiosk-Betrieb.** Nach dem Booten startet nur der Dienst; die Anzeige selbst zu starten geht ab Android 10 nur
   mit „Über anderen Apps einblenden" oder als Home-App. Auf Android 9 sollte die Akku-Optimierung für die App aus sein.
10. **mDNS.** `NsdManager` kann auf Android 9 und 10 gelegentlich zickig sein; trägt Home Assistant das Gerät nicht von
    selbst ein, `IP:6053` von Hand eintragen. Alternative ist JmDNS (reines Java).
11. **Android 8 und älter.** `minSdk` 26 sollte ohne Codeänderung gehen (ungeprüft); darunter braucht es Fallback-Icons
    und einen anderen Weg für Benachrichtigung und Dienst.

## Lizenz

TesserApp steht unter der **GNU Affero General Public License v3.0** (AGPL-3.0), siehe [`LICENSE`](LICENSE).
Grund: `ScreenProtocol`, `TapRoute` und die Namen der Entitäten sind aus dem AGPL-3.0-Quellcode von
[Tessera](https://github.com/MaxGramser/homeassistant_espscreen) abgeleitet. Der Icon-Font Material Design Icons
liegt unter eigener Lizenz (`app/src/main/assets/fonts/MDI-LICENSE.txt`).
