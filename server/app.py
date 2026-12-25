import glob
import hashlib
import hmac
import json
import math
import os
import secrets
import sqlite3
import subprocess
import threading
import time
from collections import deque
from datetime import datetime
from functools import wraps
import re
from flask import Flask, jsonify, make_response, render_template, request, send_from_directory

app = Flask(__name__)
app.config["MAX_CONTENT_LENGTH"] = 8 * 1024 * 1024  # 8 MB upload cap

BASE_DIR = os.environ.get("WIFI_DIAG_BASE_DIR", "/opt/wifi_diag_3d")
DB_PATH = os.path.join(BASE_DIR, "diag.db")
UPLOADS_DIR = os.path.join(BASE_DIR, "uploads")
OPI_PRIMARY_CSV = os.environ.get("OPI_PRIMARY_CSV", "/opt/wifi_lab_panel/scan-01.csv")
OPI_FALLBACK_PREFIX = os.path.join(BASE_DIR, "opi_scan")
OPI_FALLBACK_CSV = OPI_FALLBACK_PREFIX + "-01.csv"

ALLOWED_IMG_EXTS = {".png", ".jpg", ".jpeg", ".webp"}
SAFE_UPLOAD_RE = re.compile(r"^[a-zA-Z0-9_-]+\.(png|jpg|jpeg|webp)$")

OPI_NODE_ID = "OPI-AR9271"
OBS_TTL_SEC = 90.0
NODE_TTL_SEC = 180.0
HISTORY_MIN_INTERVAL_SEC = 15.0
HISTORY_RETENTION_SEC = 86400.0  # 24h cap keeps DB tiny on SD card
MAX_ALERTS = 150
RSSI_WINDOW = 7
LOW_BATTERY_PCT = 20

SESSION_COOKIE = "wifi_diag_session"
SESSION_TTL_SEC = 30 * 86400.0  # 30 days
PIN_MIN_LEN = 4
PIN_MAX_LEN = 8
LOGIN_MAX_FAILS = 5
LOGIN_LOCKOUT_SEC = 30.0
login_fails = {}  # ip -> (fail_count, lock_until_epoch)
auth_lock = threading.Lock()

state_lock = threading.Lock()
db_lock = threading.Lock()

# In-memory live observations: key = "WIFI:<BSSID>" or "BLE:<MAC>" -> { node_id -> obs_dict }
live_obs = {}
# In-memory AP metadata cache: bssid -> metadata dict
ap_meta = {}
# In-memory OPI station/client list
opi_clients = []
# In-memory node runtime telemetry: node_id -> dict
live_nodes = {}
# Last history sample timestamp: (target_key, node_id) -> epoch
last_hist_ts = {}
# Seen SSID -> set(bssid) for twin/new AP alerting
seen_bssids = set()
known_ssid_bssids = {}
# Nodes currently flagged for low battery (hysteresis reset at >= 25%)
low_battery_alerted = set()

# Verified compact offline OUI database (can be extended automatically via /opt/wifi_diag_3d/oui.txt)
OUI_VENDORS = {
    "00:1A:79": "Ubiquiti",
    "74:83:C2": "Ubiquiti",
    "FC:EC:DA": "Ubiquiti",
    "F0:9F:C2": "Ubiquiti",
    "E4:8D:8C": "MikroTik",
    "D4:CA:6D": "MikroTik",
    "4C:5E:0C": "MikroTik",
    "F4:1E:57": "MikroTik",
    "50:C7:BF": "TP-Link",
    "B0:95:75": "TP-Link",
    "C0:25:E9": "TP-Link",
    "98:DA:C4": "TP-Link",
    "E8:94:F6": "TP-Link",
    "04:D4:C4": "ASUS",
    "AC:9E:17": "ASUS",
    "2C:FD:A1": "ASUS",
    "A0:40:A0": "Netgear",
    "C4:04:15": "Netgear",
    "00:1B:63": "Apple",
    "F0:18:98": "Apple",
    "D8:BB:2C": "Apple",
    "3C:22:FB": "Apple",
    "28:6A:BA": "Apple",
    "BC:54:36": "Apple",
    "00:0A:95": "Apple",
    "24:F5:AA": "Samsung",
    "CC:07:AB": "Samsung",
    "D0:22:BE": "Samsung",
    "50:B7:C3": "Samsung",
    "A8:7C:01": "Samsung",
    "64:B0:A6": "Xiaomi",
    "78:11:DC": "Xiaomi",
    "F8:A4:5F": "Xiaomi",
    "58:EA:1F": "Xiaomi (RC04)",
    "00:E0:4C": "Realtek",
    "3C:5A:B4": "Google",
    "F4:F5:D8": "Google",
    "24:0A:C4": "Espressif IoT",
    "30:AE:A4": "Espressif IoT",
    "84:CC:A8": "Espressif IoT",
    "A4:C1:38": "Telink IoT",
    "00:11:67": "Garmin",
    "10:4E:89": "Garmin",
    "00:26:B4": "Ford Motor",
    "00:0C:78": "Harman Car",
    "9C:DF:03": "Harman / VW",
    "C8:3A:35": "Tenda",
    "C0:1C:30": "Atheros/TP-Link",
    "8C:5B:F0": "Arris / UPC",
    "90:5C:44": "Compal / UPC",
    "90:5E:44": "Compal / Netia",
    "34:2C:C4": "Compal / UPC",
    "AC:F8:CC": "Arris / UPC",
    "24:E4:CE": "Sagemcom / Play",
    "06:E4:CE": "Sagemcom / Play",
    "38:E1:F4": "Sagemcom / T-Mobile",
    "20:37:F0": "Sagemcom / Orange",
    "64:75:DA": "Sagemcom / Orange",
    "18:34:AF": "Kaon / Sagemcom",
    "F4:91:1E": "ZTE / Router",
    "E8:8F:6F": "Router 2.4G",
    "00:1D:0F": "TP-Link",
    "14:CC:20": "TP-Link",
    "60:E3:27": "TP-Link",
    "00:17:9A": "D-Link",
    "1C:7E:E5": "D-Link",
    "00:1E:58": "D-Link",
    "00:25:9E": "Huawei",
    "28:6E:D4": "Huawei",
    "48:46:FB": "Huawei",
    "00:1C:B3": "Apple",
    "04:1E:64": "Apple",
    "54:26:96": "Apple",
    "00:04:0E": "AVM / FRITZ!Box",
    "34:81:C4": "AVM / FRITZ!Box",
    "00:1A:2B": "Ayecom / Router",
    "00:18:F8": "Linksys",
    "00:25:9C": "Linksys",
    "C0:56:27": "Linksys",
    "00:19:CB": "Zyxel",
    "B4:75:0E": "Belkin / Linksys",
    "E0:63:DA": "Ubiquiti",
    "DC:A6:32": "Raspberry Pi",
    "B8:27:EB": "Raspberry Pi",
    "E4:5F:01": "Raspberry Pi",
    "28:CD:C1": "Raspberry Pi",
    "00:11:32": "Synology NAS",
    "3C:A9:F4": "Intel",
    "00:1E:64": "Intel",
    "A0:36:BC": "ASUS",
    "10:C3:7B": "ASUS",
    "00:23:69": "Cisco / Linksys",
    "00:1A:E8": "Siemens / IoT",
    "38:F9:D3": "Apple",
    "70:85:C2": "LG Electronics",
    "00:E0:91": "LG Electronics",
    "00:13:A9": "Sony",
    "00:1D:BA": "Sony",
    "00:1E:75": "LG Electronics",
    "D8:6C:63": "Google Nest / Cast",
    "54:60:09": "Google",
    "44:07:0B": "Google",
    "18:B4:30": "Google Nest",
    "00:1E:C0": "Microchip / IoT",
    "5C:CF:7F": "Espressif IoT",
    "EC:FA:BC": "Espressif IoT",
    "C4:4F:33": "Espressif IoT",
    "10:52:1C": "Espressif IoT",
    "80:7D:3A": "Espressif IoT",
    "2C:F4:32": "Espressif IoT",
    "A0:20:A6": "Espressif IoT",
    "68:C6:3A": "Espressif IoT",
    "3C:71:BF": "Espressif IoT",
    "10:D0:7A": "Shelly / IoT",
    "D8:1F:12": "Tuya IoT",
    "50:8A:06": "Tuya IoT",
    "70:89:76": "Tuya IoT",
    "00:17:88": "Philips Hue",
    "00:18:0A": "Cisco Meraki",
    "AC:86:74": "OpenWrt / Router",
    "00:15:99": "Samsung Printer",
    "00:00:48": "Epson Printer",
    "00:1E:8F": "Canon Printer",
    "00:80:77": "Brother Printer",
    "3C:D9:2B": "HP Printer",
    "10:60:4B": "HP Printer",
    "A0:1D:48": "HP Printer",
    "C8:5A:CF": "HP Printer",
    "00:1E:68": "Quanta / Laptop",
    "00:17:C4": "Quanta / Laptop",
    "D8:3A:DD": "Raspberry Pi",
    "04:CF:8C": "Xiaomi",
    "34:CE:00": "Xiaomi",
    "50:EC:50": "Xiaomi",
    "28:6C:07": "Xiaomi",
    "7C:49:EB": "Xiaomi",
    "B4:60:ED": "Xiaomi",
    "F0:B4:29": "Xiaomi",
    "20:DF:B9": "Google",
    "04:D9:F5": "ASUS",
    "00:1F:C6": "ASUS",
    "00:26:5A": "D-Link",
    "9C:D6:43": "D-Link",
    "B0:4E:26": "TP-Link",
    "D8:0D:17": "TP-Link",
    "F4:F2:6D": "TP-Link",
    "00:31:92": "TP-Link",
    "EC:08:6B": "TP-Link",
    "C4:E9:84": "TP-Link",
    "A4:2B:B0": "TP-Link",
    "60:32:B1": "TP-Link",
    "30:B5:C2": "TP-Link",
    "00:14:D1": "TRENDnet / Router",
    "D4:6E:0E": "TP-Link",
    "54:C8:0F": "TP-Link",
    "AC:15:A2": "TP-Link",
    "00:1A:11": "Google",
    "00:17:AB": "Nintendo",
    "7C:BB:8A": "Nintendo",
    "00:24:8C": "ASUS",
    "98:DE:D0": "TP-Link",
    "00:0C:43": "Ralink / Router",
    "B0:BE:76": "TP-Link",
    "88:DC:96": "EnGenius / AP",
    "D8:50:E6": "ASUS",
    "2C:4D:54": "ASUS",
    "00:19:5B": "D-Link",
    "00:22:B0": "D-Link",
    "B8:A3:86": "D-Link",
    "F0:7D:68": "D-Link",
    "70:62:B8": "D-Link",
    "00:26:18": "ASUS",
    "14:DD:A9": "ASUS",
    "30:85:A9": "ASUS",
    "78:24:AF": "ASUS",
    "40:16:7E": "ASUS",
    "F8:32:E4": "ASUS",
    "00:1E:2A": "Netgear",
    "00:1F:33": "Netgear",
    "00:22:3F": "Netgear",
    "00:24:B2": "Netgear",
    "00:26:F2": "Netgear",
    "20:4E:7F": "Netgear",
    "2C:B0:5D": "Netgear",
    "44:94:FC": "Netgear",
    "84:1B:5E": "Netgear",
    "E0:46:9A": "Netgear",
    "00:1D:7E": "Cisco / Linksys",
    "00:21:29": "Cisco / Linksys",
    "00:22:6B": "Cisco / Linksys",
    "00:23:69": "Cisco / Linksys",
    "68:7F:74": "Cisco / Linksys",
    "C0:C1:C0": "Cisco / Linksys",
    "00:1F:90": "Actiontec / ISP",
    "00:18:39": "Cisco / Linksys",
    "00:0F:66": "Cisco / Linksys",
    "00:12:17": "Cisco / Linksys",
    "00:13:10": "Cisco / Linksys",
    "00:14:BF": "Cisco / Linksys",
    "00:16:B6": "Cisco / Linksys",
    "00:0E:8E": "SparkLAN / Wi-Fi",
    "18:D6:C7": "TP-Link",
    "90:F6:52": "TP-Link",
    "C0:4A:00": "TP-Link",
    "F8:1A:67": "TP-Link",
    "64:66:B3": "TP-Link",
    "A0:F3:C1": "TP-Link",
    "E8:DE:27": "TP-Link",
    "10:FE:ED": "TP-Link",
    "64:70:02": "TP-Link",
    "94:0C:6D": "TP-Link",
    "00:27:19": "TP-Link",
    "14:CF:92": "TP-Link",
    "30:DE:4B": "TP-Link",
    "50:3E:AA": "TP-Link",
    "B0:A7:B9": "TP-Link",
    "E4:C3:2A": "TP-Link",
    "74:DA:88": "TP-Link",
    "00:23:CD": "TP-Link",
    "00:19:E0": "TP-Link",
    "00:1D:0F": "TP-Link",
    "74:EA:3A": "TP-Link",
    "D8:47:32": "TP-Link",
    "00:3A:9D": "NEC / Router",
    "74:44:01": "Netgear",
    "9C:3D:CF": "Netgear",
    "00:1F:3A": "Hon Hai / Wi-Fi",
    "00:24:2C": "Hon Hai / Wi-Fi",
    "00:1B:FC": "ASUS",
    "00:22:15": "ASUS",
    "20:CF:30": "ASUS",
    "48:5B:39": "ASUS",
    "74:D0:2B": "ASUS",
    "AC:22:0B": "ASUS",
    "BC:EE:7B": "ASUS",
    "F4:6D:04": "ASUS",
    "E0:3F:49": "ASUS",
    "1C:87:2C": "ASUS",
    "38:2C:4A": "ASUS",
    "50:46:5D": "ASUS",
    "60:A4:4C": "ASUS",
    "00:1E:58": "D-Link",
    "00:21:91": "D-Link",
    "00:24:01": "D-Link",
    "14:D6:4D": "D-Link",
    "1C:BD:B9": "D-Link",
    "34:08:04": "D-Link",
    "5C:D9:98": "D-Link",
    "78:54:2E": "D-Link",
    "84:C9:B2": "D-Link",
    "90:94:E4": "D-Link",
    "C8:BE:19": "D-Link",
    "CC:B2:55": "D-Link",
    "00:17:9A": "D-Link",
    "00:1B:11": "D-Link",
    "00:1C:F0": "D-Link",
    "00:0D:88": "D-Link",
    "00:0F:3D": "D-Link",
    "00:11:95": "D-Link",
    "00:13:46": "D-Link",
    "00:15:E9": "D-Link",
    "00:19:5B": "D-Link",
    "00:1C:57": "Cisco",
    "00:22:90": "Cisco",
    "00:1E:13": "Cisco",
    "00:1E:F7": "Cisco",
    "00:1F:6C": "Cisco",
    "00:1B:D4": "Cisco",
    "00:1A:A1": "Cisco",
    "00:18:73": "Cisco",
    "00:16:46": "Cisco",
    "00:15:62": "Cisco",
    "00:14:1B": "Cisco",
    "00:13:60": "Cisco",
    "00:12:43": "Cisco",
    "00:0E:83": "Cisco",
    "00:0D:BD": "Cisco",
    "00:0C:85": "Cisco",
    "00:0B:BE": "Cisco",
    "00:09:7C": "Cisco",
    "00:07:EB": "Cisco",
    "00:06:D7": "Cisco",
    "00:05:31": "Cisco",
    "00:04:C1": "Cisco",
    "00:03:E3": "Cisco",
    "00:02:FC": "Cisco",
    "00:01:42": "Cisco",
    "00:00:0C": "Cisco",
    "04:95:E6": "Tenda",
    "50:2B:73": "Tenda",
    "58:D9:D5": "Tenda",
    "B4:0F:3B": "Tenda",
    "CC:2D:21": "Tenda",
    "D8:32:14": "Tenda",
    "E8:65:D4": "Tenda",
    "50:0F:F5": "Tenda",
}

def guess_device_type(is_wifi, mac="", ssid="", vendor="", std="", band="", privacy="", ble_type=""):
    """Best-effort heuristic guess of device category (honestly labeled as a guess)."""
    s = (ssid or "").lower()
    v = (vendor or "").lower()
    m = (mac or "").upper().replace("-", ":")
    is_local_mac = False
    try:
        first_byte = int(m.split(":")[0], 16)
        is_local_mac = bool(first_byte & 0x02)
    except Exception:
        pass

    if not is_wifi:
        bt = (ble_type or "").lower()
        if any(k in s for k in ("watch", "band", "garmin", "fitbit", "mi smart", "amazfit")):
            return ("⌚", "Zegarek / opaska smart", "Smartwatch / fitness band")
        if any(k in s for k in ("pods", "buds", "headphone", "jbl", "sony wh", "bose", "speaker", "audio", "soundbar")):
            return ("🎧", "Słuchawki / głośnik BT", "Headphones / BT speaker")
        if any(k in s for k in ("tv", "oled", "bravia", "webos", "tizen", "roku", "fire tv", "chromecast")):
            return ("📺", "Smart TV / odtwarzacz", "Smart TV / media player")
        if any(k in s for k in ("tile", "airtag", "smarttag", "beacon", "itag")) or "beacon" in bt:
            return ("🏷", "Lokalizator / beacon BLE", "Tracker / BLE beacon")
        if any(k in s for k in ("sensor", "temp", "therm", "meter", "plug", "lamp", "bulb", "lock", "door", "aqara", "switch")) or any(k in v for k in ("espressif", "telink", "tuya", "shelly")):
            return ("🏠", "Czujnik / urządzenie Smart Home", "Smart Home / IoT sensor")
        if any(k in v for k in ("apple", "samsung", "google", "xiaomi", "huawei")):
            return ("📱", "Smartfon / tablet / akcesorium BLE", "Phone / tablet / BLE accessory")
        if any(k in v for k in ("garmin",)):
            return ("⌚", "Urządzenie sportowe / zegarek", "Sports wearable / watch")
        if any(k in v for k in ("harman", "ford", "vw")):
            return ("🚗", "System audio / komputer auta", "Car infotainment / audio")
        return ("🔵", "Urządzenie Bluetooth LE (nieznany typ)", "Bluetooth LE device (unknown type)")

    # Wi-Fi AP heuristics
    if any(k in s for k in ("direct-", "hp-", "canon", "epson", "brother", "printer", "deskjet", "laserjet", "mfc-")) or "printer" in v:
        return ("🖨", "Drukarka / Wi-Fi Direct", "Printer / Wi-Fi Direct")
    if any(k in s for k in ("bravia", "samsung tv", "webos", "lgwebos", "chromecast", "firetv", "appletv", "smarttv", "roku", "projector", "androidtv")):
        return ("📺", "Smart TV / przystawka multimedialna", "Smart TV / streaming box")
    if any(k in s for k in ("cam", "ipcam", "tapo", "ezviz", "hikvision", "reolink", "ring", "doorbell", "wyze", "camera", "nvr")):
        return ("📹", "Kamera IP / wideodomofon", "IP camera / doorbell")
    if any(k in s for k in ("esp_", "esp-", "tasmota", "shelly", "tuya", "sonoff", "yeelight", "roborock", "dreame", "roomba", "vacuum", "ac_", "heatpump", "solar", "inverter", "fronius", "plug")) or any(k in v for k in ("espressif", "telink", "tuya", "shelly", "philips hue")):
        return ("🏠", "Urządzenie IoT / Smart Home", "IoT / Smart Home device")
    if any(k in s for k in ("iphone", "androidap", "galaxy", "pixel", "redmi", "poco", "oneplus", "hotspot", "xiaomi ", "huawei ")) or (is_local_mac and not any(k in v for k in ("upc", "netia", "play", "orange", "t-mobile", "sagemcom", "compal", "arris", "tenda", "tp-link", "asus", "netgear", "d-link", "fritz", "ubiquiti", "mikrotik", "zte", "linksys"))):
        return ("📱", "Hotspot / router mobilny (lub wirtualny BSSID)", "Mobile hotspot (or virtual BSSID)")
    if any(k in s for k in ("car", "ford", "vw", "audi", "bmw", "skoda", "toyota", "tesla", "dashcam", "viofo", "70mai", "mycar")) or any(k in v for k in ("ford", "harman", "vw")):
        return ("🚗", "Wi-Fi w samochodzie / kamera auta", "Car Wi-Fi / dashcam")
    if any(k in v for k in ("upc", "netia", "play", "orange", "t-mobile", "sagemcom", "compal", "arris", "kaon", "actiontec")) or any(k in s for k in ("upc", "netia", "play_", "funbox", "vectra", "multimedia", "orange", "inea")):
        return ("🌐", "Router / modem operatora (ISP)", "ISP modem / gateway router")
    if any(k in s for k in ("mesh", "deco", "eero", "orbi", "ext", "repeater", "boost", "node", "velops", "nova")):
        return ("📶", "System Mesh / wzmacniacz (repeater)", "Mesh node / range extender")
    if any(k in v for k in ("ubiquiti", "mikrotik", "cisco", "meraki", "engenius")):
        return ("🏢", "Profesjonalny punkt dostępowy (AP)", "Enterprise / pro Access Point")
    if any(k in v for k in ("tenda", "tp-link", "asus", "netgear", "d-link", "linksys", "fritz", "zyxel", "zte", "huawei", "xiaomi", "openwrt", "trendnet", "nec", "synology")):
        std_note = f" ({std})" if std else ""
        return ("📡", f"Router domowy / AP{std_note}", f"Home router / AP{std_note}")
    if any(k in v for k in ("raspberry pi",)):
        return ("🍓", "Raspberry Pi (AP / serwer)", "Raspberry Pi (AP / server)")
    if is_local_mac:
        return ("📱", "Losowy/wirtualny MAC (hotspot lub multi-SSID)", "Randomized/virtual MAC (hotspot or multi-SSID)")
    std_note = f" ({std})" if std else ""
    return ("📡", f"Punkt dostępowy Wi-Fi / router{std_note}", f"Wi-Fi Access Point / router{std_note}")

def load_external_oui():
    path = os.path.join(BASE_DIR, "oui.txt")
    if not os.path.isfile(path):
        return
    try:
        with open(path, "r", encoding="utf-8", errors="ignore") as f:
            for line in f:
                if "(hex)" in line:
                    parts = line.split("(hex)", 1)
                    prefix = parts[0].strip().replace("-", ":").upper()
                    vendor = parts[1].strip()
                    if len(prefix) == 8 and vendor:
                        OUI_VENDORS[prefix] = vendor
    except OSError:
        pass

def lookup_oui(mac):
    if not mac:
        return "Nieznany"
    norm = mac.upper().replace("-", ":")
    parts = norm.split(":")
    if len(parts) < 3:
        return "Nieznany"
    # Detect locally administered (randomized) MAC
    try:
        first_byte = int(parts[0], 16)
        if first_byte & 0x02:
            prefix = ":".join(parts[:3])
            if prefix in OUI_VENDORS:
                return OUI_VENDORS[prefix]
            return "Losowy MAC (prywatność)"
    except ValueError:
        pass
    prefix = ":".join(parts[:3])
    return OUI_VENDORS.get(prefix, "Nieznany")

def init_db():
    os.makedirs(BASE_DIR, exist_ok=True)
    with db_lock:
        conn = sqlite3.connect(DB_PATH)
        c = conn.cursor()
        c.execute("""
            CREATE TABLE IF NOT EXISTS node_configs (
                node_id TEXT PRIMARY KEY,
                display_name TEXT,
                x REAL DEFAULT 0.0,
                y REAL DEFAULT 0.0,
                z REAL DEFAULT 0.0,
                color TEXT DEFAULT '#22d3ee',
                updated_at REAL
            )
        """)
        c.execute("""
            CREATE TABLE IF NOT EXISTS settings (
                key TEXT PRIMARY KEY,
                value TEXT
            )
        """)
        c.execute("""
            CREATE TABLE IF NOT EXISTS rssi_history (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                ts REAL,
                target_key TEXT,
                node_id TEXT,
                rssi INTEGER
            )
        """)
        c.execute("CREATE INDEX IF NOT EXISTS idx_hist_key_ts ON rssi_history(target_key, ts)")
        c.execute("""
            CREATE TABLE IF NOT EXISTS alerts (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                ts REAL,
                level TEXT,
                kind TEXT,
                message TEXT,
                bssid TEXT
            )
        """)
        c.execute("""
            CREATE TABLE IF NOT EXISTS auth_users (
                id INTEGER PRIMARY KEY CHECK (id = 1),
                username TEXT NOT NULL,
                pin_salt TEXT NOT NULL,
                pin_hash TEXT NOT NULL,
                updated_at REAL
            )
        """)
        c.execute("""
            CREATE TABLE IF NOT EXISTS auth_sessions (
                token TEXT PRIMARY KEY,
                username TEXT NOT NULL,
                created_at REAL,
                expires_at REAL
            )
        """)
        c.execute("""
            CREATE TABLE IF NOT EXISTS floorplan_data (
                id INTEGER PRIMARY KEY CHECK (id = 1),
                json_data TEXT NOT NULL,
                updated_at REAL
            )
        """)
        # Defaults
        c.execute("""
            INSERT OR IGNORE INTO node_configs(node_id, display_name, x, y, z, color, updated_at)
            VALUES (?, ?, 0.0, 0.0, 1.0, '#00d4ff', ?)
        """, (OPI_NODE_ID, "Orange Pi (AR9271)", time.time()))
        c.execute("INSERT OR IGNORE INTO settings(key, value) VALUES ('tx_ref_24', '-40.0')")
        c.execute("INSERT OR IGNORE INTO settings(key, value) VALUES ('tx_ref_5', '-46.0')")
        c.execute("INSERT OR IGNORE INTO settings(key, value) VALUES ('tx_ref_ble', '-59.0')")
        c.execute("INSERT OR IGNORE INTO settings(key, value) VALUES ('path_loss_n', '3.0')")
        c.execute("INSERT OR IGNORE INTO settings(key, value) VALUES ('opi_fallback_scan', '1')")
        c.execute("INSERT OR IGNORE INTO settings(key, value) VALUES ('apt_width_m', '10.0')")
        c.execute("INSERT OR IGNORE INTO settings(key, value) VALUES ('apt_depth_m', '6.5')")
        c.execute("INSERT OR IGNORE INTO settings(key, value) VALUES ('north_offset_deg', '0.0')")
        c.execute(
            "INSERT OR IGNORE INTO floorplan_data(id, json_data, updated_at) VALUES (1, ?, ?)",
            (json.dumps(DEFAULT_FLOORPLAN), time.time()),
        )
        conn.commit()
        conn.close()
    os.makedirs(UPLOADS_DIR, exist_ok=True)

DEFAULT_FLOORPLAN = {
    "name": "Przykładowy plan",
    "width_m": 10.0,
    "depth_m": 6.5,
    "ceiling_h_m": 2.4,
    "north_offset_deg": 0.0,
    "bg_image_url": "",
    "bg_opacity": 0.45,
    "rooms": [
        {"name": "Balkon",   "fill": "rgba(14,165,233,0.22)", "stroke": "rgba(56,189,248,0.55)", "u0": 0.035, "v0": 1.000, "u1": 0.175, "v1": 1.200},
        {"name": "Pokój 2",  "fill": "rgba(249,115,22,0.14)", "stroke": "", "u0": 0.000, "v0": 0.395, "u1": 0.665, "v1": 1.000},
        {"name": "Pokój 3",  "fill": "rgba(234,179,8,0.13)",  "stroke": "", "u0": 0.665, "v0": 0.635, "u1": 1.000, "v1": 1.000},
        {"name": "Łazienka", "fill": "rgba(234,179,8,0.11)",  "stroke": "", "u0": 0.735, "v0": 0.460, "u1": 1.000, "v1": 0.635},
        {"name": "WC",       "fill": "rgba(234,179,8,0.10)",  "stroke": "", "u0": 0.735, "v0": 0.345, "u1": 1.000, "v1": 0.460},
        {"name": "Kuchnia",  "fill": "rgba(234,179,8,0.13)",  "stroke": "", "u0": 0.735, "v0": 0.000, "u1": 1.000, "v1": 0.345},
        {"name": "Pokój 1",  "fill": "rgba(234,179,8,0.13)",  "stroke": "", "u0": 0.000, "v0": 0.000, "u1": 0.735, "v1": 0.305},
        {"name": "Korytarz", "fill": "rgba(59,130,246,0.22)", "stroke": "", "u0": 0.000, "v0": 0.305, "u1": 0.735, "v1": 0.395},
        {"name": "",         "fill": "rgba(59,130,246,0.22)", "stroke": "", "u0": 0.665, "v0": 0.395, "u1": 0.735, "v1": 0.635},
    ],
    "walls": [
        [0, 0, 1, 0], [1, 0, 1, 1], [1, 1, 0, 1], [0, 1, 0, 0],
        [0, 0.305, 0.735, 0.305],
        [0.735, 0.0, 0.735, 0.635],
        [0.735, 0.345, 1.0, 0.345],
        [0.735, 0.460, 1.0, 0.460],
        [0.665, 0.635, 1.0, 0.635],
        [0, 0.395, 0.665, 0.395],
        [0.665, 0.395, 0.665, 1.0],
    ],
    "objects": [],
}

def sanitize_floorplan(raw):
    if not isinstance(raw, dict):
        return dict(DEFAULT_FLOORPLAN)
    def num(v, d, lo, hi):
        try:
            x = float(v)
            if not math.isfinite(x):
                return d
            return max(lo, min(hi, x))
        except (TypeError, ValueError):
            return d
    rooms = []
    for r in (raw.get("rooms") or [])[:80]:
        if not isinstance(r, dict):
            continue
        rooms.append({
            "name": str(r.get("name") or "")[:36],
            "fill": str(r.get("fill") or "rgba(59,130,246,0.16)")[:40],
            "stroke": str(r.get("stroke") or "")[:40],
            "u0": round(num(r.get("u0"), 0.0, -0.5, 1.5), 4),
            "v0": round(num(r.get("v0"), 0.0, -0.5, 1.5), 4),
            "u1": round(num(r.get("u1"), 0.3, -0.5, 1.5), 4),
            "v1": round(num(r.get("v1"), 0.3, -0.5, 1.5), 4),
        })
    walls = []
    for w in (raw.get("walls") or [])[:200]:
        if not isinstance(w, (list, tuple)) or len(w) != 4:
            continue
        walls.append([round(num(w[i], 0.0, -0.5, 1.5), 4) for i in range(4)])
    objects = []
    for o in (raw.get("objects") or [])[:80]:
        if not isinstance(o, dict):
            continue
        photo_url = str(o.get("photo_url") or "")[:120]
        if photo_url and not photo_url.startswith("/api/uploads/"):
            photo_url = ""
        objects.append({
            "id": str(o.get("id") or secrets.token_hex(4))[:20],
            "kind": str(o.get("kind") or "note")[:20],
            "name": str(o.get("name") or "")[:36],
            "u": round(num(o.get("u"), 0.5, -0.5, 1.5), 4),
            "v": round(num(o.get("v"), 0.5, -0.5, 1.5), 4),
            "z": round(num(o.get("z"), 1.0, 0.0, 6.0), 2),
            "photo_url": photo_url,
            "note": str(o.get("note") or "")[:200],
        })
    bg_url = str(raw.get("bg_image_url") or "")[:120]
    if bg_url and not bg_url.startswith("/api/uploads/"):
        bg_url = ""
    return {
        "name": str(raw.get("name") or "Custom plan")[:50],
        "width_m": round(num(raw.get("width_m"), 10.0, 1.0, 200.0), 2),
        "depth_m": round(num(raw.get("depth_m"), 6.5, 1.0, 200.0), 2),
        "ceiling_h_m": round(num(raw.get("ceiling_h_m"), 2.4, 1.5, 12.0), 2),
        "north_offset_deg": round(num(raw.get("north_offset_deg"), 0.0, -360.0, 360.0) % 360.0, 1),
        "bg_image_url": bg_url,
        "bg_opacity": round(num(raw.get("bg_opacity"), 0.45, 0.05, 1.0), 2),
        "rooms": rooms,
        "walls": walls,
        "objects": objects,
    }

def get_floorplan():
    with db_lock:
        conn = sqlite3.connect(DB_PATH)
        row = conn.execute("SELECT json_data FROM floorplan_data WHERE id = 1").fetchone()
        conn.close()
    if not row:
        return json.loads(json.dumps(DEFAULT_FLOORPLAN))
    try:
        return sanitize_floorplan(json.loads(row[0]))
    except Exception:
        return json.loads(json.dumps(DEFAULT_FLOORPLAN))

def save_floorplan(fp):
    clean = sanitize_floorplan(fp)
    with db_lock:
        conn = sqlite3.connect(DB_PATH)
        conn.execute(
            "INSERT INTO floorplan_data(id, json_data, updated_at) VALUES (1, ?, ?) "
            "ON CONFLICT(id) DO UPDATE SET json_data = excluded.json_data, updated_at = excluded.updated_at",
            (json.dumps(clean), time.time()),
        )
        for k, v in (
            ("apt_width_m", clean["width_m"]),
            ("apt_depth_m", clean["depth_m"]),
            ("north_offset_deg", clean["north_offset_deg"]),
        ):
            conn.execute(
                "INSERT INTO settings(key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                (k, str(float(v))),
            )
        conn.commit()
        conn.close()
    return clean

def _sniff_image_ext(head_bytes):
    if head_bytes.startswith(b"\x89PNG\r\n\x1a\n"):
        return ".png"
    if head_bytes.startswith(b"\xff\xd8\xff"):
        return ".jpg"
    if head_bytes[:4] == b"RIFF" and head_bytes[8:12] == b"WEBP":
        return ".webp"
    return None

def get_settings():
    defaults = {
        "tx_ref_24": -40.0,
        "tx_ref_5": -46.0,
        "tx_ref_ble": -59.0,
        "path_loss_n": 3.0,
        "opi_fallback_scan": 1.0,
        "apt_width_m": 10.0,
        "apt_depth_m": 6.5,
        "north_offset_deg": 0.0,
    }
    with db_lock:
        conn = sqlite3.connect(DB_PATH)
        rows = conn.execute("SELECT key, value FROM settings").fetchall()
        conn.close()
    for k, v in rows:
        try:
            defaults[k] = float(v)
        except (ValueError, TypeError):
            pass
    return defaults

def get_node_configs():
    with db_lock:
        conn = sqlite3.connect(DB_PATH)
        rows = conn.execute("SELECT node_id, display_name, x, y, z, color FROM node_configs").fetchall()
        conn.close()
    out = {}
    for nid, dname, x, y, z, color in rows:
        out[nid] = {
            "node_id": nid,
            "display_name": dname,
            "x": float(x),
            "y": float(y),
            "z": float(z),
            "color": color or "#22d3ee",
        }
    return out

def ensure_node_config(node_id, display_name, default_index=1):
    colors = ["#00d4ff", "#10b981", "#f59e0b", "#a855f7", "#ec4899", "#38bdf8"]
    preset_coords = [
        (0.0, 0.0, 1.0),
        (5.0, 0.0, 1.2),
        (5.0, 5.0, 1.2),
        (0.0, 5.0, 1.2),
        (2.5, 2.5, 2.8),
        (2.5, 0.0, 1.2),
    ]
    x, y, z = preset_coords[default_index % len(preset_coords)]
    color = colors[default_index % len(colors)]
    with db_lock:
        conn = sqlite3.connect(DB_PATH)
        conn.execute("""
            INSERT OR IGNORE INTO node_configs(node_id, display_name, x, y, z, color, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?)
        """, (node_id, display_name, x, y, z, color, time.time()))
        conn.commit()
        conn.close()

def push_alert(level, kind, message, bssid=""):
    with db_lock:
        conn = sqlite3.connect(DB_PATH)
        conn.execute(
            "INSERT INTO alerts(ts, level, kind, message, bssid) VALUES (?, ?, ?, ?, ?)",
            (time.time(), level, kind, message, bssid),
        )
        conn.execute(f"""
            DELETE FROM alerts WHERE id NOT IN (
                SELECT id FROM alerts ORDER BY id DESC LIMIT {MAX_ALERTS}
            )
        """)
        conn.commit()
        conn.close()

def record_obs(key, node_id, rssi, ts, tx_ref=None, supports_rtt=False):
    obs_map = live_obs.setdefault(key, {})
    prev = obs_map.get(node_id)
    if prev is None:
        samples = deque(maxlen=RSSI_WINDOW)
        samples.append((ts, int(rssi)))
        obs_map[node_id] = {
            "rssi": int(rssi),
            "ts": ts,
            "node_id": node_id,
            "tx_ref": tx_ref,
            "supports_rtt": supports_rtt,
            "samples": samples,
        }
        return True
    prev_ts = prev.get("ts", 0.0)
    if ts == prev_ts:
        # Static CSV reread: don't flood median window with duplicates
        return False
    samples = prev.get("samples")
    if samples is None:
        samples = deque(maxlen=RSSI_WINDOW)
        prev["samples"] = samples
    samples.append((ts, int(rssi)))
    prev["rssi"] = int(rssi)
    prev["ts"] = ts
    prev["tx_ref"] = tx_ref
    prev["supports_rtt"] = supports_rtt
    return True

def smooth_obs_rssi(ob, now, node_id):
    samples = ob.get("samples")
    if not samples:
        return int(ob["rssi"])
    vals = [r for (sts, r) in samples if now - sts <= OBS_TTL_SEC]
    if not vals:
        return int(ob["rssi"])
    vals.sort()
    n = len(vals)
    # AR9271 hops channels in airodump-ng and catches adjacent-channel bleed (always lower RSSI).
    # Using the 75th percentile discards weak bleed frames while still resisting single high spikes.
    if node_id == OPI_NODE_ID:
        if n == 1:
            return int(vals[0])
        idx = min(n - 1, int(math.ceil(0.75 * n)) - 1)
        return int(vals[idx])
    # Android phones scan cleanly on-channel -> use median.
    if n % 2 == 1:
        return int(vals[n // 2])
    return int(round((vals[n // 2 - 1] + vals[n // 2]) / 2.0))

def record_history(target_key, node_id, rssi, now):
    key = (target_key, node_id)
    prev = last_hist_ts.get(key, 0.0)
    if now - prev < HISTORY_MIN_INTERVAL_SEC:
        return
    last_hist_ts[key] = now
    with db_lock:
        conn = sqlite3.connect(DB_PATH)
        conn.execute(
            "INSERT INTO rssi_history(ts, target_key, node_id, rssi) VALUES (?, ?, ?, ?)",
            (now, target_key, node_id, int(rssi)),
        )
        # Periodic light pruning
        if int(now) % 60 < 5:
            conn.execute("DELETE FROM rssi_history WHERE ts < ?", (now - HISTORY_RETENTION_SEC,))
        conn.commit()
        conn.close()

def channel_to_freq(ch, band_hint=None):
    try:
        ch = int(ch)
    except (ValueError, TypeError):
        return 0
    if ch <= 0:
        return 0
    if ch <= 13:
        return 2407 + ch * 5
    if ch == 14:
        return 2484
    if 32 <= ch <= 177:
        return 5000 + ch * 5
    return 0

def freq_to_band(freq, ch=0):
    if freq >= 5925:
        return "6 GHz"
    if freq >= 4900 or ch >= 32:
        return "5 GHz"
    return "2.4 GHz"

def estimate_distance_m(rssi, band, settings, tx_override=None):
    n = max(1.6, min(6.0, float(settings.get("path_loss_n", 3.0))))
    if tx_override is not None and -90 <= tx_override <= -15:
        tx_ref = float(tx_override)
    elif band == "5 GHz":
        tx_ref = float(settings.get("tx_ref_5", -46.0))
    elif band == "6 GHz":
        tx_ref = float(settings.get("tx_ref_5", -46.0)) - 2.0
    elif band.startswith("BLE"):
        tx_ref = float(settings.get("tx_ref_ble", -59.0))
    else:
        tx_ref = float(settings.get("tx_ref_24", -40.0))
    d = 10.0 ** ((tx_ref - float(rssi)) / (10.0 * n))
    return max(0.3, min(120.0, d))

def distance_zone(rssi):
    if rssi >= -55:
        return "bardzo blisko"
    if rssi >= -67:
        return "blisko"
    if rssi >= -78:
        return "średnio"
    return "daleko"

def check_ap_alerts(bssid, ssid, security):
    if not bssid:
        return
    is_new = bssid not in seen_bssids
    if is_new:
        seen_bssids.add(bssid)
        if len(seen_bssids) > 1:
            push_alert("info", "NEW_AP", f"Wykryto nową sieć: {ssid or '<ukryta>'} ({bssid})", bssid)
        if security and "OPN" in security.upper():
            push_alert("warn", "OPEN_AP", f"Otwarta sieć (brak szyfrowania): {ssid or '<ukryta>'} ({bssid})", bssid)
    if ssid and ssid != "<Hidden SSID>" and ssid != "<ukryta>":
        prev_set = known_ssid_bssids.setdefault(ssid, set())
        if prev_set and bssid not in prev_set:
            push_alert(
                "warn",
                "TWIN_SSID",
                f"Ta sama nazwa '{ssid}' nadaje z kolejnego BSSID: {bssid} (już widziano: {len(prev_set)})",
                bssid,
            )
        prev_set.add(bssid)

def solve_trilateration(anchors):
    """
    anchors: list of (x, y, z, dist_m, rssi)
    Returns dict with x, y, z, err_m, fix_mode
    """
    cnt = len(anchors)
    if cnt == 0:
        return None
    if cnt == 1:
        ax, ay, az, d, _ = anchors[0]
        return {"x": ax, "y": ay, "z": az, "dist_est": round(d, 2), "err_m": round(d, 2), "fix_mode": "1-NODE"}

    # Weights emphasize stronger signals (closer nodes are more accurate!)
    weights = [1.0 / max(1.0, d * d) for _, _, _, d, _ in anchors]
    w_sum = sum(weights)
    x = sum(a[0] * w for a, w in zip(anchors, weights)) / w_sum
    y = sum(a[1] * w for a, w in zip(anchors, weights)) / w_sum
    z = sum(a[2] * w for a, w in zip(anchors, weights)) / w_sum

    if cnt == 2:
        # Weighted position along segment between the 2 observers
        d_pair = math.hypot(anchors[1][0] - anchors[0][0], anchors[1][1] - anchors[0][1])
        return {
            "x": round(x, 2),
            "y": round(y, 2),
            "z": round(z, 2),
            "err_m": round(max(1.5, min(anchors[0][3], anchors[1][3], d_pair * 0.6 + 1.0)), 2),
            "fix_mode": "2-NODE",
        }

    # Check if Z coordinates vary enough for true 3D solving
    z_span = max(a[2] for a in anchors) - min(a[2] for a in anchors)
    solve_z = cnt >= 4 and z_span >= 0.8

    # Iterative weighted gradient / Gauss-Newton damping (stable & dependency-free)
    for _ in range(45):
        gx = gy = gz = 0.0
        for (ax, ay, az, d, _), w in zip(anchors, weights):
            dx = x - ax
            dy = y - ay
            dz = (z - az) if solve_z else 0.0
            cur_d = math.sqrt(dx * dx + dy * dy + dz * dz) + 1e-6
            diff = cur_d - d
            gx += w * diff * (dx / cur_d)
            gy += w * diff * (dy / cur_d)
            if solve_z:
                gz += w * diff * (dz / cur_d)
        step = 0.65
        x -= step * gx / w_sum
        y -= step * gy / w_sum
        if solve_z:
            z -= step * gz / w_sum

    residuals = []
    for ax, ay, az, d, _ in anchors:
        cur_d = math.sqrt((x - ax) ** 2 + (y - ay) ** 2 + ((z - az) ** 2 if solve_z else 0.0))
        residuals.append(abs(cur_d - d))
    rmse = math.sqrt(sum(r * r for r in residuals) / len(residuals))
    return {
        "x": round(x, 2),
        "y": round(y, 2),
        "z": round(z, 2),
        "err_m": round(max(0.8, min(25.0, rmse)), 2),
        "fix_mode": "3D" if solve_z else "2D",
    }

def parse_airodump_csv(path):
    aps = []
    clients = []
    if not os.path.isfile(path):
        return aps, clients
    mode = None
    try:
        with open(path, "r", encoding="utf-8", errors="ignore") as f:
            for raw in f:
                line = raw.strip()
                if not line:
                    continue
                if line.startswith("BSSID,"):
                    mode = "AP"
                    continue
                if line.startswith("Station MAC,"):
                    mode = "CLIENT"
                    continue
                parts = [p.strip() for p in raw.split(",")]
                if mode == "AP" and len(parts) >= 14:
                    bssid = parts[0].upper()
                    if bssid.count(":") != 5:
                        continue
                    try:
                        ch = int(parts[3]) if parts[3] else 0
                    except ValueError:
                        ch = 0
                    try:
                        speed = int(parts[4]) if parts[4] else 0
                    except ValueError:
                        speed = 0
                    try:
                        pwr = int(parts[8]) if parts[8] else -100
                    except ValueError:
                        pwr = -100
                    if pwr == -1 or pwr < -110 or pwr >= 0:
                        pwr = -99
                    try:
                        beacons = int(parts[9]) if parts[9] else 0
                    except ValueError:
                        beacons = 0
                    try:
                        ivs = int(parts[10]) if parts[10] else 0
                    except ValueError:
                        ivs = 0
                    ssid = parts[13] if len(parts) > 13 and parts[13] else "<ukryta>"
                    aps.append({
                        "bssid": bssid,
                        "first_seen": parts[1],
                        "last_seen": parts[2],
                        "channel": ch,
                        "speed": speed,
                        "privacy": parts[5],
                        "cipher": parts[6],
                        "auth": parts[7],
                        "rssi": pwr,
                        "beacons": beacons,
                        "iv": ivs,
                        "ssid": ssid,
                    })
                elif mode == "CLIENT" and len(parts) >= 6:
                    mac = parts[0].upper()
                    if mac.count(":") != 5:
                        continue
                    try:
                        pwr = int(parts[3]) if parts[3] else -100
                    except ValueError:
                        pwr = -100
                    try:
                        pkts = int(parts[4]) if parts[4] else 0
                    except ValueError:
                        pkts = 0
                    assoc = parts[5]
                    probed = [x.strip() for x in parts[6:] if x.strip()]
                    clients.append({
                        "mac": mac,
                        "vendor": lookup_oui(mac),
                        "first_seen": parts[1],
                        "last_seen": parts[2],
                        "rssi": pwr,
                        "packets": pkts,
                        "bssid": assoc,
                        "probed": probed,
                    })
    except OSError:
        pass
    return aps, clients

def is_ar9271_monitor():
    try:
        for name in sorted(os.listdir("/sys/class/net/")):
            if name == "wlan0":
                continue
            tpath = f"/sys/class/net/{name}/type"
            if os.path.isfile(tpath):
                with open(tpath, "r", encoding="utf-8") as f:
                    if f.read().strip() == "803":
                        return name
    except OSError:
        pass
    return None

def bg_opi_collector():
    last_fallback_run = 0.0
    while True:
        try:
            now = time.time()
            # Choose freshest CSV between :5000's scan-01.csv and our fallback scan
            prim_mtime = os.path.getmtime(OPI_PRIMARY_CSV) if os.path.isfile(OPI_PRIMARY_CSV) else 0.0
            fb_mtime = os.path.getmtime(OPI_FALLBACK_CSV) if os.path.isfile(OPI_FALLBACK_CSV) else 0.0
            freshest_mtime = max(prim_mtime, fb_mtime)

            # Only run gentle fallback passive scan if :5000 hasn't scanned recently (>25s) and no airodump-ng runs
            settings = get_settings()
            if settings.get("opi_fallback_scan", 1.0) >= 0.5 and (now - freshest_mtime > 25.0) and (now - last_fallback_run > 15.0):
                pg = subprocess.run(["pgrep", "-x", "airodump-ng"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                mon = is_ar9271_monitor()
                if pg.returncode != 0 and mon:
                    last_fallback_run = now
                    for old in glob.glob(OPI_FALLBACK_PREFIX + "*"):
                        try:
                            os.remove(old)
                        except OSError:
                            pass
                    subprocess.run(
                        ["timeout", "6", "airodump-ng", mon, "-w", OPI_FALLBACK_PREFIX, "--output-format", "csv"],
                        stdout=subprocess.DEVNULL,
                        stderr=subprocess.DEVNULL,
                        timeout=10,
                    )
                    fb_mtime = os.path.getmtime(OPI_FALLBACK_CSV) if os.path.isfile(OPI_FALLBACK_CSV) else 0.0

            csv_to_read = OPI_FALLBACK_CSV if fb_mtime > prim_mtime else OPI_PRIMARY_CSV
            csv_mtime = max(fb_mtime, prim_mtime)
            aps, clients = parse_airodump_csv(csv_to_read)

            with state_lock:
                global opi_clients
                opi_clients = clients
                live_nodes[OPI_NODE_ID] = {
                    "node_id": OPI_NODE_ID,
                    "display_name": "Orange Pi (AR9271)",
                    "model": "Orange Pi Zero 3",
                    "source": "ar9271",
                    "ip": os.environ.get("OPI_DISPLAY_IP", "192.168.1.50"),
                    "bands": ["2.4 GHz"],
                    "last_seen": csv_mtime if csv_mtime > 0 else now,
                    "ap_count": len(aps),
                    "ble_count": 0,
                    "client_count": len(clients),
                    "battery_pct": None,
                    "has_gps": False,
                    "has_barometer": False,
                    "supports_rtt": False,
                    "csv_source": os.path.basename(csv_to_read),
                }
                for ap in aps:
                    bssid = ap["bssid"]
                    key = f"WIFI:{bssid}"
                    freq = channel_to_freq(ap["channel"])
                    band = freq_to_band(freq, ap["channel"])
                    sec = ap["privacy"] or ""
                    meta = ap_meta.setdefault(bssid, {"bssid": bssid, "vendor": lookup_oui(bssid)})
                    meta.update({
                        "ssid": ap["ssid"] if ap["ssid"] != "<ukryta>" or not meta.get("ssid") else meta["ssid"],
                        "vendor": lookup_oui(bssid),
                        "channel": ap["channel"] or meta.get("channel", 0),
                        "freq": freq or meta.get("freq", 0),
                        "band": band,
                        "privacy": sec or meta.get("privacy", ""),
                        "cipher": ap["cipher"] or meta.get("cipher", ""),
                        "auth": ap["auth"] or meta.get("auth", ""),
                        "speed": ap["speed"] or meta.get("speed", 0),
                        "beacons": ap["beacons"],
                        "iv": ap["iv"],
                        "first_seen": ap["first_seen"],
                        "last_seen": ap["last_seen"],
                    })
                    obs_ts = csv_mtime if csv_mtime > 0 else now
                    is_new_sample = record_obs(key, OPI_NODE_ID, ap["rssi"], obs_ts, tx_ref=None, supports_rtt=False)
                    check_ap_alerts(bssid, meta.get("ssid", ""), meta.get("privacy", ""))
                    if is_new_sample and ap["rssi"] > -105:
                        record_history(key, OPI_NODE_ID, ap["rssi"], obs_ts)
        except Exception:
            pass
        time.sleep(3.0)

def hash_pin(pin, salt_hex=None):
    salt = bytes.fromhex(salt_hex) if salt_hex else secrets.token_bytes(16)
    dk = hashlib.pbkdf2_hmac("sha256", pin.encode("utf-8"), salt, 120_000)
    return salt.hex(), dk.hex()

def verify_pin(pin, salt_hex, expected_hash_hex):
    _, dk_hex = hash_pin(pin, salt_hex)
    return hmac.compare_digest(dk_hex, expected_hash_hex)

def valid_pin(pin):
    return isinstance(pin, str) and pin.isdigit() and PIN_MIN_LEN <= len(pin) <= PIN_MAX_LEN

def valid_username(u):
    if not isinstance(u, str):
        return False
    u = u.strip()
    return 2 <= len(u) <= 32

def get_auth_user():
    with db_lock:
        conn = sqlite3.connect(DB_PATH)
        row = conn.execute(
            "SELECT username, pin_salt, pin_hash FROM auth_users WHERE id = 1"
        ).fetchone()
        conn.close()
    if not row:
        return None
    return {"username": row[0], "pin_salt": row[1], "pin_hash": row[2]}

def create_session(username):
    now = time.time()
    token = secrets.token_urlsafe(32)
    expires = now + SESSION_TTL_SEC
    with db_lock:
        conn = sqlite3.connect(DB_PATH)
        conn.execute("DELETE FROM auth_sessions WHERE expires_at <= ?", (now,))
        conn.execute(
            "INSERT INTO auth_sessions(token, username, created_at, expires_at) VALUES (?, ?, ?, ?)",
            (token, username, now, expires),
        )
        conn.commit()
        conn.close()
    return token

def get_session_user():
    token = request.cookies.get(SESSION_COOKIE, "")
    if not token:
        return None
    now = time.time()
    with db_lock:
        conn = sqlite3.connect(DB_PATH)
        row = conn.execute(
            "SELECT username, expires_at FROM auth_sessions WHERE token = ?", (token,)
        ).fetchone()
        conn.close()
    if not row or float(row[1]) <= now:
        return None
    return row[0]

def delete_session(token):
    if not token:
        return
    with db_lock:
        conn = sqlite3.connect(DB_PATH)
        conn.execute("DELETE FROM auth_sessions WHERE token = ?", (token,))
        conn.commit()
        conn.close()

def set_session_cookie(resp, token):
    resp.set_cookie(
        SESSION_COOKIE,
        token,
        httponly=True,
        samesite="Lax",
        max_age=int(SESSION_TTL_SEC),
        path="/",
    )
    return resp

def clear_session_cookie(resp):
    resp.delete_cookie(SESSION_COOKIE, path="/")
    return resp

def require_auth(fn):
    @wraps(fn)
    def wrapper(*args, **kwargs):
        if get_session_user() is None:
            return jsonify({
                "ok": False,
                "error": "auth_required",
                "configured": bool(get_auth_user()),
            }), 401
        return fn(*args, **kwargs)
    return wrapper

@app.route("/api/auth/status")
def api_auth_status():
    user = get_auth_user()
    sess_user = get_session_user()
    return jsonify({
        "ok": True,
        "configured": user is not None,
        "authenticated": sess_user is not None,
        "username": sess_user,
        "pin_min": PIN_MIN_LEN,
        "pin_max": PIN_MAX_LEN,
    })

@app.route("/api/auth/setup", methods=["POST"])
def api_auth_setup():
    if get_auth_user() is not None:
        return jsonify({"ok": False, "error": "already_configured"}), 409
    body = request.get_json(silent=True) or {}
    username = str(body.get("username") or "").strip()
    pin = str(body.get("pin") or "").strip()
    pin_confirm = str(body.get("pin_confirm") or "").strip()
    if not valid_username(username):
        return jsonify({"ok": False, "error": "invalid_username"}), 400
    if not valid_pin(pin):
        return jsonify({"ok": False, "error": "invalid_pin"}), 400
    if pin != pin_confirm:
        return jsonify({"ok": False, "error": "pin_mismatch"}), 400
    salt_hex, hash_hex = hash_pin(pin)
    with db_lock:
        conn = sqlite3.connect(DB_PATH)
        conn.execute(
            "INSERT INTO auth_users(id, username, pin_salt, pin_hash, updated_at) VALUES (1, ?, ?, ?, ?)",
            (username, salt_hex, hash_hex, time.time()),
        )
        conn.commit()
        conn.close()
    token = create_session(username)
    resp = make_response(jsonify({"ok": True, "username": username}))
    return set_session_cookie(resp, token)

@app.route("/api/auth/login", methods=["POST"])
def api_auth_login():
    ip = request.remote_addr or "local"
    now = time.time()
    with auth_lock:
        fails, lock_until = login_fails.get(ip, (0, 0.0))
        if lock_until > now:
            return jsonify({
                "ok": False,
                "error": "locked",
                "retry_after": int(math.ceil(lock_until - now)),
            }), 429

    user = get_auth_user()
    if user is None:
        return jsonify({"ok": False, "error": "not_configured"}), 400

    body = request.get_json(silent=True) or {}
    username = str(body.get("username") or "").strip()
    pin = str(body.get("pin") or "").strip()

    user_ok = hmac.compare_digest(username.lower(), user["username"].lower())
    pin_ok = verify_pin(pin, user["pin_salt"], user["pin_hash"]) if valid_pin(pin) else False
    if not (user_ok and pin_ok):
        with auth_lock:
            fails, _ = login_fails.get(ip, (0, 0.0))
            fails += 1
            if fails >= LOGIN_MAX_FAILS:
                login_fails[ip] = (0, now + LOGIN_LOCKOUT_SEC)
                return jsonify({
                    "ok": False,
                    "error": "locked",
                    "retry_after": int(LOGIN_LOCKOUT_SEC),
                }), 429
            login_fails[ip] = (fails, 0.0)
        return jsonify({"ok": False, "error": "invalid_credentials"}), 401

    with auth_lock:
        login_fails.pop(ip, None)
    token = create_session(user["username"])
    resp = make_response(jsonify({"ok": True, "username": user["username"]}))
    return set_session_cookie(resp, token)

@app.route("/api/auth/logout", methods=["POST"])
def api_auth_logout():
    token = request.cookies.get(SESSION_COOKIE, "")
    delete_session(token)
    resp = make_response(jsonify({"ok": True}))
    return clear_session_cookie(resp)

@app.route("/api/auth/update", methods=["POST"])
@require_auth
def api_auth_update():
    user = get_auth_user()
    if user is None:
        return jsonify({"ok": False, "error": "not_configured"}), 400
    body = request.get_json(silent=True) or {}
    current_pin = str(body.get("current_pin") or "").strip()
    new_username = str(body.get("new_username") or user["username"]).strip()
    new_pin = str(body.get("new_pin") or "").strip()
    new_pin_confirm = str(body.get("new_pin_confirm") or "").strip()

    if not valid_pin(current_pin) or not verify_pin(current_pin, user["pin_salt"], user["pin_hash"]):
        return jsonify({"ok": False, "error": "wrong_current_pin"}), 401
    if not valid_username(new_username):
        return jsonify({"ok": False, "error": "invalid_username"}), 400

    salt_hex, hash_hex = user["pin_salt"], user["pin_hash"]
    if new_pin:
        if not valid_pin(new_pin):
            return jsonify({"ok": False, "error": "invalid_pin"}), 400
        if new_pin != new_pin_confirm:
            return jsonify({"ok": False, "error": "pin_mismatch"}), 400
        salt_hex, hash_hex = hash_pin(new_pin)

    keep_token = request.cookies.get(SESSION_COOKIE, "")
    with db_lock:
        conn = sqlite3.connect(DB_PATH)
        conn.execute(
            "UPDATE auth_users SET username = ?, pin_salt = ?, pin_hash = ?, updated_at = ? WHERE id = 1",
            (new_username, salt_hex, hash_hex, time.time()),
        )
        if keep_token:
            conn.execute("DELETE FROM auth_sessions WHERE token != ?", (keep_token,))
            conn.execute("UPDATE auth_sessions SET username = ? WHERE token = ?", (new_username, keep_token))
        conn.commit()
        conn.close()
    return jsonify({"ok": True, "username": new_username})

@app.route("/")
def index():
    return render_template("index.html")

@app.route("/api/ingest", methods=["POST"])
def api_ingest():
    payload = request.get_json(silent=True) or {}
    node = payload.get("node") or {}
    obs_list = payload.get("observations") or []

    node_id = str(node.get("nodeId") or "").strip()[:64]
    if not node_id:
        return jsonify({"ok": False, "error": "Brak nodeId"}), 400
    display_name = str(node.get("displayName") or node_id).strip()[:40]
    now = time.time()

    with state_lock:
        existing_cfgs = get_node_configs()
        if node_id not in existing_cfgs:
            ensure_node_config(node_id, display_name, default_index=len(existing_cfgs))

        wifi_cnt = 0
        ble_cnt = 0
        bands_seen = set()

        for ob in obs_list:
            is_wifi = bool(ob.get("isWifi", True))
            mac = str(ob.get("macAddress") or "").upper().strip()
            if mac.count(":") != 5:
                continue
            try:
                rssi = int(ob.get("rssiDbm", -100))
            except (ValueError, TypeError):
                continue
            if rssi >= 0 or rssi < -115:
                continue
            tx_pow = ob.get("txPowerDbm")
            try:
                tx_pow = int(tx_pow) if tx_pow is not None else None
            except (ValueError, TypeError):
                tx_pow = None

            if is_wifi:
                wifi_cnt += 1
                key = f"WIFI:{mac}"
                freq = int(ob.get("frequencyMhz") or 0)
                ch = int(ob.get("channel") or 0)
                band = str(ob.get("bandLabel") or freq_to_band(freq, ch))
                bands_seen.add(band)
                ssid = str(ob.get("displayName") or "").strip()
                if not ssid or ssid == "<Hidden SSID>":
                    ssid = "<ukryta>"
                sec = str(ob.get("securityProtocol") or "")
                vendor = str(ob.get("vendor") or "")
                if not vendor or vendor == "Unknown":
                    vendor = lookup_oui(mac)
                std = str(ob.get("wifiStandard") or "")
                cw = str(ob.get("channelWidth") or "")
                rtt = bool(ob.get("supportsRtt", False))

                meta = ap_meta.setdefault(mac, {"bssid": mac, "vendor": vendor})
                meta["vendor"] = vendor if vendor != "Nieznany" else meta.get("vendor", "Nieznany")
                if ssid != "<ukryta>" or not meta.get("ssid"):
                    meta["ssid"] = ssid
                if ch:
                    meta["channel"] = ch
                if freq:
                    meta["freq"] = freq
                meta["band"] = band
                if sec:
                    meta["privacy"] = sec
                if std:
                    meta["wifi_standard"] = std
                if cw:
                    meta["channel_width"] = cw
                if rtt:
                    meta["supports_rtt"] = True
                meta["last_seen"] = datetime.now().strftime("%Y-%m-%d %H:%M:%S")
                if not meta.get("first_seen"):
                    meta["first_seen"] = meta["last_seen"]

                record_obs(key, node_id, rssi, now, tx_ref=None, supports_rtt=rtt)
                check_ap_alerts(mac, meta.get("ssid", ""), meta.get("privacy", ""))
                record_history(key, node_id, rssi, now)
            else:
                ble_cnt += 1
                key = f"BLE:{mac}"
                bname = str(ob.get("displayName") or "").strip()
                vendor = str(ob.get("vendor") or "")
                if not vendor or vendor == "Unknown":
                    vendor = lookup_oui(mac)
                meta = ap_meta.setdefault(key, {"mac": mac, "is_ble": True})
                meta.update({
                    "mac": mac,
                    "is_ble": True,
                    "name": bname or meta.get("name") or f"{vendor} BLE",
                    "vendor": vendor if vendor != "Nieznany" else meta.get("vendor", "Nieznany"),
                    "type": str(ob.get("type") or meta.get("type") or "UNKNOWN"),
                    "protocol": str(ob.get("securityProtocol") or meta.get("protocol") or "BLE"),
                    "last_seen": datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
                })
                record_obs(key, node_id, rssi, now, tx_ref=tx_pow, supports_rtt=False)

        raw_bat = node.get("batteryPct")
        bat_pct = None
        if raw_bat is not None:
            try:
                bval = int(round(float(raw_bat)))
                if 0 <= bval <= 100:
                    bat_pct = bval
            except (ValueError, TypeError):
                bat_pct = None

        if bat_pct is not None:
            if bat_pct <= LOW_BATTERY_PCT and node_id not in low_battery_alerted:
                low_battery_alerted.add(node_id)
                push_alert(
                    "danger",
                    "LOW_BAT",
                    f"Niska bateria: {display_name} ({bat_pct}%) — podłącz ładowarkę!",
                    "",
                )
            elif bat_pct >= 25 and node_id in low_battery_alerted:
                low_battery_alerted.discard(node_id)

        live_nodes[node_id] = {
            "node_id": node_id,
            "display_name": display_name,
            "model": str(node.get("model") or display_name),
            "source": "android",
            "ip": request.remote_addr or str(node.get("ip") or ""),
            "bands": sorted(bands_seen) if bands_seen else ["2.4 GHz", "5 GHz"],
            "last_seen": now,
            "ap_count": wifi_cnt,
            "ble_count": ble_cnt,
            "client_count": 0,
            "battery_pct": bat_pct,
            "has_gps": bool(node.get("hasValidGps", False)),
            "lat": node.get("lat"),
            "lon": node.get("lon"),
            "gps_accuracy_m": node.get("gpsAccuracyM"),
            "alt_gps_m": node.get("altGpsM"),
            "has_barometer": bool(node.get("hasBarometer", False)),
            "pressure_hpa": node.get("pressureHpa"),
            "relative_alt_m": node.get("relativeAltM"),
            "azimuth_deg": node.get("azimuthDeg"),
            "pitch_deg": node.get("pitchDeg"),
            "supports_rtt": bool(node.get("supportsWifiRtt", False)),
        }

    return jsonify({"ok": True, "node_id": node_id, "wifi": wifi_cnt, "ble": ble_cnt, "ts": now})

@app.route("/api/state")
@require_auth
def api_state():
    now = time.time()
    settings = get_settings()
    node_cfgs = get_node_configs()

    with state_lock:
        # Build nodes list
        nodes_out = []
        all_nids = sorted(set(node_cfgs.keys()) | set(live_nodes.keys()))
        for nid in all_nids:
            cfg = node_cfgs.get(nid, {"node_id": nid, "display_name": nid, "x": 0.0, "y": 0.0, "z": 1.0, "color": "#22d3ee"})
            rt = live_nodes.get(nid, {})
            last_seen = float(rt.get("last_seen", 0.0))
            age = round(now - last_seen, 1) if last_seen > 0 else None
            online = (age is not None and age <= NODE_TTL_SEC)
            nodes_out.append({
                "node_id": nid,
                "display_name": cfg["display_name"],
                "x": cfg["x"],
                "y": cfg["y"],
                "z": cfg["z"],
                "color": cfg["color"],
                "online": online,
                "age_sec": age,
                "source": rt.get("source", "config"),
                "model": rt.get("model", ""),
                "ip": rt.get("ip", ""),
                "bands": rt.get("bands", []),
                "ap_count": rt.get("ap_count", 0),
                "ble_count": rt.get("ble_count", 0),
                "client_count": rt.get("client_count", 0),
                "battery_pct": rt.get("battery_pct"),
                "has_gps": rt.get("has_gps", False),
                "lat": rt.get("lat"),
                "lon": rt.get("lon"),
                "gps_accuracy_m": rt.get("gps_accuracy_m"),
                "alt_gps_m": rt.get("alt_gps_m"),
                "has_barometer": rt.get("has_barometer", False),
                "pressure_hpa": rt.get("pressure_hpa"),
                "relative_alt_m": rt.get("relative_alt_m"),
                "azimuth_deg": rt.get("azimuth_deg"),
                "pitch_deg": rt.get("pitch_deg"),
                "supports_rtt": rt.get("supports_rtt", False),
                "csv_source": rt.get("csv_source", ""),
            })

        aps_out = []
        ble_out = []
        ch24_scores = {ch: {"count": 0, "score": 0.0, "ssids": []} for ch in range(1, 14)}
        ch5_scores = {}

        for key, obs_map in list(live_obs.items()):
            # Filter fresh observations
            fresh = []
            for nid, ob in list(obs_map.items()):
                age = now - ob["ts"]
                if age <= OBS_TTL_SEC:
                    fresh.append((nid, ob, age))
                else:
                    obs_map.pop(nid, None)
            if not fresh:
                continue

            if key.startswith("WIFI:"):
                bssid = key[5:]
                meta = ap_meta.get(bssid, {})
                band = meta.get("band", "2.4 GHz")
                ch = int(meta.get("channel") or 0)
                obs_out = []
                anchors = []
                best_rssi = -120
                for nid, ob, age in fresh:
                    r = smooth_obs_rssi(ob, now, nid)
                    raw_r = int(ob["rssi"])
                    best_rssi = max(best_rssi, r)
                    d = estimate_distance_m(r, band, settings, ob.get("tx_ref"))
                    ncfg = node_cfgs.get(nid, {"x": 0.0, "y": 0.0, "z": 1.0, "display_name": nid, "color": "#22d3ee"})
                    obs_out.append({
                        "node_id": nid,
                        "node_name": ncfg["display_name"],
                        "color": ncfg["color"],
                        "rssi": r,
                        "raw_rssi": raw_r,
                        "dist_m": round(d, 1),
                        "age_sec": round(age, 1),
                    })
                    anchors.append((ncfg["x"], ncfg["y"], ncfg["z"], d, r))
                obs_out.sort(key=lambda x: x["rssi"], reverse=True)
                fix = solve_trilateration(anchors)
                best_dist = estimate_distance_m(best_rssi, band, settings)

                vendor = meta.get("vendor", lookup_oui(bssid))
                std = meta.get("wifi_standard", "")
                icon, dt_pl, dt_en = guess_device_type(True, bssid, meta.get("ssid", ""), vendor, std, band, meta.get("privacy", ""))
                ap_obj = {
                    "target_key": key,
                    "bssid": bssid,
                    "ssid": meta.get("ssid", "<ukryta>"),
                    "vendor": vendor,
                    "device_icon": icon,
                    "device_type_pl": dt_pl,
                    "device_type_en": dt_en,
                    "band": band,
                    "channel": ch,
                    "freq": meta.get("freq", channel_to_freq(ch)),
                    "wifi_standard": meta.get("wifi_standard", ""),
                    "channel_width": meta.get("channel_width", ""),
                    "supports_rtt": bool(meta.get("supports_rtt", False)),
                    "privacy": meta.get("privacy", ""),
                    "cipher": meta.get("cipher", ""),
                    "auth": meta.get("auth", ""),
                    "speed": meta.get("speed", 0),
                    "beacons": meta.get("beacons", 0),
                    "iv": meta.get("iv", 0),
                    "first_seen": meta.get("first_seen", ""),
                    "last_seen": meta.get("last_seen", ""),
                    "best_rssi": best_rssi,
                    "est_dist_m": round(best_dist, 1),
                    "zone": distance_zone(best_rssi),
                    "observer_count": len(obs_out),
                    "observers": obs_out,
                    "fix": fix,
                }
                aps_out.append(ap_obj)

                # Channel congestion scoring (power-weighted linear energy + overlap on 2.4 GHz)
                if band == "2.4 GHz" and 1 <= ch <= 13:
                    energy = max(0.05, (best_rssi + 100.0) / 50.0)
                    ch24_scores[ch]["count"] += 1
                    ch24_scores[ch]["ssids"].append(ap_obj["ssid"])
                    for c_idx in range(1, 14):
                        dist_ch = abs(c_idx - ch)
                        if dist_ch == 0:
                            ch24_scores[c_idx]["score"] += energy * 1.0
                        elif dist_ch == 1:
                            ch24_scores[c_idx]["score"] += energy * 0.6
                        elif dist_ch == 2:
                            ch24_scores[c_idx]["score"] += energy * 0.25
                elif band == "5 GHz" and ch > 0:
                    entry = ch5_scores.setdefault(ch, {"count": 0, "score": 0.0, "ssids": []})
                    energy = max(0.05, (best_rssi + 100.0) / 50.0)
                    entry["count"] += 1
                    entry["score"] += energy
                    entry["ssids"].append(ap_obj["ssid"])

            elif key.startswith("BLE:"):
                meta = ap_meta.get(key, {})
                obs_out = []
                anchors = []
                best_rssi = -120
                for nid, ob, age in fresh:
                    r = smooth_obs_rssi(ob, now, nid)
                    raw_r = int(ob["rssi"])
                    best_rssi = max(best_rssi, r)
                    d = estimate_distance_m(r, "BLE", settings, ob.get("tx_ref"))
                    ncfg = node_cfgs.get(nid, {"x": 0.0, "y": 0.0, "z": 1.0, "display_name": nid, "color": "#a855f7"})
                    obs_out.append({
                        "node_id": nid,
                        "node_name": ncfg["display_name"],
                        "color": ncfg["color"],
                        "rssi": r,
                        "raw_rssi": raw_r,
                        "dist_m": round(d, 1),
                        "age_sec": round(age, 1),
                    })
                    anchors.append((ncfg["x"], ncfg["y"], ncfg["z"], d, r))
                fix = solve_trilateration(anchors)
                bvendor = meta.get("vendor", "Nieznany")
                bname = meta.get("name", "BLE")
                btype = meta.get("type", "UNKNOWN")
                bicon, bdt_pl, bdt_en = guess_device_type(False, meta.get("mac", key[4:]), bname, bvendor, ble_type=btype)
                ble_out.append({
                    "target_key": key,
                    "mac": meta.get("mac", key[4:]),
                    "name": bname,
                    "vendor": bvendor,
                    "device_icon": bicon,
                    "device_type_pl": bdt_pl,
                    "device_type_en": bdt_en,
                    "type": btype,
                    "protocol": meta.get("protocol", "BLE"),
                    "best_rssi": best_rssi,
                    "est_dist_m": round(estimate_distance_m(best_rssi, "BLE", settings), 1),
                    "zone": distance_zone(best_rssi),
                    "observer_count": len(obs_out),
                    "observers": obs_out,
                    "fix": fix,
                    "last_seen": meta.get("last_seen", ""),
                })

        clients_out = list(opi_clients)

    aps_out.sort(key=lambda x: x["best_rssi"], reverse=True)
    ble_out.sort(key=lambda x: x["best_rssi"], reverse=True)

    # Recommend cleanest standard non-overlapping 2.4 GHz channel (1, 6, 11)
    best_ch24 = min([1, 6, 11], key=lambda c: ch24_scores[c]["score"])

    with db_lock:
        conn = sqlite3.connect(DB_PATH)
        alert_rows = conn.execute(
            "SELECT id, ts, level, kind, message, bssid FROM alerts ORDER BY id DESC LIMIT 40"
        ).fetchall()
        conn.close()
    alerts_out = [
        {"id": r[0], "ts": r[1], "time": datetime.fromtimestamp(r[1]).strftime("%H:%M:%S"),
         "level": r[2], "kind": r[3], "message": r[4], "bssid": r[5]}
        for r in alert_rows
    ]

    low_battery_nodes = [
        {
            "node_id": n["node_id"],
            "display_name": n["display_name"],
            "battery_pct": n["battery_pct"],
            "online": n["online"],
        }
        for n in nodes_out
        if n.get("battery_pct") is not None and n["battery_pct"] <= LOW_BATTERY_PCT
    ]

    return jsonify({
        "ts": now,
        "server_time": datetime.now().strftime("%H:%M:%S"),
        "settings": settings,
        "floorplan": get_floorplan(),
        "nodes": nodes_out,
        "low_battery_nodes": low_battery_nodes,
        "aps": aps_out,
        "clients": clients_out,
        "ble": ble_out,
        "channels_24": [
            {"channel": ch, "count": ch24_scores[ch]["count"],
             "score": round(ch24_scores[ch]["score"], 2), "ssids": ch24_scores[ch]["ssids"][:6]}
            for ch in range(1, 14)
        ],
        "channels_5": [
            {"channel": ch, "count": ch5_scores[ch]["count"],
             "score": round(ch5_scores[ch]["score"], 2), "ssids": ch5_scores[ch]["ssids"][:6]}
            for ch in sorted(ch5_scores.keys())
        ],
        "best_ch24": best_ch24,
        "alerts": alerts_out,
        "summary": {
            "ap_total": len(aps_out),
            "ap_24": sum(1 for a in aps_out if a["band"] == "2.4 GHz"),
            "ap_5": sum(1 for a in aps_out if a["band"] == "5 GHz"),
            "ap_multi_node": sum(1 for a in aps_out if a["observer_count"] >= 2),
            "ap_3d_locked": sum(1 for a in aps_out if a["observer_count"] >= 3),
            "clients_total": len(clients_out),
            "ble_total": len(ble_out),
            "nodes_online": sum(1 for n in nodes_out if n["online"]),
            "battery_low_count": len(low_battery_nodes),
        },
    })

@app.route("/api/history")
@require_auth
def api_history():
    key = request.args.get("key", "").strip()
    if not key:
        return jsonify({"series": {}})
    since = time.time() - 3600.0  # last 1h for chart
    with db_lock:
        conn = sqlite3.connect(DB_PATH)
        rows = conn.execute(
            "SELECT ts, node_id, rssi FROM rssi_history WHERE target_key = ? AND ts >= ? ORDER BY ts ASC",
            (key, since),
        ).fetchall()
        conn.close()
    series = {}
    for ts, nid, rssi in rows:
        series.setdefault(nid, []).append({"ts": ts, "t": datetime.fromtimestamp(ts).strftime("%H:%M:%S"), "rssi": rssi})
    return jsonify({"key": key, "series": series})

@app.route("/api/nodes/config", methods=["POST"])
@require_auth
def api_nodes_config():
    body = request.get_json(silent=True) or {}
    nodes = body.get("nodes") or []
    settings = body.get("settings") or {}
    with db_lock:
        conn = sqlite3.connect(DB_PATH)
        for n in nodes:
            nid = str(n.get("node_id") or "").strip()
            if not nid:
                continue
            conn.execute("""
                INSERT INTO node_configs(node_id, display_name, x, y, z, color, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(node_id) DO UPDATE SET
                    display_name = excluded.display_name,
                    x = excluded.x,
                    y = excluded.y,
                    z = excluded.z,
                    color = excluded.color,
                    updated_at = excluded.updated_at
            """, (
                nid,
                str(n.get("display_name") or nid)[:40],
                float(n.get("x", 0.0)),
                float(n.get("y", 0.0)),
                float(n.get("z", 1.0)),
                str(n.get("color") or "#22d3ee"),
                time.time(),
            ))
        for k in ("tx_ref_24", "tx_ref_5", "tx_ref_ble", "path_loss_n", "opi_fallback_scan", "apt_width_m", "apt_depth_m", "north_offset_deg"):
            if k in settings:
                conn.execute(
                    "INSERT INTO settings(key, value) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
                    (k, str(float(settings[k]))),
                )
        conn.commit()
        conn.close()
    return jsonify({"ok": True})

@app.route("/api/floorplan", methods=["GET"])
@require_auth
def api_floorplan_get():
    return jsonify({"ok": True, "floorplan": get_floorplan(), "default_floorplan": DEFAULT_FLOORPLAN})

@app.route("/api/floorplan", methods=["POST"])
@require_auth
def api_floorplan_save():
    body = request.get_json(silent=True) or {}
    saved = save_floorplan(body)
    return jsonify({"ok": True, "floorplan": saved})

@app.route("/api/floorplan/upload", methods=["POST"])
@require_auth
def api_floorplan_upload():
    f = request.files.get("file")
    if not f or not f.filename:
        return jsonify({"ok": False, "error": "missing_file"}), 400
    purpose = (request.form.get("purpose") or "object").strip().lower()
    raw = f.read()
    if not raw or len(raw) > 8 * 1024 * 1024:
        return jsonify({"ok": False, "error": "invalid_size"}), 400
    ext = _sniff_image_ext(raw[:16])
    if ext not in ALLOWED_IMG_EXTS:
        return jsonify({"ok": False, "error": "unsupported_format"}), 400
    os.makedirs(UPLOADS_DIR, exist_ok=True)
    if purpose == "bg":
        fname = f"floorplan_bg_{secrets.token_hex(4)}{ext}"
    else:
        fname = f"obj_{secrets.token_hex(6)}{ext}"
    path = os.path.join(UPLOADS_DIR, fname)
    with open(path, "wb") as out:
        out.write(raw)
    url = f"/api/uploads/{fname}"
    if purpose == "bg":
        fp = get_floorplan()
        fp["bg_image_url"] = url
        fp = save_floorplan(fp)
        return jsonify({"ok": True, "url": url, "floorplan": fp})
    return jsonify({"ok": True, "url": url})

@app.route("/api/floorplan/bg/clear", methods=["POST"])
@require_auth
def api_floorplan_bg_clear():
    fp = get_floorplan()
    fp["bg_image_url"] = ""
    fp = save_floorplan(fp)
    return jsonify({"ok": True, "floorplan": fp})

@app.route("/api/uploads/<path:filename>", methods=["GET"])
@require_auth
def api_uploads_get(filename):
    safe = os.path.basename(filename)
    if safe != filename or not SAFE_UPLOAD_RE.match(safe):
        return jsonify({"ok": False, "error": "invalid_filename"}), 400
    return send_from_directory(UPLOADS_DIR, safe)

@app.route("/api/alerts/clear", methods=["POST"])
@require_auth
def api_alerts_clear():
    with db_lock:
        conn = sqlite3.connect(DB_PATH)
        conn.execute("DELETE FROM alerts")
        conn.commit()
        conn.close()
    return jsonify({"ok": True})

if __name__ == "__main__":
    init_db()
    load_external_oui()
    threading.Thread(target=bg_opi_collector, daemon=True).start()
    print("WiFi Diag 3D (passive) running on http://0.0.0.0:5055")
    app.run(host="0.0.0.0", port=5055, debug=False, threaded=True)
