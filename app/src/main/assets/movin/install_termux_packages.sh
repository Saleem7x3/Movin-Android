#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

pkg update -y
pkg install -y python python-pip ffmpeg jellyfin-server openssh iproute2 procps
pip install --no-cache-dir flask copyparty
ssh-keygen -A

chmod 755 "$PREFIX/bin/server" "$HOME/movin/server.sh"
chmod 600 "$HOME/.config/termux-server/server.env"
echo "Movin Termux packages installed. Start with: server start all && python3 ~/movin/server.py"
