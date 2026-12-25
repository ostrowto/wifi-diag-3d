# WiFi Diag 3D

**EN** • **DE** • **PL** — 100% passive, educational & diagnostic 2D/3D Wi-Fi (2.4 / 5 GHz) and BLE RF mapping system.

<p>
  <a href="#english"><strong>🇬🇧 English</strong></a> &nbsp;|&nbsp;
  <a href="#deutsch"><strong>🇩🇪 Deutsch</strong></a> &nbsp;|&nbsp;
  <a href="#polski"><strong>🇵🇱 Polski</strong></a>
</p>

![WiFi Diag 3D — 2D Floor Plan & Telemetry](docs/01-dashboard-2d-plan.png)

---

<a id="english"></a>

# 🇬🇧 English

**100% passive, educational & diagnostic system for locating and visualizing Wi-Fi (2.4 / 5 GHz) and BLE signals in 2D / 3D — featuring a rotating compass rose, GPS altitude (`m a.s.l.`), and a built-in custom floor plan & photo pin editor.**

The project consists of two components:
- **`server/`** — Lightweight **Python/Flask + SQLite 3** web dashboard running on an **Orange Pi / Raspberry Pi / any Linux host** (optionally paired with a USB monitor-mode adapter using the `AR9271` chipset for client & `airodump-ng` frame telemetry).
- **`android-node/`** — Android sensor app (**DroidTriangulator**, Kotlin + Jetpack Compose) deployed on **separate, dedicated smartphones** acting as stationary RF nodes (Wi-Fi + BLE + battery + GPS/altitude a.s.l./barometer/compass/RTT).

> ⚠️ **Passive & educational design:** The system only **listens** (passive beacon and BLE advertisement scanning). It performs **no** attacks, frame injection, deauthentication, or connection attempts to foreign networks.

### 🛠️ Required Hardware & Antenna (Read First!)

Choose one of two setups for accurate, reliable readings:

#### Option A — Basic (Phones Only, No USB Adapter)
- **Server:** Orange Pi / Raspberry Pi / old Linux laptop (Python 3.10+, Flask) on the same Wi-Fi/LAN.
- **Separate Android smartphones (measurement nodes):** Minimum **2 phones** (`2-NODE` distance-circle mode), recommended **3–4 separate phones** (`2D` trilateration, and **`3D`** when placed at different `Z` heights).
  - Android 8.0+ (API 26+) with Wi-Fi, Bluetooth, and Location enabled.
  - **Continuous power** (USB charger or power bank) — background scanning drains the battery.
  - Do not use your daily phone in your pocket — nodes must remain **stationary** in different corners and ideally at different heights (e.g., `0.2 m`, `1.2 m`, `2.0 m`).

#### Option B — Extended (Passive USB Wi-Fi Adapter + Antenna)
Everything in Option A, **plus**:
- **USB Wi-Fi adapter with monitor mode (`Atheros AR9271` chipset):**
  - Proven choices: **Alfa AWUS036NHA** or **TP-Link TL-WN722N — WARNING: hardware version `v1` ONLY** *(versions `v2`/`v3` use a different Realtek chipset and do not work natively with `ath9k_htc`!)*.
  - `AR9271` covers **2.4 GHz** (collects client devices, probe/data frames, and `airodump-ng` CSV); **5 GHz** and **BLE** continue to be collected by the Android phones.
  - *Dual-band alternative (2.4 + 5 GHz monitor mode):* USB adapter with **MediaTek `MT7612U`** chipset (e.g., Alfa AWUS036ACM).
- **Recommended antenna:**
  - ✅ **Omnidirectional `RP-SMA` antenna, 2.4 GHz, `2–5 dBi` gain** (standard whip included with the adapter or a light desk-mounted antenna). Provides even **360°** reception so RSSI-based distance estimates stay fair in every direction.
  - ❌ **Do NOT use a directional antenna** (panel / Yagi) for trilateration — it artificially boosts signal from one side and distorts distance estimates for every network.
  - If using a USB extension cable, pick a short shielded cable (`1–1.5 m`) to minimize interference and move the antenna away from metal enclosures.

#### Pre-Flight Checklist
1. Linux SBC/PC with a local IP address (e.g., `192.168.1.50`).
2. **2–4 separate Android phones** + USB chargers / power banks.
3. *(Optional)* **`AR9271`** adapter + **`RP-SMA` omnidirectional 2–5 dBi antenna**.
4. Measuring tape to record apartment width/depth and each phone's `(X, Y, Z)` coordinates.

### 📸 Screenshots (Demo / Anonymized Data)

#### 1. 2D Floor Plan + Compass Rose + Altitude (`m a.s.l.`)
Main view with 2D layout, rotating **compass rose (`N/E/S/W`)**, **GPS altitude badge (`m a.s.l.`)**, 4 measurement nodes (including red low-battery alert **≤ 20%**), selected `3D` target, and `RSSI History` chart.

![2D Floor Plan View](docs/01-dashboard-2d-plan.png)

#### 2. 3D Orbit View + Focus/Isolation Mode (Right-Click)
Rotatable 3D scene with **dynamically rotating compass rose**, selected-target isolation (`Dim` / `Hide`), and distance/path-loss labels.

![3D Orbit View & Focus Mode](docs/02-focus-3d-orbit.png)

#### 3. Custom Floor Plan, Objects & Phone Photo Pins Editor
Opened via **`⚙ Settings → Floor Plan Editor / upload map or photos`**. Upload a blueprint/sketch photo, calibrate scale with 2 clicks, draw walls (extruded in 3D), rooms, and objects with attached phone photos.

![Floor Plan Editor](docs/04-floorplan-editor.png)

#### 4. Interactive Guided Tour (14 Steps) & Educational Mode
Semi-transparent walkthrough overlay (PL / EN) explaining every dashboard section step by step — ideal for students or first-time setup.

![Interactive Guided Tour](docs/03-guided-tour.png)

### 🗺️ How to Build Your Own Floor Plan (Do Phone Photos Help?)

Open **`⚙ Settings` → `🗺 Floor Plan Editor / upload map or photos`** (or use the button in `Nodes & Calibration`):

1. **Upload a blueprint or sketch photo** (`📷 Upload image / map`, `PNG / JPG / WebP`, up to 8 MB) — e.g., a photo of a hand-drawn sketch or developer floor plan.
2. **Calibrate scale in 2 clicks** (`📏 Scale (2 pts)`) — click both ends of a wall with a known length and enter meters (e.g., `5.2`); total width and depth (`W × D`) recalculate automatically.
3. **Draw walls (`▬ Wall`), rooms (`▭ Room`), and objects (`📍 Object / photo`):**
   - In **3D** mode, walls automatically extrude up to the configured ceiling height (`Ceiling H [m]`).
   - Attach a **phone camera photo** and note to any object (router, TV, desk, concrete pillar, door) — clicking its pin in 2D/3D opens the photo preview.
   - Hold `Shift` while drawing walls to snap horizontally or vertically.
4. **Align the compass rose (`North N [°]`)** so the `N` arrow matches true north.
5. **Click `💾 Save floor plan to server`** — persisted in SQLite and immediately visible on every connected browser. Use **JSON Export / Import** to back up or share your layout.

> **Honest note about interior photos:** A plain smartphone photo of a wall or room cannot automatically reconstruct an accurate 3D model on a lightweight Orange Pi without a GPU. Combining **(1) blueprint/sketch image as background + (2) 2-point scale calibration + (3) quick wall/object tracing + (4) object pins with phone photos** is fast, 100% local, and works on any hardware.

### 🏗️ Architecture

```mermaid
flowchart LR
    P1["Phone A (Android)<br/>Wi-Fi + BLE + GPS/a.s.l. + battery"] -->|"HTTP POST /api/ingest"| S["Flask Server (:5055)<br/>SQLite + Trilateration + Floorplan"]
    P2["Phone B (Android)<br/>Wi-Fi + BLE + GPS/a.s.l. + battery"] -->|"HTTP POST /api/ingest"| S
    P3["Phone C (Android)<br/>Wi-Fi + BLE + GPS/a.s.l. + battery"] -->|"HTTP POST /api/ingest"| S
    M["Optional: AR9271 Adapter<br/>2.4 GHz omni antenna (airodump-ng)"] -->|"scan-01.csv"| S
    S -->|"API + PIN session cookie + uploads"| UI["Web Browser<br/>2D/3D + Compass + Floor Plan Editor + PL/EN"]
```

### ✨ Key Features

- **2D & 3D Orbit Floor Plan Visualization** — custom or sample layout, camera orbit, wheel zoom, background blueprint mapped onto 3D perspective.
- **Compass Rose (`N / E / S / W`)** — rotates live with the 3D camera and respects `north_offset_deg`.
- **Altitude (`m a.s.l.`) & Relative Height `Δz`** — read from Android phones (node cards + 2D/3D scene badge; notes indoor GPS accuracy limits).
- **Floor Plan & Object Photo Editor** — upload map/sketch image, 2-point scale calibration, rooms/extruded 3D walls/objects, **phone photo pins**, JSON export/import.
- **Smart Cursor & Right-Click Isolation** — pointer highlights targets; **right-click** isolates the selected point (`Dim` / `Hide`) with distance labels from each node.
- **Honest Trilateration (`1-NODE` / `2-NODE` / `2D` / `3D`)** — log-distance path-loss model, RSSI smoothing, dashed range rings for 2-node fixes.
- **16 Educational `ⓘ` Popups (PL / EN + Wikipedia)** and **14-step Guided Tour**.
- **Settings Menu (`⚙`):** Guided Tour, **PL | EN** UI (230/230 keys), **Floor Plan Editor**, **Visible Sections** (10 toggleable ON/OFF panels), and **Login & PIN** (`PBKDF2-SHA256`, lockout after 5 failed attempts).
- **Node Battery Monitoring** — red banner and alert when battery drops to **≤ 20%**.
- **2.4 / 5 GHz Channel Analysis**, **BLE / BT** view, **`AR9271` Clients** table, **RSSI History (1 h)** chart, and Alert Log.

### 📁 Repository Structure

```text
wifi-diag-3d/
├── server/
│   ├── app.py                   # Flask backend + SQLite + PIN auth + trilateration + /api/floorplan + uploads
│   ├── schema.sql               # Reference SQLite 3 schema (tables, index, default seed values)
│   ├── templates/index.html     # Web UI (Canvas 2D/3D, compass, floor plan editor, i18n PL/EN, Tour, Settings)
│   ├── requirements.txt         # Python dependencies (flask>=3.0.0)
│   └── wifi-diag-3d.service     # Sample systemd unit for Linux / Orange Pi
├── android-node/
│   ├── settings.gradle.kts      # Standalone Android Studio project
│   ├── build.gradle.kts
│   ├── gradle/                  # Gradle wrapper + libs.versions.toml
│   └── droidtriangulator/       # Android node app source (Kotlin + Jetpack Compose)
├── docs/
│   ├── 01-dashboard-2d-plan.png
│   ├── 02-focus-3d-orbit.png
│   ├── 03-guided-tour.png
│   └── 04-floorplan-editor.png
├── LICENSE                      # MIT
└── README.md
```

### 🚀 Quick Start

#### Step 1 — Server on Orange Pi / Raspberry Pi / Linux

```bash
git clone https://github.com/ostrowto/wifi-diag-3d.git
cd wifi-diag-3d/server

python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt

# Set your server's LAN IP (shown as the default local node)
export OPI_DISPLAY_IP="192.168.1.50"
# Optional path to passive airodump-ng CSV (if using an AR9271 adapter):
# export OPI_PRIMARY_CSV="/opt/wifi_lab_panel/scan-01.csv"

python3 app.py
```

Open **`http://<SERVER_IP>:5055`** in your browser.  
On first launch, you will be prompted to create a **username and PIN** (4–8 digits).

#### Run as a `systemd` Service (Autostart)
Copy `server/` to `/opt/wifi_diag_3d/`, adjust `OPI_DISPLAY_IP` in `wifi-diag-3d.service`, then run:

```bash
sudo cp server/wifi-diag-3d.service /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now wifi-diag-3d.service
```

| Environment Variable | Default | Description |
|---|---|---|
| `OPI_DISPLAY_IP` | `192.168.1.50` | Server IP displayed in the UI |
| `WIFI_DIAG_BASE_DIR` | `/opt/wifi_diag_3d` | Directory for `diag.db` and `uploads/` (floor plan & object photos) |
| `OPI_PRIMARY_CSV` | *(optional)* | Path to passive `airodump-ng` CSV file |

#### Step 2 — Android Node App on Separate Phones (`android-node/`)

1. Open **`android-node/`** directly in **Android Studio**.
2. Set the server URL in the app (or change `DEFAULT_OPI_URL` in [TriangulatorEngine.kt](android-node/droidtriangulator/src/main/java/com/example/droidtriangulator/TriangulatorEngine.kt), default `http://192.168.1.50:5055/api/ingest`).
3. Build and install onto **each separate smartphone** (2–4 devices):
   ```bash
   cd android-node
   ./gradlew :droidtriangulator:installDebug
   ```
4. On every phone:
   - Grant **Location** (required by Android for Wi-Fi/BLE scan results and GPS altitude) and **Nearby devices / Bluetooth** permissions.
   - Disable battery optimization for the app.
   - Assign a unique node name (`Phone A`, `Phone B`, `Phone C`).
   - Connect to a USB charger / power bank and place in a corner of the room.
5. In the web dashboard under **Nodes & Calibration**, enter the real `(X, Y, Z)` coordinates (in meters) for each phone.

### Database Schema & Automation Logic (SQLite 3)

WiFi Diag 3D uses a self-contained **SQLite 3** database (`diag.db` inside `WIFI_DIAG_BASE_DIR`) with **7 tables**, **1 composite index**, and **zero external DB dependencies**. It runs entirely in its own database file with no shared tables or coupling to any other services on the host. The standalone SQL DDL is available in [`server/schema.sql`](server/schema.sql).

<a id="er-diagram"></a>

#### Entity-Relationship Diagram

```mermaid
erDiagram
    node_configs ||--o{ rssi_history : "logs RSSI samples (logical node_id)"
    auth_users ||--o{ auth_sessions : "owns active cookies (logical username)"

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

#### Tables & Constraints

| Table | Primary Key / Constraints | Index | Purpose |
|---|---|---|---|
| `node_configs` | `node_id` (PK) | — | Node names, colors, and `(x, y, z)` coordinates in meters. Defaults with `OPI-AR9271` at `(0, 0, 1.0)`. |
| `settings` | `key` (PK) | — | Path-loss & layout key–value store (`tx_ref_24`, `tx_ref_5`, `tx_ref_ble`, `path_loss_n`, `opi_fallback_scan`, `apt_width_m`, `apt_depth_m`, `north_offset_deg`). |
| `rssi_history` | `id` (PK, `AUTOINCREMENT`) | `idx_hist_key_ts(target_key, ts)` | Rolling 24-hour RSSI time-series for sparkline charts (`WIFI:<BSSID>` / `BLE:<MAC>`). |
| `alerts` | `id` (PK, `AUTOINCREMENT`) | — | Event log with `level` (`info` / `warn` / `danger`) and `kind`. |
| `auth_users` | `id` (PK, `CHECK (id = 1)`) | — | Singleton admin account storing salted `PBKDF2-SHA256` PIN hash. |
| `auth_sessions` | `token` (PK) | — | Active 30-day session tokens backing `HttpOnly; SameSite=Lax` cookies. |
| `floorplan_data` | `id` (PK, `CHECK (id = 1)`) | — | Singleton JSON document holding dimensions, `north_offset_deg`, background image URL/opacity, `rooms[]`, `walls[]`, and `objects[]` (with phone `photo_url` pins). Uploaded images live on disk under `WIFI_DIAG_BASE_DIR/uploads/`. |

#### Application-Layer Automation (No SQL Triggers)

This project intentionally defines **no SQLite `CREATE TRIGGER` statements**. All retention rules, alert triggers, and consistency updates execute explicitly in Python under a thread lock (`db_lock`) for transparent debugging and low SD-card write amplification on SBCs:

| Mechanism | Rule / Trigger Condition | Behavior |
|---|---|---|
| **RSSI Sampling & Retention** | `HISTORY_MIN_INTERVAL_SEC = 15 s` per `(target_key, node_id)` | Throttles writes; runs periodic pruning (`int(now) % 60 < 5`) to delete rows older than `HISTORY_RETENTION_SEC = 86400 s` (24 h). |
| **Alert Table Cap** | Every `push_alert()` call | Keeps only the latest `MAX_ALERTS = 150` rows (`DELETE ... WHERE id NOT IN (...)`). |
| **`NEW_AP` (`info`)** | First observation of a new `BSSID` (after the first seen AP) | Logs new Wi-Fi access point detection. |
| **`OPEN_AP` (`warn`)** | New `BSSID` advertising `OPN` (no encryption) | Highlights unencrypted network in Alerts log. |
| **`TWIN_SSID` (`warn`)** | Known `SSID` broadcast from a previously unseen `BSSID` | Flags possible mesh node, multi-AP setup, or rogue clone. |
| **`LOW_BAT` (`danger`)** | Node `battery_pct <= 20` (hysteresis reset at `>= 25`) | Emits alert once per discharge cycle and surfaces red UI warning banner. |
| **Session Hygiene** | Session creation / logout / credential update | Purges expired tokens (`expires_at <= now`) on login; deletes the active token on logout; invalidates all other sessions and syncs `username` on credential/PIN change. |
| **Atomic Upserts** | `INSERT ... ON CONFLICT DO UPDATE` | Keeps `apt_width_m`, `apt_depth_m`, and `north_offset_deg` synchronized between `floorplan_data` and `settings`. |

---

<a id="deutsch"></a>

# 🇩🇪 Deutsch

**100 % passives Bildungs- und Diagnosesystem zur Lokalisierung und Visualisierung von WLAN- (2,4 / 5 GHz) und BLE-Signalen in 2D / 3D — mit rotierender Kompassrose, GPS-Höhe (`m ü. M.`) und integriertem Grundriss- & Foto-Pin-Editor.**

Das Projekt besteht aus zwei Teilen:
- **`server/`** — Schlankes **Python/Flask + SQLite 3** Web-Dashboard für **Orange Pi / Raspberry Pi / beliebigen Linux-Rechner** (optional mit USB-WLAN-Adapter im Monitor-Modus `AR9271` für Client- und `airodump-ng`-Auswertung).
- **`android-node/`** — Android-Sensor-App (**DroidTriangulator**, Kotlin + Jetpack Compose) für **separate, dedizierte Smartphones**, die als stationäre RF-Knoten arbeiten (WLAN + BLE + Akku + GPS/Höhe ü. M./Barometer/Kompass/RTT).

> ⚠️ **Passiv & zu Bildungszwecken:** Das System **hört ausschließlich passiv mit** (Beacons und BLE-Advertisements). Es führt **keine** Angriffe, Frame-Injections, Deauthentifizierungen oder Verbindungsversuche zu fremden Netzen durch.

### 🛠️ Benötigte Hardware & Antenne (bitte zuerst lesen!)

Wähle eines von zwei Setups für verlässliche Messwerte:

#### Variante A — Basis (nur Smartphones, ohne USB-Adapter)
- **Server:** Orange Pi / Raspberry Pi / älterer Linux-Laptop (Python 3.10+, Flask) im selben WLAN/LAN.
- **Separate Android-Smartphones (Messknoten):** mindestens **2 Telefone** (`2-NODE`-Modus mit Distanzkreisen), empfohlen **3–4 separate Telefone** (`2D`-Trilateration, bei unterschiedlichen `Z`-Höhen auch **`3D`**).
  - Android 8.0+ (API 26+) mit aktiviertem WLAN, Bluetooth und Standort.
  - **Dauerstrom** (USB-Netzteil oder Powerbank) — Hintergrund-Scans belasten den Akku.
  - Nutze nicht dein Alltags-Handy in der Hosentasche — die Knoten müssen **ruhig** in verschiedenen Ecken und idealerweise auf unterschiedlichen Höhen stehen (z. B. `0,2 m`, `1,2 m`, `2,0 m`).

#### Variante B — Erweitert (passiver USB-WLAN-Adapter + Antenne)
Alles aus Variante A, **plus**:
- **USB-WLAN-Adapter mit Monitor-Modus (Chipsatz `Atheros AR9271`):**
  - Bewährt: **Alfa AWUS036NHA** oder **TP-Link TL-WN722N — ACHTUNG: ausschließlich Hardware-Version `v1`** *(die Versionen `v2`/`v3` nutzen einen anderen Realtek-Chipsatz und funktionieren nicht nativ mit `ath9k_htc`!)*.
  - `AR9271` deckt **2,4 GHz** ab (erfasst Clients, Probe-/Datenframes und `airodump-ng`-CSV); **5 GHz** und **BLE** liefern weiterhin die Android-Smartphones.
  - *Dual-Band-Alternative (2,4 + 5 GHz Monitor-Modus):* USB-Adapter mit **MediaTek `MT7612U`** (z. B. Alfa AWUS036ACM).
- **Empfohlene Antenne:**
  - ✅ **Rundstrahlantenne (omnidirektional) `RP-SMA`, 2,4 GHz, `2–5 dBi` Gewinn** (Standard-Stabantenne oder kleine Tischantenne). Gleichmäßiger **360°**-Empfang sorgt für faire RSSI-Distanzschätzungen in alle Richtungen.
  - ❌ **Keine Richtantenne** (Panel / Yagi) für Trilateration verwenden — sie verstärkt einseitig und verfälscht sämtliche Entfernungswerte.
  - Bei einem USB-Verlängerungskabel ein kurzes, geschirmtes Kabel (`1–1,5 m`) nutzen, um Störungen durch Metallgehäuse zu vermeiden.

#### Checkliste vor dem Start
1. Linux-SBC/PC mit lokaler IP-Adresse (z. B. `192.168.1.50`).
2. **2–4 separate Android-Smartphones** + USB-Netzteile / Powerbanks.
3. *(Optional)* **`AR9271`**-Adapter + **omnidirektionale `RP-SMA`-Antenne (2–5 dBi)**.
4. Maßband zum Vermessen der Raummaße und `(X, Y, Z)`-Koordinaten der Smartphones.

### 📸 Screenshots (Demo- / anonymisierte Daten)

- **2D-Grundriss + Kompassrose + Höhe (`m ü. M.`):** siehe [Screenshot 1 (`docs/01-dashboard-2d-plan.png`)](docs/01-dashboard-2d-plan.png)
- **3D-Orbit-Ansicht + Fokus-/Isolationsmodus (Rechtsklick):** siehe [Screenshot 2 (`docs/02-focus-3d-orbit.png`)](docs/02-focus-3d-orbit.png)
- **Grundriss-Editor, Objekte & Smartphone-Foto-Pins:** siehe [Screenshot 3 (`docs/04-floorplan-editor.png`)](docs/04-floorplan-editor.png)
- **Interaktive Tour (14 Schritte) & Lernmodus:** siehe [Screenshot 4 (`docs/03-guided-tour.png`)](docs/03-guided-tour.png)

### 🗺️ Eigenen Grundriss erstellen (helfen Handyfotos?)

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

### 🏗️ Architektur

```mermaid
flowchart LR
    P1["Smartphone A (Android)<br/>WLAN + BLE + GPS/ü.M. + Akku"] -->|"HTTP POST /api/ingest"| S["Flask-Server (:5055)<br/>SQLite + Trilateration + Grundriss"]
    P2["Smartphone B (Android)<br/>WLAN + BLE + GPS/ü.M. + Akku"] -->|"HTTP POST /api/ingest"| S
    P3["Smartphone C (Android)<br/>WLAN + BLE + GPS/ü.M. + Akku"] -->|"HTTP POST /api/ingest"| S
    M["Optional: AR9271-Adapter<br/>2,4 GHz Rundstrahlantenne (airodump-ng)"] -->|"scan-01.csv"| S
    S -->|"API + PIN-Session-Cookie + Uploads"| UI["Webbrowser<br/>2D/3D + Kompass + Editor + PL/EN"]
```

### ✨ Hauptfunktionen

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

### 🚀 Schnellstart

#### Schritt 1 — Server auf Orange Pi / Raspberry Pi / Linux

```bash
git clone https://github.com/ostrowto/wifi-diag-3d.git
cd wifi-diag-3d/server

python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt

export OPI_DISPLAY_IP="192.168.1.50"
# Optional für passives airodump-ng-CSV (mit AR9271):
# export OPI_PRIMARY_CSV="/opt/wifi_lab_panel/scan-01.csv"

python3 app.py
```

Im Browser öffnen: **`http://<SERVER_IP>:5055`** (beim ersten Start **Benutzername & PIN** mit 4–8 Ziffern vergeben).

| Umgebungsvariable | Standardwert | Beschreibung |
|---|---|---|
| `OPI_DISPLAY_IP` | `192.168.1.50` | Im UI angezeigte Server-IP |
| `WIFI_DIAG_BASE_DIR` | `/opt/wifi_diag_3d` | Ordner für `diag.db` und `uploads/` (Grundriss- & Objektfotos) |
| `OPI_PRIMARY_CSV` | *(optional)* | Pfad zur passiven `airodump-ng`-CSV-Datei |

Als `systemd`-Dienst: Dateien aus `server/` nach `/opt/wifi_diag_3d/` kopieren, `OPI_DISPLAY_IP` in `wifi-diag-3d.service` anpassen und mit `sudo systemctl enable --now wifi-diag-3d.service` starten.

#### Schritt 2 — Android-App auf separaten Telefonen (`android-node/`)

1. Ordner **`android-node/`** direkt in **Android Studio** öffnen.
2. Server-URL in der App einstellen (oder `DEFAULT_OPI_URL` in [TriangulatorEngine.kt](android-node/droidtriangulator/src/main/java/com/example/droidtriangulator/TriangulatorEngine.kt) anpassen, Standard `http://192.168.1.50:5055/api/ingest`).
3. Auf **jedem separaten Smartphone** (2–4 Geräte) installieren:
   ```bash
   cd android-node
   ./gradlew :droidtriangulator:installDebug
   ```
4. Berechtigungen (**Standort** für WLAN/BLE-Scans & GPS-Höhe, **Geräte in der Nähe / Bluetooth**) erteilen, Akku-Optimierung deaktivieren, eindeutigen Knotennamen setzen (`Phone A`, `Phone B`, `Phone C`), Stromversorgung anschließen.
5. Im Web-Dashboard unter **Knoten & Kalibrierung** die echten `(X, Y, Z)`-Koordinaten (in Metern) eintragen.

### Datenbankschema & Automatisierungslogik (SQLite 3)

WiFi Diag 3D nutzt eine eigenständige **SQLite 3**-Datenbank (`diag.db` in `WIFI_DIAG_BASE_DIR`) mit **7 Tabellen**, **1 zusammengesetzten Index** und **ohne externe Datenbank-Abhängigkeiten**. Das eigenständige SQL-DDL liegt in [`server/schema.sql`](server/schema.sql); das zugehörige ER-Diagramm findest du oben unter [Entity-Relationship Diagram](#er-diagram).

| Tabelle | Primärschlüssel / Constraints | Index | Zweck |
|---|---|---|---|
| `node_configs` | `node_id` (PK) | — | Knotennamen, Farben und `(x, y, z)`-Koordinaten in Metern (`OPI-AR9271` standardmäßig bei `(0, 0, 1.0)`). |
| `settings` | `key` (PK) | — | Key-Value-Einstellungen für Path-Loss & Grundriss (`tx_ref_24`, `tx_ref_5`, `tx_ref_ble`, `path_loss_n`, `opi_fallback_scan`, `apt_width_m`, `apt_depth_m`, `north_offset_deg`). |
| `rssi_history` | `id` (PK, `AUTOINCREMENT`) | `idx_hist_key_ts(target_key, ts)` | Rollende 24-Stunden-RSSI-Zeitreihe (`WIFI:<BSSID>` / `BLE:<MAC>`). |
| `alerts` | `id` (PK, `AUTOINCREMENT`) | — | Ereignisprotokoll mit `level` (`info` / `warn` / `danger`) und `kind`. |
| `auth_users` | `id` (PK, `CHECK (id = 1)`) | — | Einzel-Admin-Konto mit gesalzenem `PBKDF2-SHA256`-PIN-Hash. |
| `auth_sessions` | `token` (PK) | — | Aktive 30-Tage-Session-Tokens für `HttpOnly; SameSite=Lax`-Cookies. |
| `floorplan_data` | `id` (PK, `CHECK (id = 1)`) | — | Singleton-JSON mit Raummaßen, `north_offset_deg`, Hintergrundbild/Deckkraft, `rooms[]`, `walls[]`, `objects[]` (inkl. `photo_url`-Pins in `WIFI_DIAG_BASE_DIR/uploads/`). |

#### Automatisierung in der Anwendungsschicht (keine SQL-Trigger)

Das Projekt verzichtet bewusst auf SQLite-`CREATE TRIGGER`-Statements. Sämtliche Aufbewahrungs-, Alert- und Synchronisationsregeln laufen explizit in Python unter `db_lock` (transparentes Debugging, geringe SD-Karten-Schreiblast):

| Mechanismus | Regel / Bedingung | Verhalten |
|---|---|---|
| **RSSI-Sampling & Retention** | `HISTORY_MIN_INTERVAL_SEC = 15 s` je `(target_key, node_id)` | Drosselt Schreibzugriffe; periodische Bereinigung (`int(now) % 60 < 5`) löscht Einträge älter als `86400 s` (24 Std.). |
| **Alert-Limit** | Jeder `push_alert()`-Aufruf | Behält nur die letzten `MAX_ALERTS = 150` Einträge. |
| **`NEW_AP` (`info`)** | Erste Sichtung einer neuen `BSSID` (nach dem ersten erfassten AP) | Protokolliert neue WLAN-Access-Points. |
| **`OPEN_AP` (`warn`)** | Neue `BSSID` mit `OPN` (unverschlüsselt) | Markiert offene Netze im Alert-Log. |
| **`TWIN_SSID` (`warn`)** | Bekannte `SSID` sendet von weiterer, unbekannter `BSSID` | Hinweis auf Mesh/Multi-AP oder möglichen Klon. |
| **`LOW_BAT` (`danger`)** | `battery_pct <= 20` (Hysterese-Reset ab `>= 25`) | Einmaliger Alert pro Entladezyklus + rotes UI-Warnbanner. |
| **Session-Hygiene** | Login / Logout / Zugangsdaten-Änderung | Löscht abgelaufene Tokens (`expires_at <= now`) beim Login, aktives Token beim Logout, und alle anderen Sessions inkl. `username`-Sync bei Änderung von Login/PIN. |
| **Atomare Upserts** | `INSERT ... ON CONFLICT DO UPDATE` | Hält `apt_width_m`, `apt_depth_m` und `north_offset_deg` zwischen `floorplan_data` und `settings` synchron. |

---

<a id="polski"></a>

# 🇵🇱 Polski

**100% pasywny, edukacyjno-diagnostyczny system lokalizacji i wizualizacji sieci Wi-Fi (2.4 / 5 GHz) oraz BLE w przestrzeni 2D / 3D — z różą kierunków, wysokością m n.p.m. i wbudowanym edytorem własnego planu mieszkania.**

Projekt składa się z dwóch części:
- **`server/`** — lekki panel webowy w **Python/Flask + SQLite 3** uruchamiany np. na **Orange Pi / Raspberry Pi / dowolnym Linuksie** (opcjonalnie z kartą USB w trybie monitor `AR9271` do podglądu klientów i ramek `airodump-ng`).
- **`android-node/`** — aplikacja Android (**DroidTriangulator**, Jetpack Compose / Kotlin) uruchamiana na **osobnych, dedykowanych smartfonach** pełniących rolę czujników RF (Wi-Fi + BLE + bateria + GPS/wysokość n.p.m./barometr/kompas/RTT).

> ⚠️ **Charakter pasywny i edukacyjny:** System wyłącznie **nasłuchuje** (pasywne skanowanie beaconów i reklam BLE). Nie wykonuje żadnych ataków, wstrzykiwania ramek, deautoryzacji ani prób łączenia się z obcymi sieciami.

### 🛠️ Wymagany sprzęt i antena (przeczytaj najpierw!)

Żeby system działał poprawnie i dawał wiarygodne wyniki, wybierz jeden z dwóch wariantów:

#### Wariant A — Podstawowy (bez karty USB)
- **Serwer:** Orange Pi / Raspberry Pi / stary laptop z Linuxem (Python 3.10+, Flask) w tej samej sieci Wi-Fi/LAN.
- **Osobne smartfony Android (węzły pomiarowe):** minimum **2 telefony** (tryb `2-NODE` — okręgi odległości), zalecane **3–4 osobne telefony** (trilateracja `2D`, a przy różnicy wysokości `Z` również **`3D`**).
  - Android 8.0+ (API 26+), włączone Wi-Fi, Bluetooth i Lokalizacja.
  - **Stałe zasilanie** (ładowarka USB lub powerbank) — skanowanie w tle zużywa baterię.
  - Nie używaj swojego głównego telefonu noszonego w kieszeni — węzły muszą stać **nieruchomo** w różnych narożnikach i najlepiej na różnych wysokościach (np. `0.2 m`, `1.2 m`, `2.0 m`).

#### Wariant B — Rozszerzony (z pasywną kartą Wi-Fi USB + antena)
Wszystko z Wariantu A, **plus**:
- **Karta Wi-Fi USB z trybem monitor (chipset `Atheros AR9271`):**
  - Sprawdzony wybór: **Alfa AWUS036NHA** albo **TP-Link TL-WN722N — UWAGA: wyłącznie wersja sprzętowa `v1`** *(wersje `v2`/`v3` mają inny chipset Realtek i nie działają natywnie z `ath9k_htc`!)*.
  - Karta `AR9271` pracuje w paśmie **2.4 GHz** (zbiera klientów, ramki probe/data i `airodump-ng` CSV); pasmo **5 GHz** i **BLE** nadal zbierają smartfony Android.
  - *Alternatywa dual-band (2.4 + 5 GHz w trybie monitor):* karta USB na chipsecie **MediaTek `MT7612U`** (np. Alfa AWUS036ACM).
- **Antena — jaka jest najlepsza?**
  - ✅ **Antena dookólna (omnidirectional) `RP-SMA`, 2.4 GHz, zysk `2–5 dBi`** (standardowy „bat” dołączany do karty lub lekka antena na kablu/podstawce). Zapewnia równomierny odbiór **360°**, dzięki czemu estymacja odległości z RSSI jest uczciwa we wszystkich kierunkach.
  - ❌ **Nie używaj anteny kierunkowej** (panelowej / Yagi) do triangulacji — sztucznie wzmacnia sygnał tylko z jednej strony i przekłamuje odległości wszystkich sieci.
  - Jeśli używasz przedłużacza USB do karty, weź krótki kabel ekranowany (`1–1,5 m`) — unikniesz zakłóceń i odsuniesz antenę od metalowej obudowy/komputera.

#### Krótka checklista przed startem
1. Komputer/SBC z Linuxem i adresem IP w lokalnej sieci (np. `192.168.1.50`).
2. **2–4 osobne telefony Android** + ładowarki USB / powerbanki.
3. *(Opcjonalnie)* Karta **`AR9271`** + **antena dookólna `RP-SMA` 2–5 dBi**.
4. Miarka budowlana (taśma) do zmierzenia długości/szerokości mieszkania i współrzędnych `(X, Y, Z)` telefonów.

### 📸 Zrzuty ekranu (dane demonstracyjne / zanonimizowane)

- **Plan mieszkania 2D + róża kierunków + wysokość m n.p.m.:** [`docs/01-dashboard-2d-plan.png`](docs/01-dashboard-2d-plan.png)
- **Widok 3D Orbit + tryb izolacji (PPM):** [`docs/02-focus-3d-orbit.png`](docs/02-focus-3d-orbit.png)
- **Edytor własnego planu mieszkania, obiektów i zdjęć z komórki:** [`docs/04-floorplan-editor.png`](docs/04-floorplan-editor.png)
- **Interaktywna autoprezentacja (14 kroków) + tryb edukacyjny:** [`docs/03-guided-tour.png`](docs/03-guided-tour.png)

### 🗺️ Jak zrobić własny plan mieszkania (i czy zdjęcia z komórki pomagają?)

Otwórz **`⚙ Ustawienia` → `🗺 Edytor planu / wgraj mapkę lub zdjęcia`** (lub przycisk w zakładce `Węzły i kalibracja`):

1. **Wgraj mapkę lub zdjęcie z komórki** (`📷 Wgraj zdjęcie / mapkę`, `PNG / JPG / WebP`, do 8 MB) — np. zdjęcie narysowanego na kartce planu mieszkania lub rzut od dewelopera.
2. **Skalibruj skalę 2 kliknięciami** (`📏 Skala (2 pkt)`) — kliknij dwa końce ściany o znanej długości i wpisz metry (np. `5,2`), a szerokość i głębokość planu (`W × D`) przeliczą się automatycznie.
3. **Narysuj ściany (`▬ Ściana`), pokoje (`▭ Pokój`) i obiekty (`📍 Obiekt / foto`):**
   - W trybie **3D** ściany automatycznie wyciągają się do wysokości sufitu (`Sufit H [m]`).
   - Do każdego obiektu (np. router, TV, biurko, słup żelbetowy, drzwi) możesz **dograć zdjęcie z aparatu komórki** oraz notatkę — kliknięcie ikony na scenie 2D/3D otwiera podgląd zdjęcia.
   - Trzymając `Shift` podczas rysowania ściany wymusisz idealny poziom lub pion.
4. **Dopasuj różę kierunków (`Północ N [°]`)**, aby strzałka `N` pokrywała się z prawdziwą północą.
5. **Kliknij `💾 Zapisz plan na serwerze`** — układ zapisuje się w SQLite i jest od razu widoczny na każdym urządzeniu otwierającym panel. Możesz też użyć **Eksport / Import JSON**, żeby zrobić kopię lub wysłać swój plan znajomemu.

> **Uczciwa uwaga o zdjęciach wnętrza:** Samo zdjęcie zwykłej ściany/pokoju ze smartfona nie utworzy automatycznie pełnego modelu 3D na lekkim Orange Pi bez GPU. Dlatego połączenie: **(1) zdjęcie rzutu/szkicu jako tło + (2) 2-punktowa kalibracja skali + (3) szybki obrys ścian/obiektów + (4) pinezki ze zdjęciami z komórki przy obiektach** jest najszybsze, w 100% lokalne i działa na każdym sprzęcie.

### 🏗️ Architektura

```mermaid
flowchart LR
    P1["Smartfon A (Android)<br/>Wi-Fi + BLE + GPS/n.p.m. + bateria"] -->|"HTTP POST /api/ingest"| S["Serwer Flask (:5055)<br/>SQLite + Trilateracja + Floorplan"]
    P2["Smartfon B (Android)<br/>Wi-Fi + BLE + GPS/n.p.m. + bateria"] -->|"HTTP POST /api/ingest"| S
    P3["Smartfon C (Android)<br/>Wi-Fi + BLE + GPS/n.p.m. + bateria"] -->|"HTTP POST /api/ingest"| S
    M["Opcjonalnie: Karta AR9271<br/>antena dookólna 2.4 GHz (airodump-ng)"] -->|"scan-01.csv"| S
    S -->|"API + cookie sesji PIN + uploads"| UI["Przeglądarka WWW<br/>2D/3D + Kompas + Edytor planu + PL/EN"]
```

### ✨ Najważniejsze funkcje

- **Wizualizacja 2D i 3D Orbit ⇆ Plan mieszkania** — własny lub przykładowy rzut, obrót kamerą, zoom kółkiem myszy, tło obrazkowe mapowane także w perspektywie 3D.
- **Róża kierunków (`N / E / S / W`)** — obraca się razem z kamerą 3D i uwzględnia kąt `north_offset_deg`.
- **Wysokość m n.p.m. (`alt_gps_m`) + wysokość względna `Δz`** — odczytywana z telefonów (karty węzłów + plakietka na scenie 2D/3D; z uwagą o dokładności GPS wewnątrz budynku).
- **Edytor planu mieszkania i obiektów** — wgrywanie mapki/zdjęcia rzutu, 2-punktowa kalibracja skali, rysowanie ścian/pokoi/obiektów, **pinezki ze zdjęciami z komórki**, eksport/import JSON.
- **Inteligentny kursor i izolacja (PPM)** — nad kropkami urządzeń kursor zmienia się w strzałkę; **prawy przycisk myszy** izoluje wybrany punkt (`Wyszarz` / `Ukryj`) z etykietami odległości od węzłów.
- **Uczciwa trilateracja `1-NODE` / `2-NODE` / `2D` / `3D`** — estymacja odległości modelem *log-distance path loss*, wygładzanie RSSI, przerywane okręgi zasięgu dla 2 węzłów.
- **16 okienek edukacyjnych `ⓘ` (PL / EN + Wikipedia)** oraz **14-krokowa autoprezentacja**.
- **Menu ustawień `⚙`:** Prezentacja/Tour, język **PL | EN** (230/230 kluczy), **Edytor planu**, **Widok sekcji** (10 sekcji z przełącznikami ON/OFF) oraz **Logowanie i PIN** (`PBKDF2-SHA256`, blokada po 5 próbach).
- **Monitorowanie baterii węzłów** — czerwony baner i alert przy baterii **≤ 20%**.
- **Analiza kanałów 2.4 / 5 GHz**, podgląd **BLE / BT**, tabela klientów (`AR9271`), wykres **RSSI History (1 h)** i dziennik alertów.

### 🚀 Szybki start

#### Krok 1 — Serwer na Orange Pi / Raspberry Pi / Linux

```bash
git clone https://github.com/ostrowto/wifi-diag-3d.git
cd wifi-diag-3d/server

python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt

# Ustaw swój adres IP (wyświetlany jako domyślny węzeł lokalny)
export OPI_DISPLAY_IP="192.168.1.50"
# Opcjonalnie ścieżka do pliku CSV z airodump-ng (jeśli masz kartę AR9271):
# export OPI_PRIMARY_CSV="/opt/wifi_lab_panel/scan-01.csv"

python3 app.py
```

Otwórz w przeglądarce: **`http://<IP_SERWERA>:5055`**. Przy pierwszym uruchomieniu panel poprosi o ustawienie **loginu i PIN-u** (4–8 cyfr).

| Zmienna środowiskowa | Domyślna wartość | Opis |
|---|---|---|
| `OPI_DISPLAY_IP` | `192.168.1.50` | Adres IP serwera pokazywany w UI |
| `WIFI_DIAG_BASE_DIR` | `/opt/wifi_diag_3d` | Katalog na bazę `diag.db` oraz folder `uploads/` (zdjęcia planu i obiektów) |
| `OPI_PRIMARY_CSV` | *(brak / opcjonalny)* | Ścieżka do pliku CSV z pasywnego `airodump-ng` |

Jako usługa `systemd`: skopiuj pliki z `server/` do `/opt/wifi_diag_3d/`, dostosuj `OPI_DISPLAY_IP` w `wifi-diag-3d.service` i uruchom `sudo systemctl enable --now wifi-diag-3d.service`.

#### Krok 2 — Aplikacja Android na osobnych telefonach (`android-node/`)

1. Otwórz folder **`android-node/`** bezpośrednio w **Android Studio**.
2. W aplikacji ustaw adres docelowy serwera (lub zmień domyślną stałą `DEFAULT_OPI_URL` w [TriangulatorEngine.kt](android-node/droidtriangulator/src/main/java/com/example/droidtriangulator/TriangulatorEngine.kt), domyślnie `http://192.168.1.50:5055/api/ingest`).
3. Zbuduj i zainstaluj aplikację na **każdym osobnym smartfonie** (2–4 urządzenia):
   ```bash
   cd android-node
   ./gradlew :droidtriangulator:installDebug
   ```
4. Na każdym telefonie nadaj uprawnienia **Lokalizacja** i **Urządzenia w pobliżu / Bluetooth**, wyłącz optymalizację baterii, nadaj unikalną nazwę węzła (`Phone A`, `Phone B`, `Phone C`) i podłącz do zasilania.
5. W panelu webowym w zakładce **Węzły i kalibracja** wpisz rzeczywiste współrzędne `(X, Y, Z)` (w metrach) każdego telefonu.

### Schemat bazy danych i logika automatyzacji (SQLite 3)

WiFi Diag 3D korzysta z samodzielnej bazy **SQLite 3** (`diag.db` w `WIFI_DIAG_BASE_DIR`) z **7 tabelami**, **1 indeksem złożonym** i **bez zewnętrznych zależności bazodanowych**. Plik DDL znajduje się w [`server/schema.sql`](server/schema.sql), a diagram ER powyżej w sekcji [Entity-Relationship Diagram](#er-diagram).

| Tabela | Klucz główny / Ograniczenia | Indeks | Przeznaczenie |
|---|---|---|---|
| `node_configs` | `node_id` (PK) | — | Nazwy węzłów, kolory i współrzędne `(x, y, z)` w metrach (domyślnie `OPI-AR9271` w `(0, 0, 1.0)`). |
| `settings` | `key` (PK) | — | Parametry propagacji i planu (`tx_ref_24`, `tx_ref_5`, `tx_ref_ble`, `path_loss_n`, `opi_fallback_scan`, `apt_width_m`, `apt_depth_m`, `north_offset_deg`). |
| `rssi_history` | `id` (PK, `AUTOINCREMENT`) | `idx_hist_key_ts(target_key, ts)` | Krocząca 24-godzinna historia sygnału RSSI (`WIFI:<BSSID>` / `BLE:<MAC>`). |
| `alerts` | `id` (PK, `AUTOINCREMENT`) | — | Dziennik zdarzeń z poziomem (`info` / `warn` / `danger`) i typem (`kind`). |
| `auth_users` | `id` (PK, `CHECK (id = 1)`) | — | Pojedyncze konto administratora z solonym hashem PIN (`PBKDF2-SHA256`). |
| `auth_sessions` | `token` (PK) | — | Aktywne 30-dniowe tokeny sesji dla ciasteczek `HttpOnly; SameSite=Lax`. |
| `floorplan_data` | `id` (PK, `CHECK (id = 1)`) | — | Singleton JSON zawierający wymiary, `north_offset_deg`, tło/przezroczystość, `rooms[]`, `walls[]`, `objects[]` (zdjęcia w `WIFI_DIAG_BASE_DIR/uploads/`). |

#### Automatyzacja w warstwie aplikacji (brak triggerów SQL)

Projekt celowo **nie definiuje żadnych `CREATE TRIGGER` w SQLite**. Cała logika retencji, alertów i spójności wykonywana jest jawnie w Pythonie pod blokadą wątku (`db_lock`):

| Mechanizm | Warunek / Reguła | Działanie |
|---|---|---|
| **Zapis i retencja RSSI** | `HISTORY_MIN_INTERVAL_SEC = 15 s` dla pary `(target_key, node_id)` | Ogranicza liczbę zapisów; okresowe czyszczenie (`int(now) % 60 < 5`) usuwa wpisy starsze niż `86400 s` (24 h). |
| **Limit tabeli alertów** | Każde wywołanie `push_alert()` | Zachowuje tylko `MAX_ALERTS = 150` najnowszych wpisów. |
| **`NEW_AP` (`info`)** | Pierwsze wykrycie nowego `BSSID` (po pierwszym widzianym AP) | Rejestruje nową sieć Wi-Fi. |
| **`OPEN_AP` (`warn`)** | Nowe `BSSID` z szyfrowaniem `OPN` (brak) | Ostrzega o otwartej sieci. |
| **`TWIN_SSID` (`warn`)** | Znany `SSID` nadaje z kolejnego, nieznanego `BSSID` | Sygnalizuje mesh/multi-AP lub możliwy klon. |
| **`LOW_BAT` (`danger`)** | `battery_pct <= 20` (reset histerezy od `>= 25`) | Jednorazowy alert na cykl rozładowania + czerwony baner w UI. |
| **Higiena sesji** | Logowanie / wylogowanie / zmiana loginu lub PIN-u | Usuwa wygasłe tokeny przy logowaniu, aktywny token przy wylogowaniu oraz unieważnia pozostałe sesje (i synchronizuje `username`) przy zmianie poświadczeń. |
| **Atomowe upserty** | `INSERT ... ON CONFLICT DO UPDATE` | Synchronizuje `apt_width_m`, `apt_depth_m` i `north_offset_deg` między `floorplan_data` a `settings`. |

---

## License / Lizenz / Licencja

[MIT](LICENSE) © 2026 ostrowto
