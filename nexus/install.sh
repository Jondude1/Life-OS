#!/usr/bin/env bash
# Installs the Life OS vault service on Nexus as a systemd --user service on port 8766.
# Usage: LIFEOS_VAULT=/path/to/your/ObsidianVault bash install.sh
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
vault="${LIFEOS_VAULT:-${ATLAS_VAULT:-$HOME/Documents/Hermes}}"
port="${LIFEOS_PORT:-8766}"
# Research jobs run Hermes here; the service's PATH is short, so find it now.
hermes_bin="${LIFEOS_HERMES_BIN:-$(command -v hermes || echo "$HOME/.local/bin/hermes")}"
python3 -m venv "$here/.venv"
"$here/.venv/bin/pip" install -q -r "$here/requirements.txt"
mkdir -p "$HOME/.config/systemd/user"
cat > "$HOME/.config/systemd/user/lifeos-vault.service" <<UNIT
[Unit]
Description=Life OS vault service
After=network-online.target

[Service]
WorkingDirectory=$here
Environment=LIFEOS_VAULT=$vault
Environment=PATH=$HOME/.local/bin:/usr/local/bin:/usr/bin:/bin
Environment=LIFEOS_HERMES_BIN=$hermes_bin
${LIFEOS_TOKEN:+Environment=LIFEOS_TOKEN=$LIFEOS_TOKEN}
${ATLAS_TOKEN:+Environment=ATLAS_TOKEN=$ATLAS_TOKEN}
ExecStart=$here/.venv/bin/uvicorn lifeos_server:app --host 0.0.0.0 --port $port
Restart=always

[Install]
WantedBy=default.target
UNIT
systemctl --user daemon-reload
systemctl --user enable --now lifeos-vault.service
echo "Life OS vault service running on port $port, vault: $vault"
echo "If it should start at boot without you logging in: loginctl enable-linger $USER"
echo "No token needed: your own devices on your tailnet are let in (Tailscale says who owns each device)."
echo "Research: jobs run Hermes at $hermes_bin and are kept in ~/.config/lifeos/research; any of your devices can use /research."
echo "Home Assistant: open Systems in Life OS and tap Connect; you sign in once and the sign-in stays here on Nexus."
