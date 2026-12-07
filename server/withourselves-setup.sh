#!/bin/sh
# Installs or updates With Ourselves (online social deduction) on the Mist server: /opt/withourselves, systemd service "withourselves" on
# 127.0.0.1:3210, and nginx route /withourselves/ (HTTPS + WebSocket). Run from the repo: sh server/withourselves-setup.sh
set -e
REPO=$(cd "$(dirname "$0")/.." && pwd)
mkdir -p /opt/withourselves/data
cp -r "$REPO/games/withourselves/server.js" "$REPO/games/withourselves/package.json" "$REPO/games/withourselves/shared" "$REPO/games/withourselves/public" /opt/withourselves/
cd /opt/withourselves && npm install --omit=dev --no-audit --no-fund --silent
chown -R www-data:www-data /opt/withourselves
NODE=$(command -v node)
cat > /etc/systemd/system/withourselves.service <<UNIT
[Unit]
Description=With Ourselves game server (Mist)
After=network.target

[Service]
User=www-data
WorkingDirectory=/opt/withourselves
Environment=PORT=3210 HOST=127.0.0.1 DATA_DIR=/opt/withourselves/data
ExecStart=$NODE server.js
Restart=always
RestartSec=3

[Install]
WantedBy=multi-user.target
UNIT
cat > /etc/nginx/snippets/withourselves.conf <<'NGX'
location = /withourselves { return 301 /withourselves/; }
location /withourselves/ {
  proxy_pass http://127.0.0.1:3210/;
  proxy_http_version 1.1;
  proxy_set_header Upgrade $http_upgrade;
  proxy_set_header Connection "upgrade";
  proxy_set_header Host $host;
  proxy_read_timeout 300s;
}
NGX
F=$(grep -Rl "3100" /etc/nginx/sites-enabled/ | head -1)
grep -q "snippets/withourselves.conf" "$F" || sed -i --follow-symlinks '0,/location \/ {/s//include snippets\/withourselves.conf;\n    location \/ {/' "$F"
systemctl daemon-reload
systemctl enable withourselves >/dev/null 2>&1
systemctl restart withourselves
nginx -t && systemctl reload nginx
sleep 2
systemctl is-active withourselves
curl -s http://127.0.0.1:3210/healthz; echo
