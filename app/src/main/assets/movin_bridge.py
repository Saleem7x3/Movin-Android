#!/usr/bin/env python3
"""
Movin Server Companion Bridge (localhost:8080)
Provides a localhost JSON control plane for supervising Jellyfin, Copyparty,
and OpenSSH inside Termux or a Linux environment, matching the exact JSON
contract used by the Movin Android app.
"""

from __future__ import annotations

import json
import os
import shutil
import signal
import socket
import subprocess
import sys
import threading
import time
from datetime import datetime
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from typing import Any, Dict, List, Optional
from urllib.parse import urlparse

HOME_DIR = Path(os.environ.get("HOME", str(Path.home())))
MOVIN_DIR = Path(os.environ.get("MOVIN_HOME", str(HOME_DIR / "movin")))
DATA_DIR = MOVIN_DIR / "data"
LOGS_DIR = MOVIN_DIR / "logs"
CONFIG_PATH = DATA_DIR / "config.json"

ALLOWED_SERVICES = ("jellyfin", "copyparty", "openssh")
ALLOWED_ACTIONS = ("start", "stop", "restart")
LOCK = threading.RLock()
PROCESSES: Dict[str, subprocess.Popen] = {}


def ensure_dirs() -> None:
    DATA_DIR.mkdir(parents=True, exist_ok=True)
    LOGS_DIR.mkdir(parents=True, exist_ok=True)


def default_config() -> Dict[str, Any]:
    return {
        "root_path": "/sdcard/movin",
        "http_port": 8080,
        "jellyfin_port": 8096,
        "copyparty_port": 3923,
        "ssh_port": 8022,
        "webdav_username": "movin_admin",
        "webdav_password": "",
        "api_token": "",
        "mdns_hostname": "movin.local",
    }


def load_config() -> Dict[str, Any]:
    ensure_dirs()
    cfg = default_config()
    if CONFIG_PATH.exists():
        try:
            loaded = json.loads(CONFIG_PATH.read_text(encoding="utf-8"))
            if isinstance(loaded, dict):
                cfg.update(loaded)
        except Exception as exc:
            append_log("bridge", "WARN", f"Failed reading config.json: {exc}")
    return cfg


def save_config(new_cfg: Dict[str, Any]) -> Dict[str, Any]:
    ensure_dirs()
    cfg = load_config()
    for key in ("http_port", "jellyfin_port", "copyparty_port", "ssh_port"):
        if key in new_cfg:
            val = int(new_cfg[key])
            if not (1 <= val <= 65535):
                raise ValueError(f"Invalid port for {key}: {val}")
            cfg[key] = val
    for key in ("root_path", "webdav_username", "webdav_password", "api_token", "mdns_hostname"):
        if key in new_cfg and isinstance(new_cfg[key], str):
            cleaned = new_cfg[key].strip()
            if key == "root_path" and cleaned:
                cfg[key] = os.path.normpath(cleaned)
            elif cleaned or key in ("webdav_password", "api_token"):
                cfg[key] = cleaned
    CONFIG_PATH.write_text(json.dumps(cfg, indent=2), encoding="utf-8")
    return cfg


def append_log(service: str, level: str, message: str) -> None:
    ensure_dirs()
    ts = datetime.now().strftime("%H:%M:%S")
    label = {
        "jellyfin": "[Jellyfin]",
        "copyparty": "[Copyparty]",
        "openssh": "[SSH]",
        "ssh": "[SSH]",
        "bridge": "[Dashboard]",
    }.get(service, f"[{service}]")
    log_name = "ssh" if service == "openssh" else service
    line = f"{ts} [{level}] {label} {message}\n"
    with LOCK:
        with (LOGS_DIR / f"{log_name}.log").open("a", encoding="utf-8") as fh:
            fh.write(line)


def get_lan_ip() -> str:
    try:
        sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        sock.connect(("192.0.2.1", 80))
        ip = sock.getsockname()[0]
        sock.close()
        if ip and not ip.startswith("127."):
            return ip
    except Exception:
        pass
    return "127.0.0.1"


def read_cpu_percent() -> int:
    try:
        load1 = float(Path("/proc/loadavg").read_text().split()[0])
        cores = max(os.cpu_count() or 1, 1)
        return max(1, min(100, int(round((load1 / cores) * 100.0))))
    except Exception:
        return 8


def read_ram_mb() -> Dict[str, int]:
    total_kb = 0
    avail_kb = 0
    try:
        for line in Path("/proc/meminfo").read_text().splitlines():
            if line.startswith("MemTotal:"):
                total_kb = int(line.split()[1])
            elif line.startswith("MemAvailable:"):
                avail_kb = int(line.split()[1])
    except Exception:
        pass
    total_mb = max(total_kb // 1024, 1)
    used_mb = max((total_kb - avail_kb) // 1024, 0)
    percent = max(0, min(100, int(round((used_mb / float(total_mb)) * 100.0))))
    return {"used_mb": used_mb, "total_mb": total_mb, "percent": percent}


def dir_stats(path: Path) -> Dict[str, int]:
    total_bytes = 0
    file_count = 0
    if path.exists() and path.is_dir():
        for root, _, files in os.walk(path):
            for fname in files:
                fpath = os.path.join(root, fname)
                try:
                    if not os.path.islink(fpath):
                        total_bytes += os.path.getsize(fpath)
                        file_count += 1
                except OSError:
                    continue
    return {"bytes": total_bytes, "files": file_count}


def read_storage_breakdown(root_path: str) -> Dict[str, Any]:
    root = Path(root_path)
    categories = ["Movies", "TV Shows", "Music", "Backups"]
    sizes_bytes: Dict[str, int] = {}
    counts: Dict[str, int] = {}
    for cat in categories:
        stats = dir_stats(root / cat)
        sizes_bytes[cat] = stats["bytes"]
        counts[cat] = stats["files"]

    total_bytes = 0
    free_bytes = 0
    try:
        target = root if root.exists() else Path("/")
        usage = shutil.disk_usage(target)
        total_bytes = usage.total
        free_bytes = usage.free
    except OSError:
        pass

    return {
        "root_path": str(root),
        "total_bytes": total_bytes,
        "free_bytes": free_bytes,
        "movies_bytes": sizes_bytes["Movies"],
        "tv_shows_bytes": sizes_bytes["TV Shows"],
        "music_bytes": sizes_bytes["Music"],
        "backups_bytes": sizes_bytes["Backups"],
        "libraries": [
            {
                "id": "movies",
                "name": "Movies",
                "size_bytes": sizes_bytes["Movies"],
                "file_count": counts["Movies"],
                "is_tv": False,
            },
            {
                "id": "tv_shows",
                "name": "TV Shows",
                "size_bytes": sizes_bytes["TV Shows"],
                "file_count": counts["TV Shows"],
                "is_tv": True,
            },
        ],
    }


def is_service_running(name: str) -> bool:
    with LOCK:
        proc = PROCESSES.get(name)
        return proc is not None and proc.poll() is None


def build_service_argv(name: str, cfg: Dict[str, Any]) -> List[str]:
    root_path = cfg["root_path"]
    if name == "jellyfin":
        return ["jellyfin", "--datadir", str(DATA_DIR / "jellyfin")]
    if name == "copyparty":
        port = str(cfg.get("copyparty_port", 3923))
        user = cfg.get("webdav_username", "movin_admin")
        pw = cfg.get("webdav_password", "")
        argv = [sys.executable, "-m", "copyparty", "-p", port, "-v", f"{root_path}:/:rw"]
        if user and pw:
            argv.extend(["-a", f"{user}:{pw}"])
        return argv
    if name == "openssh":
        port = str(cfg.get("ssh_port", 8022))
        return ["sshd", "-D", "-p", port]
    raise ValueError(f"Unsupported service: {name}")


def control_service(name: str, action: str) -> Dict[str, Any]:
    if name not in ALLOWED_SERVICES or action not in ALLOWED_ACTIONS:
        raise ValueError("Invalid service or action")
    cfg = load_config()
    log_name = "ssh" if name == "openssh" else name
    with LOCK:
        if action in ("stop", "restart"):
            proc = PROCESSES.pop(name, None)
            if proc is not None and proc.poll() is None:
                proc.terminate()
                try:
                    proc.wait(timeout=3)
                except subprocess.TimeoutExpired:
                    proc.kill()
            append_log(name, "WARN", "Service stopped.")
            if action == "stop":
                return {"ok": True, "service": name, "status": "stopped"}

        if is_service_running(name):
            return {"ok": True, "service": name, "status": "running"}

        argv = build_service_argv(name, cfg)
        log_fh = (LOGS_DIR / f"{log_name}.log").open("a", encoding="utf-8")
        try:
            proc = subprocess.Popen(
                argv,
                stdout=log_fh,
                stderr=subprocess.STDOUT,
                cwd=str(MOVIN_DIR),
                shell=False,
            )
            PROCESSES[name] = proc
            append_log(name, "OK", f"Daemon started ({argv[0]}).")
            return {"ok": True, "service": name, "status": "running"}
        except FileNotFoundError:
            log_fh.close()
            append_log(name, "ERR", f"Executable not found: {argv[0]}")
            return {"ok": False, "service": name, "status": "stopped", "error": f"{argv[0]} not installed"}


def read_logs(scope: str) -> List[Dict[str, str]]:
    ensure_dirs()
    files_map = {
        "jellyfin": ["jellyfin.log"],
        "copyparty": ["copyparty.log"],
        "ssh": ["ssh.log"],
        "bridge": ["bridge.log"],
        "dashboard": ["bridge.log"],
        "all": ["jellyfin.log", "copyparty.log", "ssh.log", "bridge.log"],
    }
    target_files = files_map.get(scope, files_map["all"])
    entries: List[Dict[str, str]] = []
    for fname in target_files:
        fpath = LOGS_DIR / fname
        if not fpath.exists():
            continue
        svc_key = "dashboard" if fname == "bridge.log" else fname.replace(".log", "")
        for raw in fpath.read_text(encoding="utf-8", errors="replace").splitlines()[-80:]:
            parts = raw.split(" ", 3)
            if len(parts) >= 4:
                entries.append({
                    "timestamp": parts[0],
                    "level": parts[1].strip("[]"),
                    "service_key": svc_key,
                    "service_label": parts[2],
                    "message": parts[3],
                })
    return entries[-120:]


class MovinBridgeHandler(BaseHTTPRequestHandler):
    def log_message(self, fmt: str, *args: Any) -> None:
        return

    def _authorized(self) -> bool:
        expected = load_config().get("api_token", "")
        if not expected:
            return True
        provided = self.headers.get("X-Movin-Token", "")
        return provided == expected

    def _send_json(self, code: int, payload: Dict[str, Any]) -> None:
        raw = json.dumps(payload).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)

    def do_GET(self) -> None:
        if not self._authorized():
            self._send_json(401, {"ok": False, "error": "Unauthorized"})
            return

        path = urlparse(self.path).path.rstrip("/")
        cfg = load_config()
        if path == "/api/status":
            ram = read_ram_mb()
            lan_ip = get_lan_ip()
            ssh_user = os.environ.get("USER", "u0_a123")
            ssh_port = int(cfg.get("ssh_port", 8022))
            self._send_json(
                200,
                {
                    "online": True,
                    "wake_lock": True,
                    "lan_ip": lan_ip,
                    "ssh_user": ssh_user,
                    "cpu_percent": read_cpu_percent(),
                    "ram_used_mb": ram["used_mb"],
                    "ram_total_mb": ram["total_mb"],
                    "ram_percent": ram["percent"],
                    "storage": read_storage_breakdown(cfg["root_path"]),
                    "services": [
                        {
                            "id": "jellyfin",
                            "name": "Jellyfin Media Server",
                            "port": int(cfg.get("jellyfin_port", 8096)),
                            "running": is_service_running("jellyfin"),
                        },
                        {
                            "id": "copyparty",
                            "name": "Copyparty File Hub",
                            "port": int(cfg.get("copyparty_port", 3923)),
                            "running": is_service_running("copyparty"),
                        },
                        {
                            "id": "openssh",
                            "name": "OpenSSH Server",
                            "port": ssh_port,
                            "running": is_service_running("openssh"),
                        },
                    ],
                },
            )
        elif path.startswith("/api/logs/"):
            scope = path.split("/")[-1]
            self._send_json(200, {"logs": read_logs(scope)})
        elif path == "/api/config":
            self._send_json(200, cfg)
        else:
            self._send_json(404, {"ok": False, "error": "Not found"})

    def do_POST(self) -> None:
        if not self._authorized():
            self._send_json(401, {"ok": False, "error": "Unauthorized"})
            return

        path = urlparse(self.path).path.rstrip("/")
        length = int(self.headers.get("Content-Length", "0"))
        body_raw = self.rfile.read(length) if length > 0 else b"{}"
        try:
            body = json.loads(body_raw.decode("utf-8")) if body_raw else {}
        except Exception:
            self._send_json(400, {"ok": False, "error": "Invalid JSON"})
            return

        if path == "/api/config":
            try:
                updated = save_config(body)
                append_log("bridge", "INFO", "Configuration updated via API.")
                self._send_json(200, updated)
            except Exception as exc:
                self._send_json(400, {"ok": False, "error": str(exc)})
            return

        parts = path.strip("/").split("/")
        if len(parts) == 4 and parts[0] == "api" and parts[1] == "services":
            service_name, action = parts[2], parts[3]
            try:
                result = control_service(service_name, action)
                self._send_json(200 if result.get("ok") else 400, result)
            except ValueError as exc:
                self._send_json(400, {"ok": False, "error": str(exc)})
            return

        self._send_json(404, {"ok": False, "error": "Not found"})


def main() -> None:
    ensure_dirs()
    cfg = load_config()
    port = int(cfg.get("http_port", 8080))
    append_log("bridge", "OK", f"Movin Python bridge listening on 127.0.0.1:{port}.")
    server = ThreadingHTTPServer(("127.0.0.1", port), MovinBridgeHandler)

    def shutdown_handler(signum: int, _frame: Any) -> None:
        for svc in list(PROCESSES.keys()):
            control_service(svc, "stop")
        threading.Thread(target=server.shutdown, daemon=True).start()

    signal.signal(signal.SIGTERM, shutdown_handler)
    signal.signal(signal.SIGINT, shutdown_handler)
    server.serve_forever()


if __name__ == "__main__":
    main()
