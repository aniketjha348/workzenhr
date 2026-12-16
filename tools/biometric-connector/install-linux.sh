#!/usr/bin/env bash
# Workzen HR biometric connector -- Linux systemd installer (Wave BF).
# Run as root from this folder:
#   sudo bash install-linux.sh
# Uninstall: sudo bash install-linux.sh --uninstall
set -euo pipefail

SVC=workzen-biometric-connector
INSTALL_DIR=/opt/workzenhr/biometric-connector

if [[ "${1:-}" == "--uninstall" ]]; then
  systemctl disable --now "$SVC" 2>/dev/null || true
  rm -f "/etc/systemd/system/${SVC}.service"
  systemctl daemon-reload
  echo "Service removed. Files left in $INSTALL_DIR (delete manually)."
  exit 0
fi

mkdir -p "$INSTALL_DIR"
cp "$(dirname "$0")/connector.py" "$(dirname "$0")/simulator.py" "$INSTALL_DIR/"
chmod 750 "$INSTALL_DIR"

if [[ ! -f "$INSTALL_DIR/connector.json" ]]; then
  cat <<'EOF'
WARNING: connector.json not found in /opt/workzenhr/biometric-connector --
create it before starting, e.g.:
  { "base_url": "https://...", "connector_id": "...", "token": "bzk_conn_...", "devices": [...] }
Restrict its permissions: chmod 600 connector.json (it holds the token).
EOF
fi

cat > "/etc/systemd/system/${SVC}.service" <<EOF
[Unit]
Description=Workzen HR biometric connector (LAN device sync)
After=network-online.target
Wants=network-online.target

[Service]
Type=simple
WorkingDirectory=$INSTALL_DIR
ExecStart=/usr/bin/python3 $INSTALL_DIR/connector.py --config $INSTALL_DIR/connector.json
Restart=on-failure
RestartSec=10
# Run unprivileged; adjust User= if you created a dedicated account.
User=nobody
NoNewPrivileges=true
ProtectSystem=full
ReadWritePaths=$INSTALL_DIR

[Install]
WantedBy=multi-user.target
EOF

systemctl daemon-reload
systemctl enable --now "$SVC"
echo "Installed and started $SVC. Logs: journalctl -u $SVC -f"
