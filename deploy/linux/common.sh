#!/usr/bin/env bash
#
# 把脉云诊所 · Linux（腾讯云轻量）部署公共函数
#
# 该文件只被同目录下的脚本 source，不直接执行。
# 约定：所有脚本以 root 运行；配置在 /etc/openhis-clinic/deploy.env。
#
set -euo pipefail

APP_ROOT="/opt/openhis-clinic"
RELEASES_DIR="$APP_ROOT/releases"
CURRENT_LINK="$APP_ROOT/current"
BIN_DIR="$APP_ROOT/bin"
CONF_DIR="/etc/openhis-clinic"
ENV_FILE="$CONF_DIR/deploy.env"
SSL_DIR="$CONF_DIR/ssl"
STATE_DIR="/var/lib/openhis-clinic"
LOG_DIR="$STATE_DIR/logs"
DUMP_DIR="$STATE_DIR/dumps"
BACKUP_DIR="/var/backups/openhis-clinic"
ACME_WEBROOT="/var/www/openhis-acme"
NGINX_SITE_NAME="openhis-clinic"
# shellcheck disable=SC2034  # 被 install.sh/update.sh 使用
NGINX_SITE="/etc/nginx/sites-available/$NGINX_SITE_NAME"
# shellcheck disable=SC2034  # 被 install.sh 使用
SYSTEMD_DIR="/etc/systemd/system"

# ---------- 默认值（可被 deploy.env 覆盖） ----------
BACKEND_PORT_DEFAULT=7016
DB_HOST_DEFAULT="127.0.0.1"
DB_PORT_DEFAULT=3306
DB_NAME_DEFAULT="md_yzs"
DB_USER_DEFAULT="clinic"
BACKUP_RETAIN_DAYS_DEFAULT=14
DOMAIN_DEFAULT=""
PUBLIC_IP_DEFAULT=""
SSL_CERT_DEFAULT=""
SSL_KEY_DEFAULT=""
ENABLE_HSTS_DEFAULT=0
TZ_DEFAULT="Asia/Shanghai"
JAVA_OPTS_DEFAULT='-Xms256m -Xmx768m -XX:MetaspaceSize=128m -XX:MaxMetaspaceSize=256m -Xss512k -XX:+UseSerialGC -XX:ReservedCodeCacheSize=64m -XX:+ExitOnOutOfMemoryError -XX:+HeapDumpOnOutOfMemoryError -XX:HeapDumpPath=/var/lib/openhis-clinic/dumps -Djava.security.egd=file:/dev/./urandom -Djava.awt.headless=true'
EXTRA_ARGS_DEFAULT='--server.tomcat.max-threads=40 --server.tomcat.min-spare-threads=5 --server.tomcat.accept-count=100 --server.tomcat.max-connections=200 --mybatis.configuration.log-impl=org.apache.ibatis.logging.slf4j.Slf4jImpl --logging.level.com.geeke=info --logging.level.com.geeke.gen.dao=info --logging.level.com.geeke.admin.dao=info --logging.level.com.geeke.sys.dao=info --logging.level.org.camunda=warn'

red()    { printf '\033[31m%s\033[0m\n' "$*"; }
green()  { printf '\033[32m%s\033[0m\n' "$*"; }
yellow() { printf '\033[33m%s\033[0m\n' "$*"; }
info()   { printf '[openhis] %s\n' "$*"; }
ok()     { green "[openhis] $*"; }
warn()   { yellow "[openhis] $*"; }
die()    { red "[openhis] $*"; exit 1; }

require_root() {
  [[ "${EUID}" -eq 0 ]] || die "请用 root 执行（sudo $0）"
}

require_cmd() {
  command -v "$1" >/dev/null 2>&1 || die "缺少命令: $1"
}

load_env() {
  if [[ -f "$ENV_FILE" ]]; then
    set -a
    # shellcheck disable=SC1090
    source "$ENV_FILE"
    set +a
  fi

  BACKEND_PORT="${BACKEND_PORT:-$BACKEND_PORT_DEFAULT}"
  DB_HOST="${DB_HOST:-$DB_HOST_DEFAULT}"
  DB_PORT="${DB_PORT:-$DB_PORT_DEFAULT}"
  DB_NAME="${DB_NAME:-$DB_NAME_DEFAULT}"
  DB_USER="${DB_USER:-$DB_USER_DEFAULT}"
  DB_PASSWORD="${DB_PASSWORD:-}"
  DB_URL="${DB_URL:-}"
  JWT_SECRET="${JWT_SECRET:-}"
  DOMAIN="${DOMAIN:-$DOMAIN_DEFAULT}"
  PUBLIC_IP="${PUBLIC_IP:-$PUBLIC_IP_DEFAULT}"
  SSL_CERT="${SSL_CERT:-$SSL_CERT_DEFAULT}"
  SSL_KEY="${SSL_KEY:-$SSL_KEY_DEFAULT}"
  ENABLE_HSTS="${ENABLE_HSTS:-$ENABLE_HSTS_DEFAULT}"
  BACKUP_RETAIN_DAYS="${BACKUP_RETAIN_DAYS:-$BACKUP_RETAIN_DAYS_DEFAULT}"
  TZ="${TZ:-$TZ_DEFAULT}"
  JAVA_OPTS="${JAVA_OPTS:-$JAVA_OPTS_DEFAULT}"
  EXTRA_ARGS="${EXTRA_ARGS:-$EXTRA_ARGS_DEFAULT}"
}

ensure_dirs() {
  mkdir -p "$APP_ROOT" "$RELEASES_DIR" "$BIN_DIR" "$CONF_DIR" "$SSL_DIR" \
           "$STATE_DIR" "$LOG_DIR" "$DUMP_DIR" "$BACKUP_DIR" "$ACME_WEBROOT"
  chmod 700 "$CONF_DIR" "$SSL_DIR"
  chmod 750 "$STATE_DIR" "$LOG_DIR" "$DUMP_DIR"
}

detect_public_ip() {
  # 腾讯云元数据服务；拿不到就返回空，由 --public-ip 或 DOMAIN 兜底
  local ip=""
  ip="$(curl -fsS --max-time 2 http://metadata.tencentyun.com/latest/meta-data/public-ipv4 2>/dev/null || true)"
  [[ "$ip" =~ ^[0-9]{1,3}(\.[0-9]{1,3}){3}$ ]] || ip=""
  printf '%s' "$ip"
}

detect_private_ip() {
  local ip=""
  ip="$(ip route get 1.1.1.1 2>/dev/null | awk '{for(i=1;i<=NF;i++) if($i=="src"){print $(i+1); exit}}')"
  if [[ -z "$ip" ]]; then
    ip="$(hostname -I 2>/dev/null | awk '{print $1}')"
  fi
  printf '%s' "${ip:-127.0.0.1}"
}

server_name() {
  if [[ -n "$DOMAIN" ]]; then
    printf '%s' "$DOMAIN"
  else
    printf '_'
  fi
}

access_url() {
  local host="${DOMAIN:-${PUBLIC_IP:-$(detect_private_ip)}}"
  [[ -n "$host" ]] || host="127.0.0.1"
  printf 'https://%s/' "$host"
}

backend_health_url() {
  # actuator 被 Shiro 拦截（返回登录过期 JSON），这里用根路径做“HTTP 可响应”探针。
  printf 'http://127.0.0.1:%s/' "$BACKEND_PORT"
}

backend_http_code() {
  curl -s -o /dev/null -w '%{http_code}' --max-time 2 "$(backend_health_url)" 2>/dev/null || true
}

backend_probe_url() {
  # 登录入口 GET 在 Tomcat/Shiro 链路就绪后会返回 200/401/404/405；
  # 用它做 readiness，比根路径 404 更接近“业务链路可用”。
  printf 'http://127.0.0.1:%s/auth/token' "$BACKEND_PORT"
}

backend_probe_code() {
  curl -s -o /dev/null -w '%{http_code}' --max-time 2 "$(backend_probe_url)" 2>/dev/null || true
}

reload_nginx() {
  if systemctl is-active --quiet nginx; then
    systemctl reload nginx
  else
    systemctl restart nginx
  fi
}

wait_http() { # url timeout_sec
  local url="$1" timeout="${2:-180}" i=0
  while (( i < timeout )); do
    if curl -fsS -o /dev/null --max-time 2 "$url" 2>/dev/null; then
      return 0
    fi
    sleep 2
    i=$((i + 2))
  done
  return 1
}

wait_backend() { # timeout_sec
  local timeout="${1:-180}" i=0 code=""
  while (( i < timeout )); do
    code="$(backend_probe_code)"
    if [[ "$code" =~ ^[0-9]+$ ]] && (( code < 500 )); then
      return 0
    fi
    sleep 2
    i=$((i + 2))
  done
  return 1
}

mysql_root() {
  mysql --protocol=socket -uroot "$@"
}

mysql_app() {
  MYSQL_PWD="$DB_PASSWORD" mysql --protocol=TCP -h"$DB_HOST" -P"$DB_PORT" -u"$DB_USER" "$@"
}

mysqldump_app() {
  MYSQL_PWD="$DB_PASSWORD" mysqldump --protocol=TCP -h"$DB_HOST" -P"$DB_PORT" -u"$DB_USER" "$@"
}

validate_db_name() {
  [[ "$DB_NAME" =~ ^[A-Za-z0-9_]+$ ]] || die "DB_NAME 只允许字母/数字/下划线: $DB_NAME"
}

current_version() {
  [[ -f "$CURRENT_LINK/VERSION" ]] || { printf 'unknown'; return 0; }
  sed -n 's/^version=//p' "$CURRENT_LINK/VERSION" | head -1
}

current_health() {
  local code
  code="$(backend_probe_code)"
  [[ "$code" =~ ^[0-9]+$ ]] && (( code < 500 ))
}

backup_latest() {
  find "$BACKUP_DIR" -maxdepth 1 -name '*.sql.gz' -type f -printf '%T@ %p\n' 2>/dev/null \
    | sort -nr | head -1 | cut -d' ' -f2-
}

service_active() { # unit
  systemctl is-active --quiet "$1"
}

print_urls() {
  local url; url="$(access_url)"
  printf '  访问地址   %s\n' "$url"
  printf '  本机健康   %s\n' "$(backend_health_url)"
  if [[ -n "$DOMAIN" ]]; then
    printf '  域名       %s\n' "$DOMAIN"
  fi
  if [[ -n "$PUBLIC_IP" ]]; then
    printf '  公网 IP    %s\n' "$PUBLIC_IP"
  fi
}
