#!/usr/bin/env bash
#
# OpenHIS 云诊所 · nginx / HTTPS 管理
#
# 功能：
#   - 自动获取本机内网 IP（也可在 deploy.env 里用 LAN_IP 指定）
#   - 首次启动自动生成本机自签名证书（SAN 含内网 IP / 127.0.0.1 / localhost）
#   - 证书过期或内网 IP 变化时自动重新生成
#   - 渲染 nginx 配置：443 TLS + /api 反代 127.0.0.1:7016 + dist 静态文件
#   - 支持外部证书：deploy.env 里设置 SSL_CERT / SSL_KEY
#
# 用法：
#   deploy/nginx.sh start      启动（在交互终端会提示 sudo 密码以绑定 443）
#   deploy/nginx.sh stop       停止
#   deploy/nginx.sh restart    重启
#   deploy/nginx.sh status     状态 + 访问地址
#   deploy/nginx.sh cert       只生成/检查证书
#   deploy/nginx.sh config     只渲染配置并 nginx -t
#   deploy/nginx.sh url        输出当前访问地址
#
# 说明：
#   绑定 80/443 需要 root。无 root 时（例如从 Agent/后台执行）自动降级到
#   FALLBACK_HTTPS_PORT（默认 8443），保证内网仍可访问；需要 443 时在终端执行
#   sudo deploy/nginx.sh start 或在交互终端运行 deploy/start.sh 输入 sudo 密码。
#
set -euo pipefail

DEPLOY_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$DEPLOY_DIR/.." && pwd)"

# ---------- 默认配置（可被 deploy/deploy.env 覆盖） ----------
HTTPS_PORT_DEFAULT=443
HTTP_PORT_DEFAULT=80
FALLBACK_HTTPS_PORT_DEFAULT=8443
BACKEND_PORT_DEFAULT=7016

if [[ -f "$DEPLOY_DIR/deploy.env" ]]; then
  # shellcheck disable=SC1091
  source "$DEPLOY_DIR/deploy.env"
fi

HTTPS_PORT="${HTTPS_PORT:-$HTTPS_PORT_DEFAULT}"
HTTP_PORT="${HTTP_PORT:-$HTTP_PORT_DEFAULT}"
FALLBACK_HTTPS_PORT="${FALLBACK_HTTPS_PORT:-$FALLBACK_HTTPS_PORT_DEFAULT}"
BACKEND_PORT="${BACKEND_PORT:-$BACKEND_PORT_DEFAULT}"

DIST="${DIST:-$ROOT_DIR/Code/medical2.0/client/dist}"
TEMPLATE="$DEPLOY_DIR/nginx/nginx.conf.template"
SSL_DIR_DEFAULT="$DEPLOY_DIR/nginx/ssl"
DEFAULT_CERT="$SSL_DIR_DEFAULT/server.crt"
DEFAULT_KEY="$SSL_DIR_DEFAULT/server.key"

RUN_DIR="$DEPLOY_DIR/run"
LOG_DIR="$DEPLOY_DIR/logs"
CONF="$RUN_DIR/nginx.conf"
PID_FILE="$RUN_DIR/nginx.pid"
PORT_FILE="$RUN_DIR/nginx.port"
MIME_FILE="$RUN_DIR/mime.types"

NGINX_BIN="${NGINX_BIN:-$(command -v nginx 2>/dev/null || true)}"
[[ -n "$NGINX_BIN" ]] || NGINX_BIN="/opt/homebrew/bin/nginx"

HOST_NAME="$(scutil --get LocalHostName 2>/dev/null | tr -d ' ' || true)"
if [[ -z "$HOST_NAME" ]]; then
  HOST_NAME="$(hostname -s 2>/dev/null || hostname 2>/dev/null | cut -d. -f1 || true)"
fi

red()   { printf '\033[31m%s\033[0m\n' "$*"; }
green() { printf '\033[32m%s\033[0m\n' "$*"; }
yellow(){ printf '\033[33m%s\033[0m\n' "$*"; }
info()  { printf '[nginx] %s\n' "$*"; }

# 本机内网 IP：优先默认路由网卡，其次 en0/en1，最后 ifconfig
detect_lan_ip() {
  local ip="" iface=""
  if command -v ipconfig >/dev/null 2>&1; then
    iface="$(route -n get default 2>/dev/null | awk '/interface:/{print $2; exit}' || true)"
    if [[ -n "$iface" ]]; then
      ip="$(ipconfig getifaddr "$iface" 2>/dev/null || true)"
    fi
    if [[ -z "$ip" ]]; then
      ip="$(ipconfig getifaddr en0 2>/dev/null || true)"
    fi
    if [[ -z "$ip" ]]; then
      ip="$(ipconfig getifaddr en1 2>/dev/null || true)"
    fi
  fi
  if [[ -z "$ip" ]] && command -v hostname >/dev/null 2>&1; then
    ip="$(hostname -I 2>/dev/null | awk '{print $1}' || true)"
  fi
  if [[ -z "$ip" ]] && command -v ifconfig >/dev/null 2>&1; then
    ip="$(ifconfig 2>/dev/null | awk '/inet / && $2 != "127.0.0.1" {print $2; exit}' || true)"
  fi
  printf '%s' "${ip:-127.0.0.1}"
}

LAN_IP="${LAN_IP:-$(detect_lan_ip)}"

ensure_dirs() {
  mkdir -p "$RUN_DIR" "$LOG_DIR" "$SSL_DIR_DEFAULT"
  mkdir -p "$RUN_DIR/nginx-tmp/client_body" "$RUN_DIR/nginx-tmp/proxy" \
           "$RUN_DIR/nginx-tmp/fastcgi" "$RUN_DIR/nginx-tmp/uwsgi" "$RUN_DIR/nginx-tmp/scgi"
  touch "$LOG_DIR/nginx-error.log" "$LOG_DIR/nginx-access.log" 2>/dev/null || true
  chmod 666 "$LOG_DIR/nginx-error.log" "$LOG_DIR/nginx-access.log" 2>/dev/null || true
}

write_mime_types() {
  cat >"$MIME_FILE" <<'EOF'
types {
    text/html                             html htm;
    text/css                              css;
    application/javascript                js mjs;
    application/json                      json;
    application/xml                       xml;
    image/png                             png;
    image/jpeg                            jpg jpeg;
    image/gif                             gif;
    image/svg+xml                         svg;
    image/x-icon                          ico;
    image/webp                            webp;
    font/woff                             woff;
    font/woff2                            woff2;
    font/ttf                              ttf;
    application/vnd.ms-fontobject         eot;
    application/pdf                       pdf;
    application/zip                       zip;
    application/msword                    doc;
    application/vnd.openxmlformats-officedocument.wordprocessingml.document docx;
    application/vnd.ms-excel              xls;
    application/vnd.openxmlformats-officedocument.spreadsheetml.sheet xlsx;
    text/plain                            txt;
    video/mp4                             mp4;
}
EOF
}

cert_san_ok() { # cert_file
  local cert="$1"
  [[ -f "$cert" ]] || return 1
  openssl x509 -in "$cert" -noout -text 2>/dev/null | grep -q "IP Address:${LAN_IP}"
}

ensure_cert() {
  ensure_dirs

  # 1) 外部正式证书（deploy.env: SSL_CERT / SSL_KEY）
  if [[ -n "${SSL_CERT:-}" && -f "${SSL_CERT}" && -n "${SSL_KEY:-}" && -f "${SSL_KEY}" ]]; then
    CERT_PATH="$SSL_CERT"
    KEY_PATH="$SSL_KEY"
    info "使用外部证书: $CERT_PATH"
    return 0
  fi

  CERT_PATH="$DEFAULT_CERT"
  KEY_PATH="$DEFAULT_KEY"

  # 2) 已有证书且 SAN 含当前内网 IP、未临近过期：复用
  if cert_san_ok "$CERT_PATH" && openssl x509 -checkend 86400 -noout -in "$CERT_PATH" >/dev/null 2>&1; then
    info "复用证书: ${CERT_PATH}（SAN 含 ${LAN_IP}）"
    return 0
  fi

  # 3) 自动生成本机自签名证书
  info "生成自签名证书（CN=${LAN_IP}，SAN=$LAN_IP/127.0.0.1/localhost${HOST_NAME:+/$HOST_NAME}）"
  local tmp alt_dns
  tmp="$(mktemp -t openhis-cert.XXXXXX)"
  alt_dns="DNS.1 = localhost"
  if [[ -n "$HOST_NAME" ]]; then
    alt_dns="$alt_dns"$'\n'"DNS.2 = $HOST_NAME"
  fi
  cat >"$tmp" <<EOF
[req]
distinguished_name = dn
x509_extensions = v3
prompt = no

[dn]
CN = $LAN_IP

[v3]
subjectAltName = @alt
basicConstraints = CA:FALSE
keyUsage = digitalSignature, keyEncipherment
extendedKeyUsage = serverAuth

[alt]
IP.1 = $LAN_IP
IP.2 = 127.0.0.1
$alt_dns
EOF
  if ! openssl req -x509 -newkey rsa:2048 -sha256 -nodes -days 825 \
      -keyout "$KEY_PATH" -out "$CERT_PATH" -config "$tmp" >/dev/null 2>&1; then
    rm -f "$tmp"
    red "证书生成失败，请确认已安装 openssl"
    return 1
  fi
  rm -f "$tmp"
  chmod 600 "$KEY_PATH"
  chmod 644 "$CERT_PATH"
  green "证书已生成: $CERT_PATH"
}

render_config() { # https_port http_port
  local port="$1" http="$2"
  ensure_dirs
  write_mime_types

  local server_name="$LAN_IP localhost"
  if [[ -n "$HOST_NAME" ]]; then
    server_name="$server_name $HOST_NAME"
  fi

  local tmp="$CONF.tmp"
  sed \
    -e "s|__RUN_DIR__|$RUN_DIR|g" \
    -e "s|__LOG_DIR__|$LOG_DIR|g" \
    -e "s|__MIME_TYPES__|$MIME_FILE|g" \
    -e "s|__SSL_CERT__|$CERT_PATH|g" \
    -e "s|__SSL_KEY__|$KEY_PATH|g" \
    -e "s|__DIST__|$DIST|g" \
    -e "s|__BACKEND_PORT__|$BACKEND_PORT|g" \
    -e "s|__HTTPS_PORT__|$port|g" \
    -e "s|__HTTP_PORT__|${http:-80}|g" \
    -e "s|__SERVER_NAME__|$server_name|g" \
    "$TEMPLATE" >"$tmp"

  if [[ -z "$http" ]]; then
    # 无 root 或高端口：去掉 80 -> 443 跳转
    sed '/# __HTTP_SERVER_BEGIN__/,/# __HTTP_SERVER_END__/d' "$tmp" >"$CONF"
    rm -f "$tmp"
  else
    mv "$tmp" "$CONF"
  fi
}

nginx_test() {
  [[ -x "$NGINX_BIN" ]] || { red "找不到 nginx：${NGINX_BIN}（可 brew install nginx）"; return 1; }
  "$NGINX_BIN" -t -c "$CONF"
}

pid_alive() { # pid（ps 能看到 root 进程；kill -0 对非 root 进程会 EPERM）
  local pid="$1"
  [[ -n "$pid" ]] || return 1
  ps -p "$pid" >/dev/null 2>&1
}

nginx_pid() {
  if [[ -f "$PID_FILE" ]]; then
    cat "$PID_FILE" 2>/dev/null || true
  fi
}

nginx_running() {
  local pid; pid="$(nginx_pid)"
  if pid_alive "$pid"; then
    return 0
  fi
  return 1
}

current_port() {
  if [[ -f "$PORT_FILE" ]]; then
    cat "$PORT_FILE" 2>/dev/null || true
  else
    echo "$HTTPS_PORT"
  fi
}

url() {
  local port; port="$(current_port)"
  if [[ "$port" == "443" ]]; then
    printf 'https://%s/' "$LAN_IP"
  else
    printf 'https://%s:%s/' "$LAN_IP" "$port"
  fi
}

stop_nginx() { # quiet?
  local quiet="${1:-0}" pid owner waited=0
  pid="$(nginx_pid)"
  if [[ -z "$pid" ]]; then
    [[ "$quiet" == "1" ]] || info "nginx 未运行"
    rm -f "$PID_FILE" "$PORT_FILE"
    return 0
  fi
  if ! pid_alive "$pid"; then
    rm -f "$PID_FILE" "$PORT_FILE"
    return 0
  fi
  owner="$(ps -o user= -p "$pid" 2>/dev/null | tr -d ' ' || true)"
  [[ "$quiet" == "1" ]] || info "停止 nginx (PID $pid, owner=$owner)"
  if [[ "$owner" == "$(whoami)" ]]; then
    kill -QUIT "$pid" 2>/dev/null || true
  elif sudo -n true 2>/dev/null; then
    sudo -n kill -QUIT "$pid" 2>/dev/null || true
  elif [[ -t 0 ]]; then
    sudo kill -QUIT "$pid" 2>/dev/null || true
  else
    red "nginx 以 $owner 运行，当前无 root 权限停止；请执行：sudo kill -QUIT $pid"
    return 1
  fi
  for _ in $(seq 1 40); do
    pid_alive "$pid" || break
    sleep 0.25
    waited=$((waited + 1))
  done
  if pid_alive "$pid"; then
    yellow "nginx 未在 10s 内退出（PID ${pid}），请执行：sudo kill -QUIT ${pid}"
    return 1
  fi
  rm -f "$PID_FILE" "$PORT_FILE"
  [[ "$quiet" == "1" ]] || green "nginx 已停止"
  return 0
}

start_nginx() {
  ensure_dirs

  if [[ ! -f "$DIST/index.html" ]]; then
    red "前端产物不存在: $DIST/index.html"
    red "请先构建：./deploy/build-frontend.sh"
    exit 1
  fi

  if [[ ! -x "$NGINX_BIN" ]]; then
    red "未安装 nginx（${NGINX_BIN}）"
    red "请先安装：brew install nginx"
    exit 1
  fi

  ensure_cert

  local port="$HTTPS_PORT" http="$HTTP_PORT" priv=0 sudo_cmd=""
  if (( EUID == 0 )); then
    priv=1
  elif (( HTTPS_PORT < 1024 )); then
    # 80/443 需要 root：优先无密码 sudo，其次交互 sudo，最后降级
    if sudo -n true 2>/dev/null; then
      priv=1
      sudo_cmd="sudo -n"
    elif [[ -t 0 ]]; then
      priv=1
      sudo_cmd="sudo"
    else
      port="$FALLBACK_HTTPS_PORT"
      http=""
      yellow "当前无 root 权限，443 无法绑定，先以 $port 启动"
      yellow "需要 443：在终端执行 sudo deploy/nginx.sh start（或交互终端运行 ./deploy/start.sh 输入 sudo 密码）"
    fi
  else
    # 自定义高端口：直接当前用户运行，80 跳转需要 root，不启用
    http=""
  fi

  render_config "$port" "$http"
  nginx_test || exit 1

  # 先停旧实例，避免端口冲突/旧配置
  stop_nginx 1 || exit 1

  info "启动 nginx (HTTPS $port, 静态目录 $DIST, API http://127.0.0.1:$BACKEND_PORT)"
  if (( priv == 1 )); then
    if [[ "$sudo_cmd" == "sudo" ]]; then
      sudo "$NGINX_BIN" -c "$CONF"
    else
      sudo -n "$NGINX_BIN" -c "$CONF"
    fi
  else
    "$NGINX_BIN" -c "$CONF"
  fi

  local ok=0
  for _ in $(seq 1 40); do
    if nginx_running && curl -k -s -o /dev/null --max-time 2 "https://127.0.0.1:$port/" 2>/dev/null; then
      ok=1
      break
    fi
    sleep 0.25
  done
  if (( ok == 0 )); then
    red "nginx 启动失败或 HTTPS 未就绪"
    tail -30 "$LOG_DIR/nginx-error.log" 2>/dev/null || true
    exit 1
  fi

  echo "$port" >"$PORT_FILE"

  # 以 sudo 整体运行时，把运行产物/证书归还给调用者，避免后续普通用户无法读写
  if (( EUID == 0 )) && [[ -n "${SUDO_USER:-}" ]]; then
    chown -R "$SUDO_USER" "$RUN_DIR" 2>/dev/null || true
    chown -R "$SUDO_USER" "$SSL_DIR_DEFAULT" 2>/dev/null || true
  fi

  green "nginx 已启动: $(url)"
  if [[ "$port" != "$HTTPS_PORT" ]]; then
    yellow "当前为降级端口 ${port}；绑定 $HTTPS_PORT 请用 sudo 启动"
  fi
}

cert_info() {
  local cert="${CERT_PATH:-${SSL_CERT:-$DEFAULT_CERT}}"
  if [[ -f "$cert" ]]; then
    info "证书: $cert"
    openssl x509 -in "$cert" -noout -subject -dates -ext subjectAltName 2>/dev/null || true
  else
    yellow "证书不存在: $cert"
  fi
}

status_nginx() {
  local pid port code
  pid="$(nginx_pid)"
  port="$(current_port)"
  if pid_alive "$pid"; then
    printf '  %-8s ✅ 运行中  PID %-7s 端口 %s\n' "nginx" "$pid" "$port"
  else
    printf '  %-8s ❌ 未运行          端口 %s\n' "nginx" "$port"
  fi
  if [[ -f "$CONF" ]]; then
    printf '  访问      %s\n' "$(url)"
  else
    printf '  访问      未生成配置（先执行 ./deploy/start.sh）\n'
  fi
  code="$(curl -k -s -o /dev/null -w '%{http_code}' --max-time 2 "https://127.0.0.1:$port/" 2>/dev/null || true)"
  printf '  HTTPS :%s -> %s\n' "$port" "${code:--}"
  cert_info
}

usage() {
  cat <<EOF
用法: deploy/nginx.sh [start|stop|restart|status|cert|config|url]

  start    生成证书/配置并启动 nginx（443 需要 sudo；无 root 时降级 8443）
  stop     停止 nginx（root 启动的实例需要 sudo）
  restart  重启
  status   状态与访问地址
  cert     生成/检查自签名证书
  config   仅渲染配置并 nginx -t
  url      输出当前访问地址
EOF
}

case "${1:-start}" in
  start)   start_nginx ;;
  stop)    stop_nginx 0 ;;
  restart) stop_nginx 1 || true; start_nginx ;;
  status)  status_nginx ;;
  cert)    ensure_cert; cert_info ;;
  config)  ensure_dirs; ensure_cert; render_config "$HTTPS_PORT" "$HTTP_PORT"; nginx_test ;;
  url)     url ;;
  *)       usage; exit 1 ;;
esac
