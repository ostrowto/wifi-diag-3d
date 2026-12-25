# WiFi Diag 3D

<p>
  <strong>🇬🇧 English</strong> &nbsp;|&nbsp;
  <a href="README.de.md">🇩🇪 Deutsch</a> &nbsp;|&nbsp;
  <a href="README.pl.md">🇵🇱 Polski</a>
</p>

**100% passive, educational & diagnostic system for locating and visualizing Wi-Fi (2.4 / 5 GHz) and BLE signals in 2D / 3D — featuring a rotating compass rose, GPS altitude (`m a.s.l.`), and a built-in custom floor plan & photo pin editor.**

The project consists of two components:
- **`server/`** — Lightweight **Python/Flask + SQLite 3** web dashboard running on an **Orange Pi / Raspberry Pi / any Linux host** (optionally paired with a USB monitor-mode adapter using the `AR9271` chipset for client & `airodump-ng` frame telemetry).
- **`android-node/`** — Android sensor app (**DroidTriangulator**, Kotlin + Jetpack Compose) deployed on **separate, dedicated smartphones** acting as stationary RF nodes (Wi-Fi + BLE + battery + GPS/altitude a.s.l./barometer/compass/RTT).

> ⚠️ **Passive & educational design:** The system only **listens** (passive beacon and BLE advertisement scanning). It performs **no** attacks, frame injection, deauthentication, or connection attempts to foreign networks.

---

## 🛠️ Required Hardware & Antenna (Read First!)

Choose one of two setups for accurate, reliable readings:

### Option A — Basic (Phones Only, No USB Adapter)
- **Server:** Orange Pi / Raspberry Pi / old Linux laptop (Python 3.10+, Flask) on the same Wi-Fi/LAN.
- **Separate Android smartphones (measurement nodes):** Minimum **2 phones** (`2-NODE` distance-circle mode), recommended **3–4 separate phones** (`2D` trilateration, and **`3D`** when placed at different `Z` heights).
  - Android 8.0+ (API 26+) with Wi-Fi, Bluetooth, and Location enabled.
  - **Continuous power** (USB charger or power bank) — background scanning drains the battery.
  - Do not use your daily phone in your pocket — nodes must remain **stationary** in different corners and ideally at different heights (e.g., `0.2 m`, `1.2 m`, `2.0 m`).

### Option B — Extended (Passive USB Wi-Fi Adapter + Antenna)
Everything in Option A, **plus**:
- **USB Wi-Fi adapter with monitor mode (`Atheros AR9271` chipset):**
  - Proven choices: **Alfa AWUS036NHA** or **TP-Link TL-WN722N — WARNING: hardware version `v1` ONLY** *(versions `v2`/`v3` use a different Realtek chipset and do not work natively with `ath9k_htc`!)*.
  - `AR9271` covers **2.4 GHz** (collects client devices, probe/data frames, and `airodump-ng` CSV); **5 GHz** and **BLE** continue to be collected by the Android phones.
  - *Dual-band alternative (2.4 + 5 GHz monitor mode):* USB adapter with **MediaTek `MT7612U`** chipset (e.g., Alfa AWUS036ACM).
- **Recommended antenna:**
  - ✅ **Omnidirectional `RP-SMA` antenna, 2.4 GHz, `2–5 dBi` gain** (standard whip included with the adapter or a light desk-mounted antenna). Provides even **360°** reception so RSSI-based distance estimates stay fair in every direction.
  - ❌ **Do NOT use a directional antenna** (panel / Yagi) for trilateration — it artificially boosts signal from one side and distorts distance estimates for every network.
  - If using a USB extension cable, pick a short shielded cable (`1–1.5 m`) to minimize interference and move the antenna away from metal enclosures.

### Pre-Flight Checklist
1. Linux SBC/PC with a local IP address (e.g., `192.168.1.50`).
2. **2–4 separate Android phones** + USB chargers / power banks.
3. *(Optional)* **`AR9271`** adapter + **`RP-SMA` omnidirectional 2–5 dBi antenna**.
4. Measuring tape to record apartment width/depth and each phone's `(X, Y, Z)` coordinates.

---

## 📸 Screenshots (Demo / Anonymized Data)

### 1. 2D Floor Plan + Compass Rose + Altitude (`m a.s.l.`)
Main view with 2D layout, rotating **compass rose (`N/E/S/W`)**, **GPS altitude badge (`m a.s.l.`)**, 4 measurement nodes (including red low-battery alert **≤ 20%**), selected `3D` target, and `RSSI History` chart.

![2D Floor Plan View](docs/01-dashboard-2d-plan.png)

### 2. 3D Orbit View + Focus/Isolation Mode (Right-Click)
Rotatable 3D scene with **dynamically rotating compass rose**, selected-target isolation (`Dim` / `Hide`), and distance/path-loss labels.

![3D Orbit View & Focus Mode](docs/02-focus-3d-orbit.png)

### 3. Custom Floor Plan, Objects & Phone Photo Pins Editor
Opened via **`⚙ Settings → Floor Plan Editor / upload map or photos`**. Upload a blueprint/sketch photo, calibrate scale with 2 clicks, draw walls (extruded in 3D), rooms, and objects with attached phone photos.

![Floor Plan Editor](docs/04-floorplan-editor.png)

### 4. Interactive Guided Tour (14 Steps) & Educational Mode
Semi-transparent walkthrough overlay (PL / EN) explaining every dashboard section step by step — ideal for students or first-time setup.

![Interactive Guided Tour](docs/03-guided-tour.png)

---

## 🗺️ How to Build Your Own Floor Plan (Do Phone Photos Help?)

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

---

## 🏗️ Architecture

```mermaid
flowchart LR
    P1["Phone A (Android)<br/>Wi-Fi + BLE + GPS/a.s.l. + battery"] -->|"HTTP POST /api/ingest"| S["Flask Server (:5055)<br/>SQLite + Trilateration + Floorplan"]
    P2["Phone B (Android)<br/>Wi-Fi + BLE + GPS/a.s.l. + battery"] -->|"HTTP POST /api/ingest"| S
    P3["Phone C (Android)<br/>Wi-Fi + BLE + GPS/a.s.l. + battery"] -->|"HTTP POST /api/ingest"| S
    M["Optional: AR9271 Adapter<br/>2.4 GHz omni antenna (airodump-ng)"] -->|"scan-01.csv"| S
    S -->|"API + PIN session cookie + uploads"| UI["Web Browser<br/>2D/3D + Compass + Floor Plan Editor + PL/EN"]
```

---

## ✨ Key Features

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

---

## 📁 Repository Structure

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
├── README.md                    # English documentation
├── README.de.md                 # German documentation
└── README.pl.md                 # Polish documentation
```

---

## 🚀 Quick Start

### Step 1 — Server on Orange Pi / Raspberry Pi / Linux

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

### Step 2 — Android Node App on Separate Phones (`android-node/`)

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

---

## Database Schema & Automation Logic (SQLite 3)

WiFi Diag 3D uses a self-contained **SQLite 3** database (`diag.db` inside `WIFI_DIAG_BASE_DIR`) with **7 tables**, **1 composite index**, and **zero external DB dependencies**. It runs entirely in its own database file with no shared tables or coupling to any other services on the host. The standalone SQL DDL is available in [`server/schema.sql`](server/schema.sql).

### Entity-Relationship Diagram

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

### Tables & Constraints

| Table | Primary Key / Constraints | Index | Purpose |
|---|---|---|---|
| `node_configs` | `node_id` (PK) | — | Node names, colors, and `(x, y, z)` coordinates in meters. Defaults with `OPI-AR9271` at `(0, 0, 1.0)`. |
| `settings` | `key` (PK) | — | Path-loss & layout key–value store (`tx_ref_24`, `tx_ref_5`, `tx_ref_ble`, `path_loss_n`, `opi_fallback_scan`, `apt_width_m`, `apt_depth_m`, `north_offset_deg`). |
| `rssi_history` | `id` (PK, `AUTOINCREMENT`) | `idx_hist_key_ts(target_key, ts)` | Rolling 24-hour RSSI time-series for sparkline charts (`WIFI:<BSSID>` / `BLE:<MAC>`). |
| `alerts` | `id` (PK, `AUTOINCREMENT`) | — | Event log with `level` (`info` / `warn` / `danger`) and `kind`. |
| `auth_users` | `id` (PK, `CHECK (id = 1)`) | — | Singleton admin account storing salted `PBKDF2-SHA256` PIN hash. |
| `auth_sessions` | `token` (PK) | — | Active 30-day session tokens backing `HttpOnly; SameSite=Lax` cookies. |
| `floorplan_data` | `id` (PK, `CHECK (id = 1)`) | — | Singleton JSON document holding dimensions, `north_offset_deg`, background image URL/opacity, `rooms[]`, `walls[]`, and `objects[]` (with phone `photo_url` pins). Uploaded images live on disk under `WIFI_DIAG_BASE_DIR/uploads/`. |

### Application-Layer Automation (No SQL Triggers)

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

## License

[MIT](LICENSE) © 2026 ostrowto
