#!/bin/bash
# 在云服务器上以 ubuntu 用户执行（内部用 sudo）
set -e

if ! command -v node >/dev/null 2>&1; then
  echo "安装 Node.js 20（npmmirror）…"
  curl -fsSL https://npmmirror.com/mirrors/node/v20.18.0/node-v20.18.0-linux-x64.tar.xz -o /tmp/node.tar.xz
  sudo mkdir -p /usr/local/lib/nodejs
  sudo tar -xJf /tmp/node.tar.xz -C /usr/local/lib/nodejs
  sudo ln -sf /usr/local/lib/nodejs/node-v20.18.0-linux-x64/bin/node /usr/local/bin/node
  sudo ln -sf /usr/local/lib/nodejs/node-v20.18.0-linux-x64/bin/npm /usr/local/bin/npm
fi

echo "node: $(node -v)"

sudo mkdir -p /opt/mindflow-files /var/lib/mindflow-files
sudo tar -xzf /tmp/pkg.tar.gz -C /opt/mindflow-files
sudo cp /tmp/mindflow-files.service /etc/systemd/system/mindflow-files.service
sudo systemctl daemon-reload
sudo systemctl enable --now mindflow-files

sleep 1
echo "---- 服务状态 ----"
systemctl --no-pager --lines=0 is-active mindflow-files || true
echo "---- 本机自测 ----"
curl -s -o /dev/null -w 'UPLOAD_HTTP=%{http_code}\n' -X POST \
  -H 'X-File-Name: probe.txt' -H 'Content-Type: text/plain' \
  --data 'probe' http://127.0.0.1/file-api/files
echo "完成"
