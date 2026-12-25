# WiFi Diag 3D

<p>
  <a href="README.md">🇬🇧 English</a> &nbsp;|&nbsp;
  <strong>🇩🇪 Deutsch</strong> &nbsp;|&nbsp;
  <a href="README.pl.md">🇵🇱 Polski</a>
</p>

**100 % passives Bildungs- und Diagnosesystem zur Lokalisierung und Visualisierung von WLAN- (2,4 / 5 GHz) und BLE-Signalen in 2D / 3D — mit rotierender Kompassrose, GPS-Höhe (`m ü. M.`) und integriertem Grundriss- & Foto-Pin-Editor.**

Das Projekt besteht aus zwei Teilen:
- **`server/`** — Schlankes **Python/Flask + SQLite 3** Web-Dashboard für **Orange Pi / Raspberry Pi / beliebigen Linux-Rechner** (optional mit USB-WLAN-Adapter im Monitor-Modus `AR9271` für Client- und `airodump-ng`-Auswertung).
- **`android-node/`** — Android-Sensor-App (**DroidTriangulator**, Kotlin + Jetpack Compose) für **separate, dedizierte Smartphones**, die als stationäre RF-Knoten arbeiten (WLAN + BLE + Akku + GPS/Höhe ü. M./Barometer/Kompass/RTT).

> ⚠️ **Passiv & zu Bildungszwecken:** Das System **hört ausschließlich passiv mit** (Beacons und BLE-Advertisements). Es führt **keine** Angriffe, Frame-Injections, Deauthentifizierungen oder Verbindungsversuche zu fremden Netzen durch.

---

## 🛠️ Benötigte Hardware & Antenne (bitte zuerst lesen!)

Wähle eines von zwei Setups für verlässliche Messwerte:

### Variante A — Basis (nur Smartphones, ohne USB-Adapter)
- **Server:** Orange Pi / Raspberry Pi / älterer Linux-Laptop (Python 3.10+, Flask) im selben WLAN/LAN.
- **Separate Android-Smartphones (Messknoten):** mindestens **2 Telefone** (`2-NODE`-Modus mit Distanzkreisen), empfohlen **3–4 separate Telefone** (`2D`-Trilateration, bei unterschiedlichen `Z`-Höhen auch **`3D`**).
  - Android 8.0+ (API 26+) mit aktiviertem WLAN, Bluetooth und Standort.
  - **Dauerstrom** (USB-Netzteil oder Powerbank) — Hintergrund-Scans belasten den Akku.
  - Nutze nicht dein Alltags-Handy in der Hosentasche — die Knoten müssen **ruhig** in verschiedenen Ecken und idealerweise auf unterschiedlichen Höhen stehen (z. B. `0,2 m`, `1,2 m`, `2,0 m`).

### Variante B — Erweitert (passiver USB-WLAN-Adapter + Antenne)
Alles aus Variante A, **plus**:
- **USB-WLAN-Adapter mit Monitor-Modus (Chipsatz `Atheros AR9271`):**
  - Bewährt: **Alfa AWUS036NHA** oder **TP-Link TL-WN722N — ACHTUNG: ausschließlich Hardware-Version `v1`** *(die Versionen `v2`/`v3` nutzen einen anderen Realtek-Chipsatz und funktionieren nicht nativ mit `ath9k_htc`!)*.
  - `AR9271` deckt **2,4 GHz** ab (erfasst Clients, Probe-/Datenframes und `airodump-ng`-CSV); **5 GHz** und **BLE** liefern weiterhin die Android-Smartphones.
  - *Dual-Band-Alternative (2,4 + 5 GHz Monitor-Modus):* USB-Adapter mit **MediaTek `MT7612U`** (z. B. Alfa AWUS036ACM).
- **Empfohlene Antenne:**
  - ✅ **Rundstrahlantenne (omnidirektional) `RP-SMA`, 2,4 GHz, `2–5 dBi` Gewinn** (Standard-Stabantenne oder kleine Tischantenne). Gleichmäßiger **360°**-Empfang sorgt für faire RSSI-Distanzschätzungen in alle Richtungen.
  - ❌ **Keine Richtantenne** (Panel / Yagi) für Trilateration verwenden — sie verstärkt einseitig und verfälscht sämtliche Entfernungswerte.
  - Bei einem USB-Verlängerungskabel ein kurzes, geschirmtes Kabel (`1–1,5 m`) nutzen, um Störungen durch Metallgehäuse zu vermeiden.

### Checkliste vor dem Start
1. Linux-SBC/PC mit lokaler IP-Adresse (z. B. `192.168.1.50`).
2. **2–4 separate Android-Smartphones** + USB-Netzteile / Powerbanks.
3. *(Optional)* **`AR9271`**-Adapter + **omnidirektionale `RP-SMA`-Antenne (2–5 dBi)**.
4. Maßband zum Vermessen der Raummaße und `(X, Y, Z)`-Koordinaten der Smartphones.

---

## 📸 Screenshots (Demo- / anonymisierte Daten)

### 1. 2D-Grundriss + Kompassrose + Höhe (`m ü. M.`)
Hauptansicht mit 2D-Grundriss, rotierender **Kompassrose (`N/E/S/W`)**, **GPS-Höhenanzeige (`m ü. M.`)**, 4 Messknoten (inkl. roter Warnung bei niedrigem Akkustand **≤ 20 %**), ausgewähltem `3D`-Ziel und `RSSI History`-Diagramm.

![2D-Grundriss-Ansicht](docs/01-dashboard-2d-plan.png)

### 2. 3D-Orbit-Ansicht + Fokus-/Isolationsmodus (Rechtsklick)
Drehbare 3D-Szene mit **dynamisch rotierender Kompassrose**, Isolation des ausgewählten Ziels (`Ausblassen` / `Ausblenden`) sowie Distanz- und Dämpfungslabels.

![3D-Orbit-Ansicht & Fokusmodus](docs/02-focus-3d-orbit.png)

### 3. Grundriss-Editor, Objekte & Smartphone-Foto-Pins
Über **`⚙ Einstellungen → Grundriss-Editor / Karte oder Fotos hochladen`**. Lade eine Skizze oder einen Bauplan hoch, kalibriere den Maßstab mit 2 Klicks und zeichne Wände (in 3D extrudiert), Räume und Objekte mit angehängten Handyfotos.

![Grundriss-Editor](docs/04-floorplan-editor.png)

### 4. Interaktive Tour (14 Schritte) & Lernmodus
Halbtransparentes Tour-Overlay (PL / EN), das jeden Bereich des Dashboards Schritt für Schritt erklärt — ideal für Einsteiger oder den ersten Start.

![Interaktive Tour](docs/03-guided-tour.png)

---

## 🗺️ Eigenen Grundriss erstellen (helfen Handyfotos?)

Öffne **`⚙ Einstellungen` → `🗺 Grundriss-Editor / Karte oder Fotos hochladen`** (oder den Button im Tab `Knoten & Kalibrierung`):

1. **Grundriss oder Skizze hochladen** (`PNG / JPG / WebP`, max. 8 MB) — z. B. Foto einer Handskizze oder eines Bauplans.
2. **Maßstab mit 2 Klicks kalibrieren** (`📏 Maßstab (2 Pkt)`) — beide Enden einer bekannten Wand anklicken, Meter eingeben (z. B. `5.2`); Breite und Tiefe (`W × D`) werden automatisch berechnet.
3. **Wände (`▬ Wand`), Räume (`▭ Raum`) und Objekte (`📍 Objekt / Foto`) zeichnen:**
   - Im **3D**-Modus werden Wände automatisch bis zur Deckenhöhe extrudiert (`Deckenhöhe H [m]`).
   - Jedem Objekt (Router, TV, Schreibtisch, Betonpfeiler, Tür) kann ein **Smartphone-Foto** und eine Notiz angehängt werden — Klick auf das Pin in 2D/3D öffnet die Vorschau.
   - `Shift` rastet Wände exakt horizontal/vertikal ein.
4. **Kompassrose ausrichten (`Norden N [°]`)**, sodass `N` mit dem echten Norden übereinstimmt.
5. **`💾 Plan auf Server speichern`** klicken — wird in SQLite gespeichert und ist sofort in jedem Browser sichtbar. **JSON-Export / -Import** für Backups oder Weitergabe vorhanden.

> **Ehrlicher Hinweis zu Innenraumfotos:** Ein einfaches Handyfoto einer Wand erzeugt auf einem leichten Orange Pi ohne GPU kein vollautomatisches 3D-Modell. Die Kombination aus **(1) Grundriss-/Skizzenfoto als Hintergrund + (2) 2-Punkt-Kalibrierung + (3) schnellem Nachzeichnen der Wände/Objekte + (4) Foto-Pins am Objekt** ist am schnellsten, zu 100 % lokal und läuft auf jeder Hardware.

---

## 🏗️ Architektur

```mermaid
flowchart LR
    P1["Smartphone A (Android)<br/>WLAN + BLE + GPS/ü.M. + Akku"] -->|"HTTP POST /api/ingest"| S["Flask-Server (:5055)<br/>SQLite + Trilateration + Grundriss"]
    P2["Smartphone B (Android)<br/>WLAN + BLE + GPS/ü.M. + Akku"] -->|"HTTP POST /api/ingest"| S
    P3["Smartphone C (Android)<br/>WLAN + BLE + GPS/ü.M. + Akku"] -->|"HTTP POST /api/ingest"| S
    M["Optional: AR9271-Adapter<br/>2,4 GHz Rundstrahlantenne (airodump-ng)"] -->|"scan-01.csv"| S
    S -->|"API + PIN-Session-Cookie + Uploads"| UI["Webbrowser<br/>2D/3D + Kompass + Editor + PL/EN"]
```

---

## ✨ Hauptfunktionen

- **2D- & 3D-Orbit-Grundriss** — eigener oder Beispielplan, Kamera-Rotation, Zoom per Mausrad, Hintergrundbild auch in 3D-Perspektive.
- **Kompassrose (`N / E / S / W`)** — dreht sich dynamisch mit der 3D-Kamera (`north_offset_deg`).
- **Höhe ü. M. (`alt_gps_m`) & relative Höhe `Δz`** — direkt von den Android-Telefonen (Knotenkarten + Badge in 2D/3D; Hinweis auf GPS-Genauigkeit in Gebäuden).
- **Grundriss- & Foto-Pin-Editor** — Bildupload, 2-Punkt-Skalierung, Räume/3D-Wände/Objekte, **Smartphone-Fotos an Pins**, JSON-Export/-Import.
- **Smarter Mauszeiger & Rechtsklick-Isolation** — Rechtsklick isoliert einen Punkt (`Ausblassen` / `Ausblenden`) inkl. Distanzlabels zu den Knoten.
- **Ehrliche Trilateration (`1-NODE` / `2-NODE` / `2D` / `3D`)** — *Log-Distance Path-Loss*-Modell, RSSI-Glättung, gestrichelte Distanzkreise bei 2 Knoten.
- **16 Wissens-Popups `ⓘ` (PL / EN + Wikipedia)** sowie **14-schrittige Tour**.
- **Einstellungsmenü (`⚙`):** Tour, Sprache **PL | EN** (230/230 Keys), **Grundriss-Editor**, **Bereiche ein-/ausblenden** (10 Sektionen) und **Login & PIN** (`PBKDF2-SHA256`, Sperre nach 5 Fehlversuchen).
- **Akku-Überwachung der Knoten** — rotes Banner und Alert bei **≤ 20 %**.
- **2,4 / 5 GHz Kanalanalyse**, **BLE / BT**-Ansicht, **`AR9271`-Clients**, **RSSI-Verlauf (1 Std.)** und Alert-Log.

---

## 📁 Projektstruktur

```text
wifi-diag-3d/
├── server/
│   ├── app.py                   # Flask-Backend + SQLite + PIN-Auth + Trilateration + /api/floorplan + Uploads
│   ├── schema.sql               # SQLite-3-Referenzschema (Tabellen, Index, Standardwerte)
│   ├── templates/index.html     # Weboberfläche (Canvas 2D/3D, Kompass, Grundriss-Editor, i18n PL/EN, Tour)
│   ├── requirements.txt         # Python-Abhängigkeiten (flask>=3.0.0)
│   └── wifi-diag-3d.service     # Beispiel-systemd-Unit für Linux / Orange Pi
├── android-node/
│   ├── settings.gradle.kts      # Eigenständiges Android-Studio-Projekt
│   ├── build.gradle.kts
│   ├── gradle/                  # Gradle-Wrapper + libs.versions.toml
│   └── droidtriangulator/       # Quellcode der Android-App (Kotlin + Jetpack Compose)
├── docs/
│   ├── 01-dashboard-2d-plan.png
│   ├── 02-focus-3d-orbit.png
│   ├── 03-guided-tour.png
│   └── 04-floorplan-editor.png
├── LICENSE                      # MIT
├── README.md                    # Englische Dokumentation
├── README.de.md                 # Deutsche Dokumentation
└── README.pl.md                 # Polnische Dokumentation
```

---

## 🚀 Schnellstart

### Schritt 1 — Server auf Orange Pi / Raspberry Pi / Linux

```bash
git clone https://github.com/ostrowto/wifi-diag-3d.git
cd wifi-diag-3d/server

python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt

# Lokale Server-IP festlegen (wird als Standard-Lokalknoten angezeigt)
export OPI_DISPLAY_IP="192.168.1.50"
# Optionaler Pfad zur passiven airodump-ng-CSV-Datei (bei Nutzung eines AR9271-Adapters):
# export OPI_PRIMARY_CSV="/opt/wifi_lab_panel/scan-01.csv"

python3 app.py
```

Im Browser öffnen: **`http://<SERVER_IP>:5055`**.  
Beim ersten Start wirst du aufgefordert, einen **Benutzernamen und PIN** (4–8 Ziffern) anzulegen.

#### Betrieb als `systemd`-Dienst (Autostart)
Kopiere `server/` nach `/opt/wifi_diag_3d/`, passe `OPI_DISPLAY_IP` in `wifi-diag-3d.service` an und führe aus:

```bash
sudo cp server/wifi-diag-3d.service /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now wifi-diag-3d.service
```

| Umgebungsvariable | Standardwert | Beschreibung |
|---|---|---|
| `OPI_DISPLAY_IP` | `192.168.1.50` | Im UI angezeigte Server-IP |
| `WIFI_DIAG_BASE_DIR` | `/opt/wifi_diag_3d` | Verzeichnis für `diag.db` und `uploads/` (Grundriss- & Objektfotos) |
| `OPI_PRIMARY_CSV` | *(optional)* | Pfad zur passiven `airodump-ng`-CSV-Datei |

### Schritt 2 — Android-App auf separaten Telefonen (`android-node/`)

1. Ordner **`android-node/`** direkt in **Android Studio** öffnen.
2. Server-URL in der App einstellen (oder `DEFAULT_OPI_URL` in [TriangulatorEngine.kt](android-node/droidtriangulator/src/main/java/com/example/droidtriangulator/TriangulatorEngine.kt) anpassen, Standard `http://192.168.1.50:5055/api/ingest`).
3. Auf **jedem separaten Smartphone** (2–4 Geräte) bauen und installieren:
   ```bash
   cd android-node
   ./gradlew :droidtriangulator:installDebug
   ```
4. Auf jedem Smartphone:
   - Berechtigungen **Standort** (von Android für WLAN/BLE-Scans und GPS-Höhe benötigt) sowie **Geräte in der Nähe / Bluetooth** erteilen.
   - Akku-Optimierung für die App deaktivieren.
   - Eindeutigen Knotennamen vergeben (`Phone A`, `Phone B`, `Phone C`).
   - An USB-Netzteil / Powerbank anschließen und in einer Raumecke platzieren.
5. Im Web-Dashboard unter **Knoten & Kalibrierung** die echten `(X, Y, Z)`-Koordinaten (in Metern) eintragen.

---

## Datenbankschema & Automatisierungslogik (SQLite 3)

WiFi Diag 3D nutzt eine eigenständige **SQLite 3**-Datenbank (`diag.db` in `WIFI_DIAG_BASE_DIR`) mit **7 Tabellen**, **1 zusammengesetzten Index** und **ohne externe Datenbank-Abhängigkeiten**. Das eigenständige SQL-DDL liegt in [`server/schema.sql`](server/schema.sql).

### Entity-Relationship-Diagramm

```mermaid
erDiagram
    node_configs ||--o{ rssi_history : "erfasst RSSI-Messwerte (logisch node_id)"
    auth_users ||--o{ auth_sessions : "besitzt aktive Cookies (logisch username)"

    node_configs {
        TEXT node_id PK
        TEXT display_name
        REAL x
        REAL y
        REAL z
        TEXT color
        REAL updated_at
    }

    settings {
        TEXT key PK
        TEXT value
    }

    rssi_history {
        INTEGER id PK
        REAL ts
        TEXT target_key
        TEXT node_id
        INTEGER rssi
    }

    alerts {
        INTEGER id PK
        REAL ts
        TEXT level
        TEXT kind
        TEXT message
        TEXT bssid
    }

    auth_users {
        INTEGER id PK "CHECK id = 1"
        TEXT username
        TEXT pin_salt
        TEXT pin_hash
        REAL updated_at
    }

    auth_sessions {
        TEXT token PK
        TEXT username
        REAL created_at
        REAL expires_at
    }

    floorplan_data {
        INTEGER id PK "CHECK id = 1"
        TEXT json_data
        REAL updated_at
    }
```

### Tabellen & Einschränkungen

| Tabelle | Primärschlüssel / Constraints | Index | Zweck |
|---|---|---|---|
| `node_configs` | `node_id` (PK) | — | Knotennamen, Farben und `(x, y, z)`-Koordinaten in Metern (`OPI-AR9271` standardmäßig bei `(0, 0, 1.0)`). |
| `settings` | `key` (PK) | — | Key-Value-Einstellungen für Path-Loss & Grundriss (`tx_ref_24`, `tx_ref_5`, `tx_ref_ble`, `path_loss_n`, `opi_fallback_scan`, `apt_width_m`, `apt_depth_m`, `north_offset_deg`). |
| `rssi_history` | `id` (PK, `AUTOINCREMENT`) | `idx_hist_key_ts(target_key, ts)` | Rollende 24-Stunden-RSSI-Zeitreihe (`WIFI:<BSSID>` / `BLE:<MAC>`). |
| `alerts` | `id` (PK, `AUTOINCREMENT`) | — | Ereignisprotokoll mit `level` (`info` / `warn` / `danger`) und `kind`. |
| `auth_users` | `id` (PK, `CHECK (id = 1)`) | — | Einzel-Admin-Konto mit gesalzenem `PBKDF2-SHA256`-PIN-Hash. |
| `auth_sessions` | `token` (PK) | — | Aktive 30-Tage-Session-Tokens für `HttpOnly; SameSite=Lax`-Cookies. |
| `floorplan_data` | `id` (PK, `CHECK (id = 1)`) | — | Singleton-JSON mit Raummaßen, `north_offset_deg`, Hintergrundbild/Deckkraft, `rooms[]`, `walls[]`, `objects[]` (hochgeladene Fotos in `WIFI_DIAG_BASE_DIR/uploads/`). |

### Automatisierung in der Anwendungsschicht (keine SQL-Trigger)

Das Projekt verzichtet bewusst auf SQLite-`CREATE TRIGGER`-Statements. Sämtliche Aufbewahrungs-, Alert- und Synchronisationsregeln laufen explizit in Python unter `db_lock` — für transparentes Debugging und geringe SD-Karten-Schreiblast auf SBCs:

| Mechanismus | Regel / Bedingung | Verhalten |
|---|---|---|
| **RSSI-Sampling & Retention** | `HISTORY_MIN_INTERVAL_SEC = 15 s` je `(target_key, node_id)` | Drosselt Schreibzugriffe; periodische Bereinigung (`int(now) % 60 < 5`) löscht Einträge älter als `86400 s` (24 Std.). |
| **Alert-Limit** | Jeder `push_alert()`-Aufruf | Behält nur die letzten `MAX_ALERTS = 150` Einträge. |
| **`NEW_AP` (`info`)** | Erste Sichtung einer neuen `BSSID` (nach dem ersten erfassten AP) | Protokolliert neue WLAN-Access-Points. |
| **`OPEN_AP` (`warn`)** | Neue `BSSID` mit `OPN` (unverschlüsselt) | Markiert offene Netze im Alert-Log. |
| **`TWIN_SSID` (`warn`)** | Bekannte `SSID` sendet von weiterer, unbekannter `BSSID` | Hinweis auf Mesh/Multi-AP oder möglichen Klon. |
| **`LOW_BAT` (`danger`)** | `battery_pct <= 20` (Hysterese-Reset ab `>= 25`) | Einmaliger Alert pro Entladezyklus + rotes UI-Warnbanner. |
| **Session-Hygiene** | Login / Logout / Zugangsdaten-Änderung | Löscht abgelaufene Tokens (`expires_at <= now`) beim Login, aktives Token beim Logout und alle anderen Sessions inkl. `username`-Sync bei Änderung von Login/PIN. |
| **Atomare Upserts** | `INSERT ... ON CONFLICT DO UPDATE` | Hält `apt_width_m`, `apt_depth_m` und `north_offset_deg` zwischen `floorplan_data` und `settings` synchron. |

---

## Lizenz

[MIT](LICENSE) © 2026 ostrowto
