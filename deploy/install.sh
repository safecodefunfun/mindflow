#!/bin/sh
# MindFlow 服务器同步一键部署（在云服务器上以 root 执行）
#
#   curl -fsSL https://raw.githubusercontent.com/safecodefunfun/mindflow/main/deploy/install.sh | sudo sh
#
# 同时提供 /file-api（图片与附件）与 /sync-api（页面 + 知识库同步），
# 可重复执行：已存在的 SYNC_TOKEN 会沿用，不会让已配置好的客户端失效。
#
# 可用环境变量覆盖：PORT、SYNC_TOKEN、PUBLIC_HOST
set -e

APP_DIR=/opt/mindflow-files
FILE_DATA=/var/lib/mindflow-files
SYNC_DATA=/var/lib/mindflow-sync
UNIT=mindflow-files
DROPIN="/etc/systemd/system/${UNIT}.service.d/sync.conf"

[ "$(id -u)" = "0" ] || { echo "请用 root 执行，例如：curl -fsSL <地址> | sudo sh"; exit 1; }

say() { printf '%s\n' "$*"; }

# ---------------------------------------------------------------- Node.js
if ! command -v node >/dev/null 2>&1; then
  say "未检测到 Node.js，安装静态版（npmmirror）…"
  case "$(uname -m)" in
    x86_64|amd64) ARCH=x64 ;;
    aarch64|arm64) ARCH=arm64 ;;
    *) say "不支持的架构：$(uname -m)"; exit 1 ;;
  esac
  NODE_VER=v20.18.0
  mkdir -p /usr/local/lib/nodejs
  curl -fsSL "https://npmmirror.com/mirrors/node/${NODE_VER}/node-${NODE_VER}-linux-${ARCH}.tar.xz" -o /tmp/mindflow-node.tar.xz
  tar -xJf /tmp/mindflow-node.tar.xz -C /usr/local/lib/nodejs
  ln -sf "/usr/local/lib/nodejs/node-${NODE_VER}-linux-${ARCH}/bin/node" /usr/local/bin/node
  ln -sf "/usr/local/lib/nodejs/node-${NODE_VER}-linux-${ARCH}/bin/npm" /usr/local/bin/npm
fi

say "node: $(node -v)"

# 服务用 ESM 与 node: 前缀，Node 18 以下无法运行
if ! node -e "process.exit(Number(process.versions.node.split('.')[0]) >= 18 ? 0 : 1)"; then
  say "Node.js 版本过低（需要 18 以上），请先升级后重试"
  exit 1
fi

# ---------------------------------------------------------------- 释放服务文件
mkdir -p "$APP_DIR" "$FILE_DATA" "$SYNC_DATA"
if [ -f "$APP_DIR/start.js" ]; then
  cp "$APP_DIR/start.js" "$APP_DIR/start.js.bak"
fi
PAYLOAD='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'
echo "$PAYLOAD" | base64 -d | tar -xzf - -C "$APP_DIR"

# ---------------------------------------------------------------- 访问令牌（幂等）
TOKEN="${SYNC_TOKEN:-}"
# 令牌可能在上次写入的主服务文件里，也可能在旧版的 drop-in 里，两处都要找
if [ -z "$TOKEN" ] && [ -f "/etc/systemd/system/${UNIT}.service" ]; then
  TOKEN=$(sed -n 's/^Environment=SYNC_TOKEN=//p' "/etc/systemd/system/${UNIT}.service" | head -n 1 | tr -d '"' || true)
fi
if [ -z "$TOKEN" ] && [ -f "$DROPIN" ]; then
  TOKEN=$(sed -n 's/^Environment=SYNC_TOKEN=//p' "$DROPIN" | head -n 1 | tr -d '"' || true)
fi
if [ -z "$TOKEN" ]; then
  if command -v openssl >/dev/null 2>&1; then
    TOKEN=$(openssl rand -hex 24)
  else
    TOKEN=$(od -An -tx1 -N24 /dev/urandom | tr -d ' \n')
  fi
  say "已生成新的访问令牌"
else
  say "沿用已有访问令牌（重复部署不会让客户端失效）"
fi

# ---------------------------------------------------------------- 端口
# 重复部署时沿用上次写入的端口，避免旧服务占着 80 却让新配置去抢 8790
if [ -z "${PORT:-}" ] && [ -f "/etc/systemd/system/${UNIT}.service" ]; then
  PORT=$(sed -n 's/^Environment=FILE_SERVICE_PORT=//p' "/etc/systemd/system/${UNIT}.service" 2>/dev/null | head -n 1 | tr -d '"' || true)
fi
if [ -z "${PORT:-}" ]; then
  if ss -ltn 2>/dev/null | grep -qE '(:|\])80[[:space:]]' && ! systemctl is-active --quiet "$UNIT" 2>/dev/null; then
    PORT=8790
    say "80 端口已被其他服务占用，改用 8790"
  else
    PORT=80
  fi
fi

# ---------------------------------------------------------------- systemd
cat > "/etc/systemd/system/${UNIT}.service" <<EOF
[Unit]
Description=MindFlow file & sync service
After=network.target

[Service]
Type=simple
WorkingDirectory=${APP_DIR}
Environment=FILE_SERVICE_PORT=${PORT}
Environment=FILE_STORAGE_DIR=${FILE_DATA}
Environment=SYNC_DIR=${SYNC_DATA}
Environment=SYNC_TOKEN=${TOKEN}
ExecStart=$(command -v node) ${APP_DIR}/start.js
Restart=always
RestartSec=3

[Install]
WantedBy=multi-user.target
EOF

# 旧版把 SYNC_TOKEN 放在 drop-in 里，现已合并进主文件，保留会导致两处配置并存
if [ -f "$DROPIN" ]; then
  rm -f "$DROPIN"
  say "已把旧的 drop-in 配置合并进主服务文件"
fi

systemctl daemon-reload
systemctl enable "$UNIT" >/dev/null 2>&1 || true
systemctl restart "$UNIT"
sleep 2

if ! systemctl is-active --quiet "$UNIT"; then
  say "服务启动失败，最近日志："
  journalctl -u "$UNIT" -n 20 --no-pager || true
  exit 1
fi

# ---------------------------------------------------------------- 自测
code_sync=$(curl -s -o /dev/null -w '%{http_code}' -H "Authorization: Bearer $TOKEN" "http://127.0.0.1:${PORT}/sync-api/meta")
code_file=$(curl -s -o /dev/null -w '%{http_code}' -X POST -H "X-File-Name: probe.txt" -H "Content-Type: text/plain" --data "probe" "http://127.0.0.1:${PORT}/file-api/files")
say "自测：/sync-api/meta HTTP ${code_sync} · /file-api/files HTTP ${code_file}"

# ---------------------------------------------------------------- 公网地址
# 只探测 IPv4：云主机常同时有 IPv6，用户通常用 IPv4 访问，给出 IPv6 反而连不上
HOST="${PUBLIC_HOST:-}"
if [ -z "$HOST" ]; then
  HOST=$(curl -4 -fsS --max-time 4 https://api.ipify.org 2>/dev/null || true)
fi
if [ -z "$HOST" ]; then
  HOST=$(curl -4 -fsS --max-time 4 https://ifconfig.me 2>/dev/null || true)
fi
if [ -z "$HOST" ]; then
  HOST=$(hostname -I 2>/dev/null | tr ' ' '\n' | grep -E '^[0-9]+\.' | head -n 1)
  say "未能获取公网 IPv4，暂用内网地址，请用 PUBLIC_HOST=<公网IP> 重新执行"
fi
[ -n "$HOST" ] || { say "无法确定服务器地址，请用 PUBLIC_HOST=<公网IP> 重新执行"; exit 1; }

# IPv6 字面量放进 URL 必须加方括号
case "$HOST" in
  *:*) HOST_URL="[${HOST}]" ;;
  *) HOST_URL="$HOST" ;;
esac

if [ "$PORT" = "80" ]; then
  BASE="http://${HOST_URL}/sync-api"
else
  BASE="http://${HOST_URL}:${PORT}/sync-api"
fi

CODE=$(printf '{"u":"%s","t":"%s"}' "$BASE" "$TOKEN" | base64 | tr -d '\n' | tr '+/' '-_' | tr -d '=')

cat <<EOF

========================================
 MindFlow 同步已就绪
 服务地址：${BASE}
 访问令牌：${TOKEN}

 连接码（复制整行，粘贴到 MindFlow 设置页）：
MFSYNC:${CODE}
========================================

如果软件提示连不上，请检查：
 - 云厂商安全组是否放行 TCP ${PORT}
 - 服务器防火墙（ufw / firewalld）是否放行 TCP ${PORT}
 - 当前为 HTTP 明文传输，公网长期使用建议自行加 HTTPS 反向代理
EOF

if [ "$PORT" != "80" ]; then
  cat <<EOF

80 端口被占用，已在 ${PORT} 端口提供服务。若要通过域名或 80 端口访问，
可在现有 Nginx 中加入：

  location /sync-api/ { proxy_pass http://127.0.0.1:${PORT}; }
  location /file-api/ { proxy_pass http://127.0.0.1:${PORT}; }
EOF
fi
