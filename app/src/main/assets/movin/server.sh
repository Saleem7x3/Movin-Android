#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

PREFIX="${PREFIX:-/data/data/com.termux/files/usr}"
HOME="${HOME:-/data/data/com.termux/files/home}"
MOVIN_HOME="$HOME/movin"
LOG_DIR="$MOVIN_HOME/logs"
ENV_FILE="$HOME/.config/termux-server/server.env"

mkdir -p "$LOG_DIR"

if [ -f "$ENV_FILE" ]; then
  # shellcheck disable=SC1090
  source "$ENV_FILE"
fi

export DOTNET_GC_LIMIT="${DOTNET_GC_LIMIT:-500000000}"
SERVER_USER="${SERVER_USER:-movin_admin}"
SERVER_PASS="${SERVER_PASS:-}"
COPYPARTY_SHARE="${COPYPARTY_SHARE:-/sdcard/moving/media}"

ACTION="${1:-status}"
TARGET="${2:-all}"

start_jellyfin() {
  pkill -f jellyfin >/dev/null 2>&1 || true
  nohup jellyfin --datadir "$MOVIN_HOME/data/jellyfin" >> "$LOG_DIR/jellyfin.log" 2>&1 &
}

stop_jellyfin() {
  pkill -f jellyfin >/dev/null 2>&1 || true
}

start_copyparty() {
  pkill -f copyparty >/dev/null 2>&1 || true
  if [ -n "$SERVER_PASS" ]; then
    nohup python3 -m copyparty -p 3923 -a "${SERVER_USER}:${SERVER_PASS}" -v "${COPYPARTY_SHARE}:/dav:rwd,${SERVER_USER}" >> "$LOG_DIR/copyparty.log" 2>&1 &
  else
    nohup python3 -m copyparty -p 3923 -v "${COPYPARTY_SHARE}:/dav:r" >> "$LOG_DIR/copyparty.log" 2>&1 &
  fi
}

stop_copyparty() {
  pkill -f copyparty >/dev/null 2>&1 || true
}

start_openssh() {
  sshd >> "$LOG_DIR/ssh.log" 2>&1 || true
}

stop_openssh() {
  pkill -x sshd >/dev/null 2>&1 || true
}

run_for_service() {
  local act="$1"
  local svc="$2"
  case "$svc" in
    jellyfin)
      [ "$act" = "stop" ] && stop_jellyfin
      [ "$act" = "start" ] && start_jellyfin
      [ "$act" = "restart" ] && { stop_jellyfin; sleep 1; start_jellyfin; }
      ;;
    copyparty)
      [ "$act" = "stop" ] && stop_copyparty
      [ "$act" = "start" ] && start_copyparty
      [ "$act" = "restart" ] && { stop_copyparty; sleep 1; start_copyparty; }
      ;;
    openssh)
      [ "$act" = "stop" ] && stop_openssh
      [ "$act" = "start" ] && start_openssh
      [ "$act" = "restart" ] && { stop_openssh; sleep 1; start_openssh; }
      ;;
    all)
      run_for_service "$act" jellyfin
      run_for_service "$act" copyparty
      run_for_service "$act" openssh
      ;;
  esac
}

case "$ACTION" in
  start|stop|restart)
    run_for_service "$ACTION" "$TARGET"
    ;;
  status)
    pgrep -a -f "jellyfin|copyparty|sshd|server.py" || true
    ;;
  *)
    echo "Usage: server {start|stop|restart|status} [jellyfin|copyparty|openssh|all]"
    exit 1
    ;;
esac
