-- ============================================================================
-- WiFi Diag 3D — SQLite 3 Reference Schema (diag.db)
-- Mirrors init_db() in server/app.py
--
-- Note on SQL Triggers:
--   This project intentionally does NOT use SQLite CREATE TRIGGER statements.
--   All retention policies, alert rules, battery hysteresis, session expiry,
--   and cross-table synchronization are handled explicitly in Python under
--   `db_lock` for predictable SD-card wear and straightforward debugging.
-- ============================================================================

-- 1. Registered scanning nodes (Orange Pi / Linux monitor + Android phones)
CREATE TABLE IF NOT EXISTS node_configs (
    node_id      TEXT PRIMARY KEY,
    display_name TEXT,
    x            REAL DEFAULT 0.0,
    y            REAL DEFAULT 0.0,
    z            REAL DEFAULT 0.0,
    color        TEXT DEFAULT '#22d3ee',
    updated_at   REAL
);

-- 2. Calibration & global application settings (key-value store)
CREATE TABLE IF NOT EXISTS settings (
    key   TEXT PRIMARY KEY,
    value TEXT
);

-- 3. Time-series RSSI signal history (24-hour rolling retention)
CREATE TABLE IF NOT EXISTS rssi_history (
    id         INTEGER PRIMARY KEY AUTOINCREMENT,
    ts         REAL,
    target_key TEXT,   -- e.g. 'WIFI:AA:BB:CC:DD:EE:FF' or 'BLE:...'
    node_id    TEXT,   -- logical reference to node_configs.node_id
    rssi       INTEGER
);

CREATE INDEX IF NOT EXISTS idx_hist_key_ts
    ON rssi_history(target_key, ts);

-- 4. Diagnostic & security event alerts (capped to latest 150 rows)
CREATE TABLE IF NOT EXISTS alerts (
    id      INTEGER PRIMARY KEY AUTOINCREMENT,
    ts      REAL,
    level   TEXT,      -- 'info' | 'warn' | 'danger'
    kind    TEXT,      -- 'NEW_AP' | 'OPEN_AP' | 'TWIN_SSID' | 'LOW_BAT'
    message TEXT,
    bssid   TEXT
);

-- 5. Single-admin credentials (singleton enforced via CHECK (id = 1))
CREATE TABLE IF NOT EXISTS auth_users (
    id         INTEGER PRIMARY KEY CHECK (id = 1),
    username   TEXT NOT NULL,
    pin_salt   TEXT NOT NULL,  -- random salt (hex) for PBKDF2-SHA256
    pin_hash   TEXT NOT NULL,  -- salted PBKDF2-SHA256 hash (hex)
    updated_at REAL
);

-- 6. Active browser sessions (HttpOnly; SameSite=Lax cookie, 30-day TTL)
CREATE TABLE IF NOT EXISTS auth_sessions (
    token      TEXT PRIMARY KEY,
    username   TEXT NOT NULL,  -- logical reference to auth_users.username
    created_at REAL,
    expires_at REAL
);

-- 7. Custom 2D/3D floor plan & object photo pins (singleton JSON document)
CREATE TABLE IF NOT EXISTS floorplan_data (
    id         INTEGER PRIMARY KEY CHECK (id = 1),
    json_data  TEXT NOT NULL,  -- width_m, depth_m, ceiling_h_m, north_offset_deg,
                               -- bg_image_url, bg_opacity, rooms[], walls[], objects[]
    updated_at REAL
);

-- ============================================================================
-- Default seed values inserted by init_db()
-- ============================================================================
INSERT OR IGNORE INTO settings(key, value) VALUES
    ('tx_ref_24',        '-40.0'),
    ('tx_ref_5',         '-46.0'),
    ('tx_ref_ble',       '-59.0'),
    ('path_loss_n',      '3.0'),
    ('opi_fallback_scan','1'),
    ('apt_width_m',      '10.0'),
    ('apt_depth_m',      '6.5'),
    ('north_offset_deg', '0.0');
