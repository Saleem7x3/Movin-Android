# Movin Server (Android)

A native Jetpack Compose Android control plane and supervisor for running a portable home media & file server powered by Termux Linux binaries and the `Movin-main` Python/Flask backend (`server.py`).

## Architecture

Movin uses `applicationId = "com.movin.android"` with `LINUX_PREFIX` (`/data/data/com.movin.android/files/usr`) and `LINUX_HOME` (`/data/data/com.movin.android/files/home`) to isolate its app sandbox cleanly alongside Termux on Android 14+ while supervising real native services:

- **Bootstrap & Workspace (`BootstrapManager`)**: Deploys the bundled `assets/movin/` backend (`server.py`, `server.sh`, web templates/static assets, `data/config.json`), installs `$PREFIX/bin/server`, creates `~/.config/termux-server/server.env` (`chmod 600`), configures `/sdcard/moving/media/{jellyfin/movies,jellyfin/shows,jellyfin/music,jellyfin/photos,shares,downloads}`, and guides All Files Access & Battery Optimization setup.
- **Daemon Supervisor (`MovinServerService` & `BootReceiver`)**: Runs as a `dataSync` foreground service holding a `PARTIAL_WAKE_LOCK` and `WifiLock`, launches `python3 $HOME/movin/server.py` (`0.0.0.0:8080`) with `.NET` GC tuning (`DOTNET_GCHeapHardLimit=500000000`, `DOTNET_ROOT`), registers `_http._tcp` mDNS (`movin.local`), supports auto-start on boot, and gracefully stops all services before shutdown.
- **Native Compose UI**: Polls `GET /api/status` and triggers `POST /api/service/<id>/toggle` on `http://127.0.0.1:8080`, renders real ZXing QR codes, reads live logs from `$HOME/movin/logs/`, and embeds an interactive `$PREFIX/bin/bash` shell.

## Features

- **Jellyfin Media Server (`:8096`)**: Start, stop, restart, live `"Initializing…"` detection via `/System/Info/Public`, and one-tap Web UI launch (`http://<LAN-IP>:8096`).
- **Copyparty File Hub & WebDAV (`:3923`)**: Instant LAN file browser (`http://<LAN-IP>:3923`), WebDAV endpoint (`http://<LAN-IP>:3923/dav`), credential viewer sourced from `~/.config/termux-server/server.env`, and real storage breakdown on `media.base_dir`.
- **OpenSSH Server (`:8022`)**: One-tap SSH command copy (`ssh <user>@<LAN-IP> -p 8022`) and interactive `passwd` execution from the built-in Linux Shell.
- **Movin Admin Web Dashboard (`:8080`)**: Full LAN-accessible control portal (`http://<LAN-IP>:8080`) reachable from the Dashboard header, Profile dialog, and Server QR code.
- **Terminal & Settings**: Live log viewer (`jellyfin.log`, `copyparty.log`, `ssh.log`, `portal.log`), streaming `$PREFIX/bin/bash` shell with accessory keys, Theme Engine (`System`, `Apple Light`, `OLED Dark`), `config.json` export via SAF, Reinstall Linux Runtime, and Factory Reset.

## Building from Source

### Prerequisites
- JDK 17+
- Android SDK (Compile SDK 36 / Build Tools)
- Gradle (or Android Studio)

### Build Commands
```bash
# Decode the debug keystore if needed (first run)
base64 -d debug.keystore.base64 > debug.keystore

# Build the debug APK
./gradlew assembleDebug
```

The compiled APK is output to `app/build/outputs/apk/debug/app-debug.apk`. A prebuilt copy is also tracked at `release/app-debug.apk`.

## GitHub Releases

This repository includes `.github/workflows/release-apk.yml` to publish prebuilt APKs from `release/*.apk` directly to GitHub Releases:

1. Push an updated APK under `release/` to `main`, or push a version tag:
   ```bash
   git tag v1.0.0
   git push origin v1.0.0
   ```
2. Or trigger a release manually from the **Actions → Release Android APK → Run workflow** button in GitHub.
