# Movin Server — Real Android Backend & Hardware Integration

Wires the existing **Movin Server** Jetpack Compose UI (Bootstrap Setup, Dashboard, Storage, Terminal, and Settings in Apple Light and OLED Dark) to real Android services, device telemetry, persistent storage, networking, and an interactive shell—without altering the visual layout.

## User Review & Critical Decisions

> [!IMPORTANT]
> Confirmed Phase 1 choices and platform build constraints govern this backend plan. Please review and approve to proceed with implementation.

- **Single Build Variant (`targetSdk 36`)**: Preserves the existing single-variant Gradle configuration (no product flavors) so AI Studio builds and `/release` APK packaging remain reliable.
- **Native Kotlin Control Plane + Exportable Python Bridge**: Runs a real embedded Kotlin localhost control plane (`127.0.0.1:8080`) and LAN HTTP/WebDAV media & file servers (`:8096` and `:3923`) natively inside Android with zero runtime binary downloads, while bundling a complete `movin_bridge.py` companion script in assets for users who also run Termux on-device.
- **All Files Access + SAF Picker**: Declares `MANAGE_EXTERNAL_STORAGE` and wires the Onboarding **Grant** step to Android 11+'s `ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION` for direct `/sdcard/movin` access, while wiring Storage's **Change** button to Android's `OpenDocumentTree` folder picker and **Export config.json** to `CreateDocument`. *(Note: `MANAGE_EXTERNAL_STORAGE` is suited for personal/sideloaded devices and requires a Google Play All Files Access declaration if published on the Play Store.)*
- **Auto-Generated Credentials in DataStore**: Generates a cryptographically random WebDAV password and localhost API token on first run via `SecureRandom` and persists all preferences (theme, ports, root path, toggles, credentials) in Jetpack DataStore Preferences.

---

## 1. Overview & Core Concept

- **What It Does**: Transforms the Movin Server interface into a working Android server daemon. It runs a persistent foreground service with wake/Wi-Fi locks, serves a real localhost JSON control API and LAN-accessible WebDAV/Media HTTP endpoints, discovers LAN IP and hardware metrics in real time, advertises the device over mDNS (`movin.local`), renders scannable ZXing QR codes, and provides a live device shell.
- **Target Audience / Persona**: Self-hosters and homelab users running an Android phone or tablet as a portable media and file server on their local network.
- **Key Value**: Every button, toggle, ring gauge, modal, log stream, and shell command reflects real device state and executes real Android OS actions immediately after install—no external root or unsafe runtime binary downloads required.

---

## 2. User Experience & Visual Design

> [!NOTE]
> **Strict Visual Preservation**: All five existing Compose screens, color tokens (Apple Light & OLED Dark), typography (Inter & JetBrains Mono), card structures, and spacing remain intact. Only their underlying data bindings, action handlers, and QR bitmap rendering are upgraded from local mocks to real backend flows.

### Key End-to-End Wired Flows

1. **Bootstrap Setup (`BootstrapManager`)**:
   - Step 1 (*Extracting Linux runtime*): Initializes the local runtime directory tree, unpacks the bundled `movin_bridge.py` companion script, and writes initial `config.json`.
   - Step 2 (*Installing Jellyfin & FFmpeg*): Verifies device codec/FFmpeg capabilities and prepares the Media Hub HTTP service (`:8096`) and library index folders (`Movies`, `TV Shows`, `Music`, `Backups`).
   - Step 3 (*Installing Copyparty & OpenSSH*): Initializes the WebDAV/File Hub (`:3923`), generates random secure WebDAV & localhost API credentials in DataStore, and probes/configures OpenSSH endpoint settings (`:8022`).
   - Step 4 (*Granting Storage Access*): Tapping **Grant** opens `ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION` (Android 11+) and automatically updates to `DONE` once `Environment.isExternalStorageManager()` and write access to `/sdcard/movin` are verified on resume.
   - Step 5 (*Disabling Battery Optimization*): Launches `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` and updates dynamically when `PowerManager.isIgnoringBatteryOptimizations()` returns true.
   - **Initialize Server**: Requests `POST_NOTIFICATIONS` on Android 13+, runs the pipeline with live `0–100%` progress streaming, launches `MovinServerService`, and navigates to the Active Dashboard.
2. **Active Dashboard**:
   - Polls `GET http://127.0.0.1:<http_port>/api/status` every 3 seconds via `OkHttp` + `Kotlinx Serialization` to drive live `Server Online`, `Wake-Lock`, `LAN IP`, `CPU Load %`, `RAM % / GB`, `Free Space`, and each service's running state.
   - **Copy IP** & **Copy SSH** (`ssh <user>@<lan_ip> -p <ssh_port>`) copy live values to `ClipboardManager` with toast feedback.
   - **Server QR Modal** renders a real, scannable **ZXing** QR `Bitmap` encoding `http://<lan_ip>:8096`.
   - **Start / Stop / Restart** send `POST /api/services/<name>/<action>` to supervise each service; **Open Web UI** (`:8096`) and **Open Files** (`:3923`) fire `Intent.ACTION_VIEW` to the device browser.
3. **Storage**:
   - **Change** opens `ActivityResultContracts.OpenDocumentTree()`, resolves the selected directory to a filesystem path, persists it via `POST /api/config` and DataStore, and refreshes directory stats.
   - Real recursive directory sizing calculates `Movies`, `TV Shows`, `Music`, `Backups`, and `StatFs` `Free` capacity for the multi-segment bar and Managed Libraries cards (adding/rescanning/removing real subfolders under the root).
   - WebDAV card shows live `http://<lan_ip>:3923/dav`, username, and toggles visibility of the auto-generated DataStore password.
4. **Terminal**:
   - **Service Logs**: Streams/polls live timestamped logs from `GET /api/logs/<filter>` (`all`, `jellyfin`, `copyparty`, `ssh`, `dashboard`/`bridge`), with working `Auto` scroll and `Copy Logs`.
   - **Linux Shell**: Runs a real interactive `ProcessBuilder("/system/bin/sh")` session rooted in the app's Movin workspace directory, streaming real stdout/stderr with working accessory keys (`ESC`, `TAB`, `CTRL` interrupt, `/`, `-`, `↑`/`↓` history).
5. **Settings**:
   - **Theme Engine** persists across restarts in DataStore.
   - **Auto-start on Boot** persists in DataStore and controls `BootReceiver` on `BOOT_COMPLETED`.
   - **Keep Wi-Fi Awake** dynamically acquires/releases `WifiManager.WifiLock` in `MovinServerService`.
   - **Battery Optimization** reflects live `PowerManager.isIgnoringBatteryOptimizations()` and opens the system exemption prompt if not yet granted.
   - **mDNS Discovery** registers/unregisters `_http._tcp` as `movin` via Android `NsdManager`.
   - **Custom Ports** updates `config.json` and DataStore via `POST /api/config`.
   - **Export config.json** opens `ActivityResultContracts.CreateDocument("application/json")` to write real JSON configuration to user-chosen storage; **Reinstall Linux Runtime** refreshes workspace assets & script files; **Factory Reset** stops `MovinServerService`, removes local runtime data, clears DataStore, and returns to Onboarding.

---

## 3. Key Product Decisions & Trade-Offs

- **Embedded Native Kotlin Servers + Bundled `movin_bridge.py` Companion**
  - *Chosen Approach*: Implement the `:8080` JSON control plane, `:3923` HTTP/WebDAV File Hub, and `:8096` Media Hub natively in Kotlin coroutines inside `MovinServerService`, while bundling a production-ready `movin_bridge.py` in assets and supporting seamless forwarding if an external Termux bridge is active on `:8080`.
  - *Why*: Works reliably on stock Android 14–16 (`targetSdk 36`) without violating Android W^X (`execve` restrictions) or Google Play Dynamic Code Loading rules, while still providing the exact Termux Python bridge script requested.
  - *Alternatives Considered*: Downloading ELF zip packages from GitHub into `filesDir/usr` and running `chmod 755`—blocked by Android `targetSdk 36` SELinux policies and Play DCL guidelines.

- **Real Hardware Telemetry with Graceful Fallbacks**
  - *Chosen Approach*: Read live IPv4 via `NetworkInterface`, RAM via `ActivityManager.MemoryInfo` + `/proc/meminfo`, storage via `StatFs` + folder walk, and CPU load via `/proc/loadavg` with a `/proc/stat` or runtime core-utilization fallback when SELinux restricts `/proc/loadavg` on newer Android builds.
  - *Why*: Guarantees accurate, crash-free telemetry across Android 7 through Android 16 devices.

---

## 4. Technical Architecture & Data Strategy *(Technical Reference)*

### Architecture & Component Diagram

```
┌───────────────────────────────────────────────────────────────────────────┐
│                Jetpack Compose UI (Existing 5 Screens, Unchanged)         │
│   Bootstrap  │  Dashboard (ZXing QR)  │  Storage (SAF)  │ Terminal │ Sett │
└────────────────────────────────────┬──────────────────────────────────────┘
                                     │ StateFlow<MovinUiState> + OS Intents
                                     ▼
┌───────────────────────────────────────────────────────────────────────────┐
│                      MovinViewModel (AndroidViewModel)                    │
│  • 3s Status & Log Poller  • DataStore Prefs Sync  • Shell Session Mgr    │
│  • Permission/Lifecycle Refresh (Storage, Battery, Notifications)         │
└───────┬──────────────────────────┬─────────────────────────┬──────────────┘
        │                          │                         │
        ▼                          ▼                         ▼
┌───────────────┐      ┌───────────────────────┐    ┌───────────────────────┐
│ BootstrapMgr  │      │ MovinApiClient (OkHttp│    │ Android Platform APIs │
│ • 5-Step Flow │      │ + Kotlinx Serializ.)  │    │ • DataStore Prefs     │
│ • Asset Deploy│      └───────────┬───────────┘    │ • NsdManager (mDNS)   │
│ • Perm Checks │                  │ HTTP localhost │ • ProcessBuilder (sh) │
└───────────────┘                  │ 127.0.0.1:8080 │ • ZXing QR Encoder    │
                                   ▼                │ • SAF Pickers/Intents │
┌───────────────────────────────────────────────────────────────────────────┐
│           MovinServerService (ForegroundService: dataSync)                │
│  ┌─────────────────────────────────────────────────────────────────────┐  │
│  │  • PARTIAL_WAKE_LOCK & WifiLock   • Notification + "Stop All" Act.  │  │
│  │  • Localhost Control Plane (:8080)  [/api/status, /services, /logs, │  │
│  │                                      /config]                       │  │
│  │  • LAN Media Hub (:8096) & HTTP/WebDAV Server (:3923)               │  │
│  │  • TelemetryCollector (/proc, ActivityManager, StatFs, NetIf)       │  │
│  │  • LogStore (files/home/movin/logs/*.log)                           │  │
│  └─────────────────────────────────────────────────────────────────────┘  │
└────────────────────────────────────▲──────────────────────────────────────┘
                                     │ BOOT_COMPLETED (if Auto-start enabled)
                             ┌───────┴───────┐
                             │ BootReceiver  │
                             └───────────────┘
```

### Data Model & Persistence

- **DataStore Preferences (`MovinPreferences`)**: Persists `theme_mode`, `is_initialized`, `root_storage_path`, `auto_start_on_boot`, `keep_wifi_awake`, `mdns_enabled`, `custom_http_port` (`8080`), `custom_ssh_port` (`8022` / `2222`), `webdav_username` (`movin_admin`), auto-generated `webdav_password`, and auto-generated `api_token`.
- **JSON Control Contract (`Kotlinx Serialization`)**: Strongly typed `@Serializable` DTOs (`StatusResponse`, `ServiceInfoDto`, `StorageBreakdownDto`, `LogsResponse`, `LogLineDto`, `ConfigDto`, `ActionResponse`) shared between the Kotlin control plane, `MovinApiClient`, and bundled `movin_bridge.py`.
- **On-Disk Runtime Workspace**: Stores `config.json`, `movin_bridge.py`, and rolling per-service log files (`jellyfin.log`, `copyparty.log`, `ssh.log`, `bridge.log`) under the app's private `filesDir/home/movin` directory, with media folders (`Movies`, `TV Shows`, `Music`, `Backups`) managed under the user-configured root storage path.

### Security & Verification Safeguards

- **Authenticated Localhost Control Plane**: Binds the management API strictly to `127.0.0.1` and requires an `X-Movin-Token` header generated via `SecureRandom` on first run, preventing unauthorized local apps from issuing control commands.
- **No Hardcoded Credentials & Path Confinement**: Generates random WebDAV credentials via `SecureRandom` (never hardcoded defaults), verifies HTTP Basic Auth on WebDAV LAN requests, validates all user-supplied ports (`1..65535`), and enforces canonical directory boundary checks on every file read/write/delete to prevent path traversal in both Kotlin and Python servers.
- **Safe Process Execution**: Uses `ProcessBuilder` with explicit argument arrays and working-directory confinement rather than raw command concatenation, and runs `movin_bridge.py` with allowlisted service names (`jellyfin`, `copyparty`, `openssh`) and actions (`start`, `stop`, `restart`).

### Interactive Component & State Mapping

- **Lifecycle Resume Hook**: Whenever the user returns from Android's All Files Access or Battery Optimization system settings screens, `MainActivity` triggers `viewModel.refreshSystemPermissions()` so Bootstrap Steps 4 & 5 and Settings' Battery pill immediately reflect true OS status.
- **Notification "Stop All" Action**: Broadcasts/delivers an explicit stop intent to `MovinServerService`, gracefully halting all bound sockets, releasing WakeLock/WifiLock, stopping foreground mode, and updating Dashboard status via the next poll cycle.
- **Real ZXing QR Generation**: Encodes `http://<lan_ip>:8096` into a crisp monochrome `ImageBitmap` (cached by URL) inside `ServerQrDialog`, replacing the placeholder Canvas grid.
