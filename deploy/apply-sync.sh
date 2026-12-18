#!/bin/bash
# 在云服务器上部署 MindFlow 同步服务（与现有文件服务合并到同一进程）
# 用法：bash apply-sync.sh
set -euo pipefail

APP_DIR=/opt/mindflow-files
DATA_DIR=/var/lib/mindflow-sync
UNIT=mindflow-files

if [ "$(id -u)" -eq 0 ]; then SUDO=""; else SUDO="sudo"; fi

test -f "$APP_DIR/start.js" || { echo "未找到 $APP_DIR/start.js"; exit 1; }
test -f /tmp/mindflow-sync-service.js || { echo "未找到 /tmp/mindflow-sync-service.js"; exit 1; }
test -f /tmp/mindflow-start.js || { echo "未找到 /tmp/mindflow-start.js"; exit 1; }

$SUDO mkdir -p "$DATA_DIR"
$SUDO cp "$APP_DIR/start.js" "$APP_DIR/start.js.bak-$(date +%Y%m%d%H%M%S)"
$SUDO install -m 644 /tmp/mindflow-sync-service.js "$APP_DIR/sync-service.js"
$SUDO install -m 644 /tmp/mindflow-start.js "$APP_DIR/start.js"

TOKEN="${SYNC_TOKEN:-$(openssl rand -hex 16)}"
$SUDO mkdir -p "/etc/systemd/system/$UNIT.service.d"
$SUDO tee "/etc/systemd/system/$UNIT.service.d/sync.conf" >/dev/null <<EOF
[Service]
Environment=SYNC_DIR=$DATA_DIR
Environment=SYNC_TOKEN=$TOKEN
EOF

$SUDO systemctl daemon-reload
$SUDO systemctl restart "$UNIT"
sleep 1
echo "---- 服务状态 ----"
systemctl --no-pager --lines=0 is-active "$UNIT" || true
echo "---- 本机同步接口 ----"
curl -s -H "Authorization: Bearer $TOKEN" "http://127.0.0.1/sync-api/meta"
echo
echo "SYNC_TOKEN=$TOKEN"
