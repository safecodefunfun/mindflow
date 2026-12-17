#!/bin/sh
# MindFlow 文件服务一键部署（在云服务器上以 root 执行）
set -e

[ "$(id -u)" = "0" ] || { echo "请用 root 执行"; exit 1; }

APP_DIR=/opt/mindflow-files
DATA_DIR=/var/lib/mindflow-files
PORT="${PORT:-80}"

if ! command -v node >/dev/null 2>&1; then
  echo "未检测到 Node.js，安装静态版（npmmirror）…"
  case "$(uname -m)" in
    x86_64|amd64) ARCH=x64 ;;
    aarch64|arm64) ARCH=arm64 ;;
    *) echo "不支持的架构：$(uname -m)"; exit 1 ;;
  esac
  NODE_VER=v20.18.0
  mkdir -p /usr/local/lib/nodejs
  curl -fsSL "https://npmmirror.com/mirrors/node/${NODE_VER}/node-${NODE_VER}-linux-${ARCH}.tar.xz" -o /tmp/node.tar.xz
  tar -xJf /tmp/node.tar.xz -C /usr/local/lib/nodejs
  ln -sf "/usr/local/lib/nodejs/node-${NODE_VER}-linux-${ARCH}/bin/node" /usr/local/bin/node
  ln -sf "/usr/local/lib/nodejs/node-${NODE_VER}-linux-${ARCH}/bin/npm" /usr/local/bin/npm
fi

mkdir -p "$APP_DIR" "$DATA_DIR"

PAYLOAD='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'
echo "$PAYLOAD" | base64 -d | tar -xzf - -C "$APP_DIR"

cat > /etc/systemd/system/mindflow-files.service <<EOF
[Unit]
Description=MindFlow file service
After=network.target

[Service]
Type=simple
WorkingDirectory=${APP_DIR}
Environment=FILE_SERVICE_PORT=${PORT}
Environment=FILE_STORAGE_DIR=${DATA_DIR}
ExecStart=$(command -v node) ${APP_DIR}/start.js
Restart=always
RestartSec=3

[Install]
WantedBy=multi-user.target
EOF

systemctl daemon-reload
systemctl enable --now mindflow-files
sleep 1
echo "---- 服务状态 ----"
systemctl --no-pager --lines=0 is-active mindflow-files || true
echo "---- 本机自测 ----"
curl -s -o /dev/null -w "上传接口 HTTP %{http_code}\n" -X POST -H "X-File-Name: probe.txt" -H "Content-Type: text/plain" --data "probe" "http://127.0.0.1:${PORT}/file-api/files"
echo "部署完成。"
