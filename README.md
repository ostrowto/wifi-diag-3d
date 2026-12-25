# WiFi Diag 3D

**100% pasywny, edukacyjno-diagnostyczny system lokalizacji i wizualizacji sieci Wi-Fi (2.4 / 5 GHz) oraz BLE w przestrzeni 2D / 3D.**

Projekt składa się z dwóch części:
- **`server/`** — lekki panel webowy w Python/Flask + SQLite uruchamiany np. na **Orange Pi / Raspberry Pi / dowolnym Linuksie** (opcjonalnie z kartą USB w trybie monitor `AR9271` do podglądu klientów i ramek `airodump-ng`).
- **`android-node/`** — aplikacja Android (**DroidTriangulator**, Jetpack Compose / Kotlin) uruchamiana na **osobnych, dedykowanych smartfonach** pełniących rolę czujników RF (Wi-Fi + BLE + bateria + GPS/barometr/kompas/RTT).

> ⚠️ **Charakter pasywny i edukacyjny:** System wyłącznie **nasłuchuje** (pasywne skanowanie beaconów i reklam BLE). Nie wykonuje żadnych ataków, wstrzykiwania ramek, deautoryzacji ani prób łączenia się z obcymi sieciami.

---

## 📸 Zrzuty ekranu (dane demonstracyjne / zanonimizowane)

### 1. Plan mieszkania 2D + RSSI History + Inspektory celu
Widok główny w języku polskim z aktywnym rzutem 2D, 4 węzłami pomiarowymi (w tym alert niskiej baterii **≤ 20%** na czerwono), wybranym celem `3D` i wykresem historii sygnału z ostatniej godziny.

![Widok planu 2D](docs/01-dashboard-2d-plan.png)

### 2. Widok 3D Orbit + tryb izolacji (prawy przycisk myszy)
Obracalna scena 3D z izolacją wybranego punktu (wyszarzenie lub ukrycie pozostałych punktów) oraz etykietami odległości i tłumienia.

![Widok 3D Orbit i tryb izolacji](docs/02-focus-3d-orbit.png)

### 3. Interaktywna autoprezentacja (14 kroków) + tryb edukacyjny
Półprzezroczysta warstwa prezentacyjna (PL / EN) krok po kroku tłumacząca każdą sekcję dashboardu — idealna dla studentów lub przy pierwszym uruchomieniu.

![Interaktywna autoprezentacja](docs/03-guided-tour.png)

---

## 📱 Wymagania sprzętowe — WAŻNE (osobne telefony!)

Aby triangulacja 2D/3D działała sensownie, **musisz mieć osobne, dedykowane telefony z Androidem** (nie używaj swojego głównego smartfona do codziennego noszenia):

| Składnik | Minimalnie | Zalecane | Uwagi |
|---|---|---|---|
| **Serwer / SBC** | Raspberry Pi / Orange Pi / stary laptop z Linuxem | Orange Pi / Raspberry Pi w sieci lokalnej LAN | Wystarczy Python 3.10+ i Flask |
| **Smartfony (węzły)** | **2 osobne telefony** (tryb `2-NODE` — okręgi odległości) | **3–4 osobne telefony** (trilateracja `2D` i `3D` przy różnicy wysokości `z`) | Android 8.0+ (API 26+), Wi-Fi + Bluetooth + Lokalizacja |
| **Zasilanie węzłów** | Baterie telefonów | **Stałe ładowarki USB lub powerbanki** | Skanowanie w tle (`WakeLock`/`WifiLock`) mocno obciąża baterię |
| **Karta Wi-Fi USB (opcjonalnie)** | Brak (same telefony wystarczą) | Chipset **Atheros AR9271** (np. Alfa / TP-Link TL-WN722N v1) | Dodaje pasywny podgląd klientów i ramek z `airodump-ng` CSV |

**Dlaczego osobne telefony?**
- Aplikacja `android-node` stale skanuje pasma Wi-Fi i BLE oraz wysyła telemetrię na serwer — szybko rozładowuje baterię i utrzymuje urządzenie aktywne.
- Węzły powinny stać **nieruchomo w różnych narożnikach** pomieszczenia (i najlepiej na różnych wysokościach, np. `0.2 m`, `1.2 m`, `2.0 m`, aby odblokować prawdziwe `3D` przy ≥ 4 węzłach).
- Jeśli punkt widzą tylko **2 węzły**, system uczciwie oznacza go jako **`2-NODE`** i rysuje przerywane okręgi zasięgu wokół obu obserwatorów (nie wymyśla sztucznej pozycji).

---

## 🏗️ Architektura

```mermaid
flowchart LR
    P1["Smartfon A (Android)<br/>Wi-Fi + BLE + bateria"] -->|"HTTP POST /api/ingest"| S["Serwer Flask (:5055)<br/>SQLite + Trilateracja"]
    P2["Smartfon B (Android)<br/>Wi-Fi + BLE + bateria"] -->|"HTTP POST /api/ingest"| S
    P3["Smartfon C (Android)<br/>Wi-Fi + BLE + bateria"] -->|"HTTP POST /api/ingest"| S
    M["Opcjonalnie: Karta AR9271<br/>airodump-ng (pasywny CSV)"] -->|"scan-01.csv"| S
    S -->|"API + cookie sesji PIN"| UI["Przeglądarka WWW<br/>2D/3D Canvas + Tour + PL/EN"]
```

---

## ✨ Najważniejsze funkcje

- **Wizualizacja 2D i 3D Orbit ⇆ Plan mieszkania** — płynne przełączanie widoku, obrót kamerą, kółko myszy do zoomu.
- **Inteligentna zmiana kursora i izolacja (PPM)** — nad kropkami urządzeń kursor zmienia się ze strzałki chwytającej w precyzyjną strzałkę; **prawy przycisk myszy** izoluje wybrany punkt (`Wyszarz` / `Ukryj`) z etykietami odległości od węzłów.
- **Prawdziwa trilateracja `1-NODE` / `2-NODE` / `2D` / `3D`** — estymacja odległości modelem *log-distance path loss*, wygładzanie RSSI, okręgi zasięgu dla 2 węzłów.
- **16 okienek edukacyjnych `ⓘ` (PL / EN + Wikipedia)** — kliknij małe `ⓘ` przy pojęciach (`RSSI`, `dBm`, `Path-Loss`, `Triangulacja`, `2.4/5 GHz`, `BLE`, `OUI`, `AP/SSID/BSSID`, `RTT`, `Szyfrowanie`, `Beacony/IV`, `Probed`, `Kanały`, `Klienci`, `Alerty`).
- **Interaktywna autoprezentacja (14 kroków)** — tryb auto (Play/Pause) lub klikanie bezpośrednio w elementy ekranu.
- **Menu ustawień `⚙` (prawy górny róg)**:
  - uruchomienie **Prezentacji / Tour**,
  - przełącznik języka **PL | EN** (100% przetłumaczonego interfejsu),
  - **Widok sekcji** — pionowa lista 10 sekcji ekranu z opisami i prostym przełącznikiem ON/OFF (zapamiętywanym w `localStorage`),
  - **Logowanie i PIN** — zmiana loginu/PIN-u i wylogowanie.
- **Logowanie Login + PIN (pierwsze uruchomienie)** — haszowanie `PBKDF2-SHA256` z solą, sesja w cookie `HttpOnly; SameSite=Lax` (30 dni), blokada po 5 błędnych próbach (30 s). Endpoint `POST /api/ingest` pozostaje otwarty w sieci LAN dla telefonów.
- **Monitorowanie baterii węzłów** — paski naładowania na kartach węzłów oraz wyraźny **czerwony alert przy baterii ≤ 20%**.
- **Analiza zatłoczenia kanałów 2.4 / 5 GHz**, podgląd urządzeń **BLE / BT**, tabela klientów (przy karcie `AR9271`), wykres **RSSI History (ostatnia godzina)** i log alertów.

---

## 📁 Struktura repozytorium

```text
wifi-diag-3d/
├── server/
│   ├── app.py                   # Backend Flask + SQLite + auth PIN + trilateracja
│   ├── templates/index.html     # Pełny interfejs WWW (Canvas 2D/3D, i18n PL/EN, Tour, Settings)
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
│   └── 03-guided-tour.png
├── LICENSE                      # MIT
└── README.md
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

Otwórz w przeglądarce: **`http://<IP_SERWERA>:5055`**  
Przy pierwszym uruchomieniu panel poprosi o ustawienie **loginu i PIN-u** (4–12 cyfr).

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
| `WIFI_DIAG_BASE_DIR` | katalog `app.py` | Katalog, w którym tworzona jest baza `diag.db` |
| `OPI_PRIMARY_CSV` | *(brak / opcjonalny)* | Ścieżka do pliku CSV z pasywnego `airodump-ng` |

---

### Krok 2 — Aplikacja Android na osobnych telefonach (`android-node/`)

1. Otwórz folder **`android-node/`** bezpośrednio w **Android Studio**.
2. W aplikacji możesz zmienić adres docelowy serwera w ustawieniach (lub zmienić domyślną stałą `DEFAULT_OPI_URL` w [TriangulatorEngine.kt](android-node/droidtriangulator/src/main/java/com/example/droidtriangulator/TriangulatorEngine.kt), domyślnie `http://192.168.1.50:5055/api/ingest`).
3. Zbuduj i zainstaluj aplikację na **każdym osobnym smartfonie** (2–4 urządzenia), np.:
   ```bash
   cd android-node
   ./gradlew :droidtriangulator:installDebug
   ```
4. Na każdym telefonie:
   - nadaj uprawnienia **Lokalizacja** (wymagane przez Androida do wyników skanowania Wi-Fi/BLE) oraz **Urządzenia w pobliżu / Bluetooth**,
   - wyłącz optymalizację baterii dla aplikacji,
   - nadaj unikalną nazwę węzła (np. `Phone A`, `Phone B`, `Phone C`),
   - podłącz telefon do zasilacza USB / powerbanku i ustaw w wybranym narożniku pomieszczenia.
5. W panelu webowym w zakładce **Węzły i kalibracja** wpisz rzeczywiste współrzędne `X, Y, Z` (w metrach) każdego telefonu.

---

## English Summary

**WiFi Diag 3D** is a **100% passive, educational & diagnostic** 2D/3D Wi-Fi (2.4 / 5 GHz) and BLE mapping dashboard built with a lightweight **Python/Flask + SQLite** backend (`server/`) and a **Jetpack Compose Android node app** (`android-node/droidtriangulator/`).

- **Hardware note:** You need **separate dedicated Android phones** (minimum 2 for `2-NODE` distance rings; 3–4 recommended at different heights for `2D`/`3D` trilateration), kept plugged into chargers/powerbanks. An optional **Atheros AR9271** USB adapter enables passive client visibility via `airodump-ng` CSV.
- **Key features:** 2D Floor Plan ⇆ 3D Orbit canvas, right-click Isolate (`Dim`/`Hide`), 16 educational `ⓘ` popups with Wikipedia links (PL & EN), 14-step interactive Spotlight Tour, `⚙` Settings popover (Tour, PL/EN switch, 10-item section visibility toggles, Login+PIN auth using salted `PBKDF2-SHA256`), and low-battery alerts (`≤ 20%`).
- **Passive only:** No frame injection, no deauth, no active probing against foreign networks.

---

## Licencja

[MIT](LICENSE) © 2026 ostrowto
