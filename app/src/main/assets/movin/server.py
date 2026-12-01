#!/usr/bin/env python3
"""
Movin-main Flask control plane (0.0.0.0:8080).
Exposes exact JSON schema for /api/status and /api/service/<id>/toggle (jellyfin, copyparty, ssh),
performs real Jellyfin /System/Info/Public health checks, reads ~/.config/termux-server/server.env,
and supervises services via $PREFIX/bin/server.
"""

import hmac
import json
import os
import shutil
import socket
import subprocess
import time
import urllib.request
from pathlib import Path
from flask import Flask, jsonify, render_template, request

HOME = Path(os.environ.get("HOME", "/data/data/com.termux/files/home"))
PREFIX = Path(os.environ.get("PREFIX", "/data/data/com.termux/files/usr"))
BASE_DIR = Path(__file__).resolve().parent
DATA_DIR = BASE_DIR / "data"
LOGS_DIR = BASE_DIR / "logs"
CONFIG_PATH = DATA_DIR / "config.json"
ENV_PATH = HOME / ".config" / "termux-server" / "server.env"
SERVER_SH = PREFIX / "bin" / "server"
START_TIME = time.monotonic()

app = Flask(
    __name__,
    template_folder=str(BASE_DIR / "templates"),
    static_folder=str(BASE_DIR / "static"),
)


def load_env_file() -> dict:
    env_map = {}
    if ENV_PATH.exists():
        for raw in ENV_PATH.read_text(encoding="utf-8", errors="ignore").splitlines():
            line = raw.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            k, v = line.split("=", 1)
            env_map[k.strip()] = v.strip().strip('"').strip("'")
    return env_map


def load_config() -> dict:
    defaults = {
        "root_path": "/sdcard/moving/media",
        "http_port": 8080,
        "jellyfin_port": 8096,
        "copyparty_port": 3923,
        "ssh_port": 8022,
        "webdav_username": "movin_admin",
        "webdav_password": "",
        "api_token": "",
        "mdns_hostname": "movin.local",
    }
    if CONFIG_PATH.exists():
        try:
            stored = json.loads(CONFIG_PATH.read_text(encoding="utf-8"))
            if isinstance(stored, dict):
                defaults.update(stored)
        except Exception:
            pass
    return defaults


def save_config(cfg: dict) -> dict:
    DATA_DIR.mkdir(parents=True, exist_ok=True)
    for key in ("http_port", "jellyfin_port", "copyparty_port", "ssh_port"):
        port = int(cfg.get(key, 8080))
        if not (1 <= port <= 65535):
            raise ValueError(f"Invalid port for {key}")
        cfg[key] = port
    CONFIG_PATH.write_text(json.dumps(cfg, indent=2), encoding="utf-8")
    return cfg


def is_port_open(port: int) -> bool:
    try:
        with socket.create_connection(("127.0.0.1", int(port)), timeout=0.25):
            return True
    except OSError:
        return False


def check_jellyfin_ready(port: int) -> bool:
    if not is_port_open(port):
        return False
    try:
        with urllib.request.urlopen(f"http://127.0.0.1:{int(port)}/System/Info/Public", timeout=0.5) as resp:
            return 200 <= resp.status < 300
    except Exception:
        return False


def get_lan_ip() -> str:
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("10.255.255.255", 1))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except Exception:
        return "127.0.0.1"


def read_cpu_percent() -> float:
    try:
        load1 = float(Path("/proc/loadavg").read_text().split()[0])
        cores = max(os.cpu_count() or 1, 1)
        return round(min(100.0, max(1.0, (load1 / cores) * 100.0)), 1)
    except Exception:
        return 0.0


def read_mem_info() -> tuple[int, int, float]:
    try:
        info = {}
        for line in Path("/proc/meminfo").read_text().splitlines():
            parts = line.split()
            if len(parts) >= 2:
                info[parts[0].rstrip(":")] = int(parts[1])
        total_mb = max(1, info.get("MemTotal", 0) // 1024)
        avail_mb = info.get("MemAvailable", info.get("MemFree", 0)) // 1024
        used_mb = max(0, total_mb - avail_mb)
        pct = round((used_mb / total_mb) * 100.0, 1)
        return used_mb, total_mb, pct
    except Exception:
        return 0, 1, 0.0


def format_uptime() -> str:
    sec = int(time.monotonic() - START_TIME)
    days, rem = divmod(sec, 86400)
    hours, rem = divmod(rem, 3600)
    mins = rem // 60
    if days > 0:
        return f"{days}d {hours}h"
    if hours > 0:
        return f"{hours}h {mins}m"
    return f"{mins}m"


def require_token():
    cfg = load_config()
    expected = cfg.get("api_token", "")
    if not expected:
        return None
    provided = request.headers.get("X-Movin-Token", "")
    if not hmac.compare_digest(provided, expected):
        return jsonify({"ok": False, "error": "Unauthorized"}), 401
    return None


@app.route("/", methods=["GET"])
def index():
    cfg = load_config()
    return render_template("index.html", lan_ip=get_lan_ip(), config=cfg)


@app.route("/api/status", methods=["GET"])
def api_status():
    auth_err = require_token()
    if auth_err:
        return auth_err
    cfg = load_config()
    env_map = load_env_file()
    lan_ip = get_lan_ip()
    ssh_user = os.environ.get("USER", "u0_a123")

    base_dir = env_map.get("COPYPARTY_SHARE") or cfg.get("root_path", "/sdcard/moving/media")
    root = Path(base_dir)
    stat_target = root if root.exists() else Path("/")
    usage = shutil.disk_usage(stat_target)
    disk_free_gb = round(usage.free / (1024.0 ** 3), 2)
    disk_total_gb = round(usage.total / (1024.0 ** 3), 2)
    mem_used, mem_total, mem_pct = read_mem_info()

    jf_port = int(cfg.get("jellyfin_port", 8096))
    cp_port = int(cfg.get("copyparty_port", 3923))
    ssh_port = int(cfg.get("ssh_port", 8022))

    jf_running = is_port_open(jf_port)
    jf_ready = check_jellyfin_ready(jf_port) if jf_running else False
    cp_running = is_port_open(cp_port)
    ssh_running = is_port_open(ssh_port)

    return jsonify(
        {
            "online": True,
            "wake_lock": True,
            "lan_ip": lan_ip,
            "system": {
                "cpu_percent": read_cpu_percent(),
                "mem_used_mb": mem_used,
                "mem_total_mb": mem_total,
                "mem_percent": mem_pct,
                "disk_free_gb": disk_free_gb,
                "disk_total_gb": disk_total_gb,
                "uptime_str": format_uptime(),
            },
            "media": {
                "base_dir": str(root),
                "jellyfin": str(root / "jellyfin"),
                "shares": str(root / "shares"),
                "downloads": str(root / "downloads"),
            },
            "services": {
                "jellyfin": {
                    "running": jf_running,
                    "ready": jf_ready,
                    "installed": (PREFIX / "bin" / "jellyfin").exists(),
                    "port": jf_port,
                    "url": f"http://{lan_ip}:{jf_port}",
                },
                "copyparty": {
                    "running": cp_running,
                    "installed": (PREFIX / "bin" / "python3").exists(),
                    "port": cp_port,
                    "user": env_map.get("SERVER_USER") or cfg.get("webdav_username", "movin_admin"),
                    "share_path": str(root),
                    "url": f"http://{lan_ip}:{cp_port}",
                },
                "ssh": {
                    "running": ssh_running,
                    "installed": (PREFIX / "bin" / "sshd").exists(),
                    "port": ssh_port,
                    "command": f"ssh {ssh_user}@{lan_ip} -p {ssh_port}",
                },
            },
        }
    )


@app.route("/api/service/<name>/toggle", methods=["POST"])
def api_service_toggle(name: str):
    auth_err = require_token()
    if auth_err:
        return auth_err
    norm = "openssh" if name == "ssh" else name
    if norm not in ("jellyfin", "copyparty", "openssh"):
        return jsonify({"ok": False, "service": name, "status": "unknown", "error": "Invalid service"}), 400
    payload = request.get_json(silent=True) or {}
    enabled = bool(payload.get("enabled", False))
    action = "start" if enabled else "stop"
    script = SERVER_SH if SERVER_SH.exists() else (BASE_DIR / "server.sh")
    res = subprocess.run([str(script), action, norm], capture_output=True, text=True, timeout=20)
    cfg = load_config()
    port = cfg["jellyfin_port"] if norm == "jellyfin" else (cfg["copyparty_port"] if norm == "copyparty" else cfg["ssh_port"])
    running = is_port_open(port)
    return jsonify(
        {
            "ok": res.returncode == 0,
            "service": name,
            "enabled": running,
            "status": "running" if running else "stopped",
            "error": None if res.returncode == 0 else (res.stderr.strip() or res.stdout.strip()),
        }
    )


@app.route("/api/logs/<scope>", methods=["GET"])
def api_logs(scope: str):
    auth_err = require_token()
    if auth_err:
        return auth_err
    LOGS_DIR.mkdir(parents=True, exist_ok=True)
    files = {
        "jellyfin": [("jellyfin.log", "jellyfin", "[Jellyfin]")],
        "copyparty": [("copyparty.log", "copyparty", "[Copyparty]")],
        "ssh": [("ssh.log", "ssh", "[SSH]")],
        "bridge": [("portal.log", "dashboard", "[Dashboard]"), ("bridge.log", "dashboard", "[Dashboard]")],
        "dashboard": [("portal.log", "dashboard", "[Dashboard]"), ("bridge.log", "dashboard", "[Dashboard]")],
    }.get(
        scope,
        [
            ("portal.log", "dashboard", "[Dashboard]"),
            ("bridge.log", "dashboard", "[Dashboard]"),
            ("jellyfin.log", "jellyfin", "[Jellyfin]"),
            ("copyparty.log", "copyparty", "[Copyparty]"),
            ("ssh.log", "ssh", "[SSH]"),
        ],
    )
    entries = []
    for fname, svc_key, default_label in files:
        fpath = LOGS_DIR / fname
        if not fpath.exists():
            continue
        fallback_ts = time.strftime("%H:%M:%S", time.localtime(fpath.stat().st_mtime))
        for raw in fpath.read_text(encoding="utf-8", errors="ignore").splitlines()[-80:]:
            line = raw.strip()
            if not line:
                continue
            parts = line.split(" ", 3)
            if len(parts) >= 4 and len(parts[0]) == 8 and parts[0][2] == ":" and parts[1].startswith("[") and parts[1].endswith("]"):
                entries.append(
                    {
                        "timestamp": parts[0],
                        "level": parts[1].strip("[]"),
                        "service_key": svc_key,
                        "service_label": parts[2],
                        "message": parts[3],
                    }
                )
            else:
                upper = line.upper()
                if "ERROR" in upper or "[ERR]" in upper or "TRACEBACK" in upper or "FATAL" in upper:
                    lvl = "ERR"
                elif "WARN" in upper or "[WRN]" in upper:
                    lvl = "WARN"
                elif "LISTENING" in upper or "RUNNING ON" in upper or "[OK]" in upper:
                    lvl = "OK"
                else:
                    lvl = "INFO"
                entries.append(
                    {
                        "timestamp": fallback_ts,
                        "level": lvl,
                        "service_key": svc_key,
                        "service_label": default_label,
                        "message": line,
                    }
                )
    return jsonify({"logs": entries[-160:]})


@app.route("/api/config", methods=["GET", "POST"])
def api_config():
    auth_err = require_token()
    if auth_err:
        return auth_err
    if request.method == "GET":
        return jsonify(load_config())
    payload = request.get_json(silent=True) or {}
    cfg = load_config()
    cfg.update(payload)
    try:
        saved = save_config(cfg)
        return jsonify(saved)
    except Exception as exc:
        return jsonify({"ok": False, "error": str(exc)}), 400


if __name__ == "__main__":
    cfg = load_config()
    load_env_file()
    app.run(host="0.0.0.0", port=int(cfg.get("http_port", 8080)), threaded=True)
