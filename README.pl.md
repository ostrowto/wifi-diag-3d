# WiFi Diag 3D

<p>
  <a href="README.md">🇬🇧 English</a> &nbsp;|&nbsp;
  <a href="README.de.md">🇩🇪 Deutsch</a> &nbsp;|&nbsp;
  <strong>🇵🇱 Polski</strong>
</p>

**100% pasywny, edukacyjno-diagnostyczny system lokalizacji i wizualizacji sieci Wi-Fi (2.4 / 5 GHz) oraz BLE w przestrzeni 2D / 3D — z różą kierunków, wysokością m n.p.m. i wbudowanym edytorem własnego planu mieszkania.**

Projekt składa się z dwóch części:
- **`server/`** — lekki panel webowy w **Python/Flask + SQLite 3** uruchamiany np. na **Orange Pi / Raspberry Pi / dowolnym Linuksie** (opcjonalnie z kartą USB w trybie monitor `AR9271` do podglądu klientów i ramek `airodump-ng`).
- **`android-node/`** — aplikacja Android (**DroidTriangulator**, Jetpack Compose / Kotlin) uruchamiana na **osobnych, dedykowanych smartfonach** pełniących rolę czujników RF (Wi-Fi + BLE + bateria + GPS/wysokość n.p.m./barometr/kompas/RTT).

> ⚠️ **Charakter pasywny i edukacyjny:** System wyłącznie **nasłuchuje** (pasywne skanowanie beaconów i reklam BLE). Nie wykonuje żadnych ataków, wstrzykiwania ramek, deautoryzacji ani prób łączenia się z obcymi sieciami.

---

## 🛠️ Wymagany sprzęt i antena (przeczytaj najpierw!)

Żeby system działał poprawnie i dawał wiarygodne wyniki, wybierz jeden z dwóch wariantów:

### Wariant A — Podstawowy (bez karty USB)
- **Serwer:** Orange Pi / Raspberry Pi / stary laptop z Linuxem (Python 3.10+, Flask) w tej samej sieci Wi-Fi/LAN.
- **Osobne smartfony Android (węzły pomiarowe):** minimum **2 telefony** (tryb `2-NODE` — okręgi odległości), zalecane **3–4 osobne telefony** (trilateracja `2D`, a przy różnicy wysokości `Z` również **`3D`**).
  - Android 8.0+ (API 26+), włączone Wi-Fi, Bluetooth i Lokalizacja.
  - **Stałe zasilanie** (ładowarka USB lub powerbank) — skanowanie w tle zużywa baterię.
  - Nie używaj swojego głównego telefonu noszonego w kieszeni — węzły muszą stać **nieruchomo** w różnych narożnikach i najlepiej na różnych wysokościach (np. `0.2 m`, `1.2 m`, `2.0 m`).

### Wariant B — Rozszerzony (z pasywną kartą Wi-Fi USB + antena)
Wszystko z Wariantu A, **plus**:
- **Karta Wi-Fi USB z trybem monitor (chipset `Atheros AR9271`):**
  - Sprawdzony wybór: **Alfa AWUS036NHA** albo **TP-Link TL-WN722N — UWAGA: wyłącznie wersja sprzętowa `v1`** *(wersje `v2`/`v3` mają inny chipset Realtek i nie działają natywnie z `ath9k_htc`!)*.
  - Karta `AR9271` pracuje w paśmie **2.4 GHz** (zbiera klientów, ramki probe/data i `airodump-ng` CSV); pasmo **5 GHz** i **BLE** nadal zbierają smartfony Android.
  - *Alternatywa dual-band (2.4 + 5 GHz w trybie monitor):* karta USB na chipsecie **MediaTek `MT7612U`** (np. Alfa AWUS036ACM).
- **Antena — jaka jest najlepsza?**
  - ✅ **Antena dookólna (omnidirectional) `RP-SMA`, 2.4 GHz, zysk `2–5 dBi`** (standardowy „bat” dołączany do karty lub lekka antena na kablu/podstawce). Zapewnia równomierny odbiór **360°**, dzięki czemu estymacja odległości z RSSI jest uczciwa we wszystkich kierunkach.
  - ❌ **Nie używaj anteny kierunkowej** (panelowej / Yagi) do triangulacji — sztucznie wzmacnia sygnał tylko z jednej strony i przekłamuje odległości wszystkich sieci.
  - Jeśli używasz przedłużacza USB do karty, weź krótki kabel ekranowany (`1–1,5 m`) — unikniesz zakłóceń i odsuniesz antenę od metalowej obudowy/komputera.

### Krótka checklista przed startem
1. Komputer/SBC z Linuxem i adresem IP w lokalnej sieci (np. `192.168.1.50`).
2. **2–4 osobne telefony Android** + ładowarki USB / powerbanki.
3. *(Opcjonalnie)* Karta **`AR9271`** + **antena dookólna `RP-SMA` 2–5 dBi**.
4. Miarka budowlana (taśma) do zmierzenia długości/szerokości mieszkania i współrzędnych `(X, Y, Z)` telefonów.

---

## 📸 Zrzuty ekranu (dane demonstracyjne / zanonimizowane)

### 1. Plan mieszkania 2D + róża kierunków + wysokość m n.p.m.
Widok główny z rzutem 2D, obracaną **różą kierunków (`N/E/S/W`)**, plakietką **wysokości z GPS (`m n.p.m.`)**, 4 węzłami pomiarowymi (w tym czerwony alert niskiej baterii **≤ 20%**), wybranym celem `3D` i wykresem `RSSI History`.

![Widok planu 2D](docs/01-dashboard-2d-plan.png)

### 2. Widok 3D Orbit + tryb izolacji (prawy przycisk myszy)
Obracalna scena 3D z **dynamicznie obracaną różą kierunków**, izolacją wybranego punktu (`Wyszarz` / `Ukryj`) oraz etykietami odległości i tłumienia.

![Widok 3D Orbit i tryb izolacji](docs/02-focus-3d-orbit.png)

### 3. Edytor własnego planu mieszkania, obiektów i zdjęć z komórki
Otwierany z menu **`⚙ Ustawienia → Edytor planu / wgraj mapkę lub zdjęcia`**. Pozwala wgrać zdjęcie rzutu/szkicu, skalibrować skalę 2 kliknięciami, narysować ściany (wyciągane w 3D), pokoje oraz obiekty z przypiętymi zdjęciami z telefonu.

![Edytor planu mieszkania](docs/04-floorplan-editor.png)

### 4. Interaktywna autoprezentacja (14 kroków) + tryb edukacyjny
Półprzezroczysta warstwa prezentacyjna (PL / EN) krok po kroku tłumacząca każdą sekcję dashboardu — idealna dla studentów lub przy pierwszym uruchomieniu.

![Interaktywna autoprezentacja](docs/03-guided-tour.png)

---

## 🗺️ Jak zrobić własny plan mieszkania (i czy zdjęcia z komórki pomagają?)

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

---

## 🏗️ Architektura

```mermaid
flowchart LR
    P1["Smartfon A (Android)<br/>Wi-Fi + BLE + GPS/n.p.m. + bateria"] -->|"HTTP POST /api/ingest"| S["Serwer Flask (:5055)<br/>SQLite + Trilateracja + Plan"]
    P2["Smartfon B (Android)<br/>Wi-Fi + BLE + GPS/n.p.m. + bateria"] -->|"HTTP POST /api/ingest"| S
    P3["Smartfon C (Android)<br/>Wi-Fi + BLE + GPS/n.p.m. + bateria"] -->|"HTTP POST /api/ingest"| S
    M["Opcjonalnie: Karta AR9271<br/>antena dookólna 2.4 GHz (airodump-ng)"] -->|"scan-01.csv"| S
    S -->|"API + cookie sesji PIN + uploads"| UI["Przeglądarka WWW<br/>2D/3D + Kompas + Edytor planu + PL/EN"]
```

---

## ✨ Najważniejsze funkcje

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

---

## 📁 Struktura repozytorium

```text
wifi-diag-3d/
├── server/
│   ├── app.py                   # Backend Flask + SQLite + auth PIN + trilateracja + /api/floorplan + uploads
│   ├── schema.sql               # Referencyjny schemat SQLite 3 (tabele, indeks, domyślne wartości seed)
│   ├── templates/index.html     # Interfejs WWW (Canvas 2D/3D, kompas, edytor planu, i18n PL/EN, Tour)
│   ├── requirements.txt         # Zależności Python (flask>=3.0.0)
│   └── wifi-diag-3d.service     # Przykładowa usługa systemd dla Linux / Orange Pi
├── android-node/
│   ├── settings.gradle.kts      # Samodzielny projekt Android Studio
│   ├── build.gradle.kts
│   ├── gradle/                  # Gradle wrapper + libs.versions.toml
│   └── droidtriangulator/       # Kod źródłowy aplikacji Android (Kotlin + Compose)
├── docs/
│   ├── 01-dashboard-2d-plan.png
│   ├── 02-focus-3d-orbit.png
│   ├── 03-guided-tour.png
│   └── 04-floorplan-editor.png
├── LICENSE                      # MIT
├── README.md                    # Dokumentacja angielska
├── README.de.md                 # Dokumentacja niemiecka
└── README.pl.md                 # Dokumentacja polska
```

---

## 🚀 Szybki start

### Krok 1 — Serwer na Orange Pi / Raspberry Pi / Linux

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

Otwórz w przeglądarce: **`http://<IP_SERWERA>:5055`**.  
Przy pierwszym uruchomieniu panel poprosi o ustawienie **loginu i PIN-u** (4–8 cyfr).

#### Uruchomienie jako usługa `systemd` (autostart)
Skopiuj pliki z `server/` do `/opt/wifi_diag_3d/`, dostosuj `OPI_DISPLAY_IP` w `wifi-diag-3d.service`, a następnie:

```bash
sudo cp server/wifi-diag-3d.service /etc/systemd/system/
sudo systemctl daemon-reload
sudo systemctl enable --now wifi-diag-3d.service
```

| Zmienna środowiskowa | Domyślna wartość | Opis |
|---|---|---|
| `OPI_DISPLAY_IP` | `192.168.1.50` | Adres IP serwera pokazywany w UI |
| `WIFI_DIAG_BASE_DIR` | `/opt/wifi_diag_3d` | Katalog na bazę `diag.db` oraz folder `uploads/` (zdjęcia planu i obiektów) |
| `OPI_PRIMARY_CSV` | *(brak / opcjonalny)* | Ścieżka do pliku CSV z pasywnego `airodump-ng` |

### Krok 2 — Aplikacja Android na osobnych telefonach (`android-node/`)

1. Otwórz folder **`android-node/`** bezpośrednio w **Android Studio**.
2. W aplikacji ustaw adres docelowy serwera (lub zmień domyślną stałą `DEFAULT_OPI_URL` w [TriangulatorEngine.kt](android-node/droidtriangulator/src/main/java/com/example/droidtriangulator/TriangulatorEngine.kt), domyślnie `http://192.168.1.50:5055/api/ingest`).
3. Zbuduj i zainstaluj aplikację na **każdym osobnym smartfonie** (2–4 urządzenia):
   ```bash
   cd android-node
   ./gradlew :droidtriangulator:installDebug
   ```
4. Na każdym telefonie:
   - nadaj uprawnienia **Lokalizacja** (wymagane przez Androida do wyników skanowania Wi-Fi/BLE i wysokości GPS) oraz **Urządzenia w pobliżu / Bluetooth**,
   - wyłącz optymalizację baterii dla aplikacji,
   - nadaj unikalną nazwę węzła (`Phone A`, `Phone B`, `Phone C`),
   - podłącz telefon do zasilacza USB / powerbanku i ustaw w wybranym narożniku pomieszczenia.
5. W panelu webowym w zakładce **Węzły i kalibracja** wpisz rzeczywiste współrzędne `(X, Y, Z)` (w metrach) każdego telefonu.

---

## Schemat bazy danych i logika automatyzacji (SQLite 3)

WiFi Diag 3D korzysta z samodzielnej bazy **SQLite 3** (`diag.db` w `WIFI_DIAG_BASE_DIR`) z **7 tabelami**, **1 indeksem złożonym** i **bez zewnętrznych zależności bazodanowych**. Działa całkowicie w osobnym pliku bazy, bez współdzielenia tabel z innymi usługami na hoście. Samodzielny plik DDL znajduje się w [`server/schema.sql`](server/schema.sql).

### Diagram encji i relacji (ER)

```mermaid
erDiagram
    node_configs ||--o{ rssi_history : "zapisuje próbki RSSI (logiczne node_id)"
    auth_users ||--o{ auth_sessions : "posiada aktywne ciasteczka (logiczne username)"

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

### Tabele i ograniczenia

| Tabela | Klucz główny / Ograniczenia | Indeks | Przeznaczenie |
|---|---|---|---|
| `node_configs` | `node_id` (PK) | — | Nazwy węzłów, kolory i współrzędne `(x, y, z)` w metrach (domyślnie `OPI-AR9271` w `(0, 0, 1.0)`). |
| `settings` | `key` (PK) | — | Parametry propagacji i planu (`tx_ref_24`, `tx_ref_5`, `tx_ref_ble`, `path_loss_n`, `opi_fallback_scan`, `apt_width_m`, `apt_depth_m`, `north_offset_deg`). |
| `rssi_history` | `id` (PK, `AUTOINCREMENT`) | `idx_hist_key_ts(target_key, ts)` | Krocząca 24-godzinna historia sygnału RSSI (`WIFI:<BSSID>` / `BLE:<MAC>`). |
| `alerts` | `id` (PK, `AUTOINCREMENT`) | — | Dziennik zdarzeń z poziomem (`info` / `warn` / `danger`) i typem (`kind`). |
| `auth_users` | `id` (PK, `CHECK (id = 1)`) | — | Pojedyncze konto administratora z solonym hashem PIN (`PBKDF2-SHA256`). |
| `auth_sessions` | `token` (PK) | — | Aktywne 30-dniowe tokeny sesji dla ciasteczek `HttpOnly; SameSite=Lax`. |
| `floorplan_data` | `id` (PK, `CHECK (id = 1)`) | — | Singleton JSON zawierający wymiary, `north_offset_deg`, tło/przezroczystość, `rooms[]`, `walls[]`, `objects[]` (zdjęcia w `WIFI_DIAG_BASE_DIR/uploads/`). |

### Automatyzacja w warstwie aplikacji (brak triggerów SQL)

Projekt celowo **nie definiuje żadnych `CREATE TRIGGER` w SQLite**. Cała logika retencji, alertów i spójności wykonywana jest jawnie w Pythonie pod blokadą wątku (`db_lock`) — dla przejrzystego debugowania i mniejszego zużycia karty SD:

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

## Licencja

[MIT](LICENSE) © 2026 ostrowto
