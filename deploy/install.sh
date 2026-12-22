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
USERS_DATA=/var/lib/mindflow-users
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
mkdir -p "$APP_DIR" "$FILE_DATA" "$SYNC_DATA" "$USERS_DATA"
if [ -f "$APP_DIR/start.js" ]; then
  cp "$APP_DIR/start.js" "$APP_DIR/start.js.bak"
fi
PAYLOAD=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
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
Environment=USERS_DIR=${USERS_DATA}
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
