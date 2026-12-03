#!/usr/bin/env bash
#
# 把脉云诊所 · 腾讯云轻量（Ubuntu 22.04/24.04）一键安装
#
# 用法：
#   sudo ./deploy/install.sh --domain clinic.example.com
#   sudo ./deploy/install.sh --public-ip 1.2.3.4
#   sudo ./deploy/install.sh --domain clinic.example.com --demo
#   sudo ./deploy/install.sh --domain clinic.example.com --reset-db
#   sudo ./deploy/install.sh --reconfigure
#
# 说明：
#   - 在发布包解压目录内执行；脚本会把 app/web/sql 部署到 /opt/openhis-clinic。
#   - 配置写入 /etc/openhis-clinic/deploy.env（600 root），密钥自动生成。
#   - 数据库默认只跑迁移；--reset-db 才会覆盖导入 deploy.sql。
#   - 首次安装用自签名证书；拿到正式证书后用 --reconfigure 切换。
#
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$(readlink -f "${BASH_SOURCE[0]}")")" && pwd)"
RELEASE_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
# shellcheck source=common.sh
source "$SCRIPT_DIR/common.sh"

ARG_DOMAIN=""
ARG_PUBLIC_IP=""
DO_RESET=0
DEMO=0
RECONFIGURE=0
SKIP_SWAP=0

usage() {
  cat <<'EOF'
用法: sudo ./deploy/install.sh [选项]

  --domain <域名>       对外域名（写入 nginx server_name，自签名 SAN）
  --public-ip <IP>      公网 IP（无域名时使用；也会尝试腾讯云元数据自动获取）
  --demo                导入 init.sql 演示数据（默认只导入 deploy.sql 生产基线）
  --reset-db            覆盖导入（会先备份现有库）；不传则只跑迁移
  --reconfigure         只重渲染 nginx/证书/env 并重启后端，不动数据库
  --skip-swap           不创建 swap（不建议）
  -h, --help            显示帮助

示例:
  sudo ./deploy/install.sh --domain clinic.example.com
  sudo ./deploy/install.sh --domain clinic.example.com --demo
EOF
}

require_root
load_env

while (($#)); do
  case "$1" in
    --domain)       ARG_DOMAIN="${2:-}"; shift 2 ;;
    --public-ip)    ARG_PUBLIC_IP="${2:-}"; shift 2 ;;
    --demo)         DEMO=1; shift ;;
    --reset-db)     DO_RESET=1; shift ;;
    --reconfigure)  RECONFIGURE=1; shift ;;
    --skip-swap)    SKIP_SWAP=1; shift ;;
    -h|--help)      usage; exit 0 ;;
    *)              die "未知参数: $1（--help 查看用法）" ;;
  esac
done

[[ -n "$ARG_DOMAIN" ]] && DOMAIN="$ARG_DOMAIN"
[[ -n "$ARG_PUBLIC_IP" ]] && PUBLIC_IP="$ARG_PUBLIC_IP"
if [[ -z "$PUBLIC_IP" ]]; then
  PUBLIC_IP="$(detect_public_ip || true)"
fi
if [[ -z "$DOMAIN" && -z "$PUBLIC_IP" ]]; then
  die "请提供 --domain 或 --public-ip（自签名证书/访问地址需要）"
fi
if [[ -n "$DOMAIN" && ! "$DOMAIN" =~ ^[A-Za-z0-9.-]+$ ]]; then
  die "域名格式不正确: $DOMAIN"
fi

ensure_dirs

preflight() {
  info "系统预检"
  [[ -f /etc/os-release ]] || die "无法识别系统（需要 Ubuntu 22.04/24.04）"
  # shellcheck disable=SC1091
  source /etc/os-release
  [[ "${ID:-}" == "ubuntu" ]] || die "当前系统 ${ID:-unknown} 不受支持；请使用 Ubuntu 22.04/24.04"
  case "${VERSION_ID:-}" in
    22.04) info "Ubuntu 22.04 LTS" ;;
    24.04) info "Ubuntu 24.04 LTS" ;;
    *)     warn "未在 Ubuntu ${VERSION_ID:-unknown} 上验证，继续但请自行确认软件包" ;;
  esac

  local arch; arch="$(uname -m)"
  case "$arch" in
    x86_64|aarch64) info "架构 $arch" ;;
    *) die "不支持的架构: $arch（需要 x86_64/aarch64）" ;;
  esac

  local mem_mb avail_mb
  mem_mb="$(awk '/MemTotal/{print int($2/1024)}' /proc/meminfo)"
  avail_mb="$(df -Pm / | awk 'NR==2{print $4}')"
  info "内存 ${mem_mb} MB，根分区可用 ${avail_mb} MB"
  (( mem_mb >= 1800 )) || die "内存不足：需要 2 GB（当前 ${mem_mb} MB）。1C1G 不支持，请升级到 2C2G"
  (( avail_mb >= 10240 )) || die "磁盘不足：根分区至少 10 GB（当前 ${avail_mb} MB）"

  if ! systemctl cat openhis-backend.service >/dev/null 2>&1; then
    local p
    for p in 80 443 7016; do
      if ss -lntH 2>/dev/null | awk '{print $4}' | grep -qE "[:.]$p$"; then
        die "端口 $p 已被占用，请先释放（ss -lntp | grep :$p）"
      fi
    done
  fi
}

install_packages() {
  info "安装运行时依赖（openjdk-8 / nginx / mysql-server）"
  export DEBIAN_FRONTEND=noninteractive
  export NEEDRESTART_MODE=a
  apt-get update -y
  apt-get install -y --no-install-recommends \
    openjdk-8-jre-headless nginx mysql-server openssl curl rsync logrotate \
    fontconfig ca-certificates

  local j
  j="$(ls -1d /usr/lib/jvm/java-8-openjdk-*/jre/bin/java 2>/dev/null | head -1 || true)"
  [[ -x "$j" ]] || j="$(command -v java || true)"
  [[ -x "$j" ]] || die "找不到 Java 运行时"
  update-alternatives --set java "$j" >/dev/null 2>&1 || true
  java -version 2>&1 | head -1 | grep -q '1\.8\.' \
    || die "当前 java 不是 1.8：$(java -version 2>&1 | head -1)"

  systemctl enable --now mysql nginx
}

ensure_swap() {
  (( SKIP_SWAP )) && { warn "按参数跳过 swap"; return 0; }
  if swapon --show --noheadings 2>/dev/null | grep -q .; then
    info "已有 swap，跳过"
    return 0
  fi
  info "创建 2 GB swap（2C2G 兜底）"
  if [[ ! -f /swapfile ]]; then
    fallocate -l 2G /swapfile 2>/dev/null || dd if=/dev/zero of=/swapfile bs=1M count=2048 status=none
    chmod 600 /swapfile
    mkswap /swapfile >/dev/null
  fi
  if ! swapon /swapfile 2>/dev/null; then
    warn "swap 启用失败（宿主机可能禁止 swap），继续安装；内存不足时请升级到 2C4G"
    return 0
  fi
  grep -q '^/swapfile' /etc/fstab || echo '/swapfile none swap sw 0 0' >>/etc/fstab
}

configure_sysctl() {
  info "写入低内存 sysctl 与时区"
  cat >/etc/sysctl.d/99-openhis.conf <<'EOF'
vm.swappiness=10
vm.vfs_cache_pressure=50
EOF
  sysctl --system >/dev/null 2>&1 || true
  if timedatectl set-timezone "$TZ" 2>/dev/null; then
    :
  else
    ln -sf "/usr/share/zoneinfo/$TZ" /etc/localtime 2>/dev/null || true
  fi
}

ensure_user() {
  if ! id openhis >/dev/null 2>&1; then
    info "创建 openhis 系统用户"
    useradd --system --home-dir "$STATE_DIR" --shell /usr/sbin/nologin openhis
  fi
  ensure_dirs
  chown -R openhis:openhis "$STATE_DIR"
  chown root:openhis "$APP_ROOT" "$RELEASES_DIR" 2>/dev/null || true
  chmod 755 "$APP_ROOT" "$RELEASES_DIR"
  chmod 750 "$STATE_DIR" "$LOG_DIR" "$DUMP_DIR"
  chmod 700 "$CONF_DIR" "$SSL_DIR" "$BACKUP_DIR"
}

install_mysql_config() {
  info "写入 MySQL 低内存配置"
  install -m 644 "$SCRIPT_DIR/mysql/zz-openhis-lowmem.cnf" \
    /etc/mysql/mysql.conf.d/zz-openhis-lowmem.cnf
  systemctl restart mysql
  local i=0
  until mysqladmin --protocol=socket -uroot ping >/dev/null 2>&1; do
    sleep 1; i=$((i + 1)); (( i < 60 )) || die "MySQL 启动超时"
  done
  info "MySQL 已就绪（127.0.0.1:3306）"
}

generate_secrets() {
  if [[ -f "$ENV_FILE" ]]; then
    [[ -n "$DB_PASSWORD" ]] || die "$ENV_FILE 已存在但 DB_PASSWORD 为空；请修复或删除后重装"
    [[ -n "$JWT_SECRET" ]] || die "$ENV_FILE 已存在但 JWT_SECRET 为空；请修复或删除后重装"
  else
    DB_PASSWORD="${DB_PASSWORD:-$(openssl rand -hex 16)}"
    JWT_SECRET="${JWT_SECRET:-$(openssl rand -base64 32 | tr -d '\n')}"
  fi
  if [[ -n "$SSL_CERT" || -n "$SSL_KEY" ]]; then
    if [[ ! -f "${SSL_CERT:-/nonexistent}" || ! -f "${SSL_KEY:-/nonexistent}" ]]; then
      warn "SSL_CERT/SSL_KEY 未同时存在，回退自签名证书"
      SSL_CERT=""
      SSL_KEY=""
    fi
  fi
  DB_URL="jdbc:mysql://${DB_HOST}:${DB_PORT}/${DB_NAME}?useUnicode=true&characterEncoding=UTF-8&serverTimezone=GMT%2B8&useSSL=false&allowPublicKeyRetrieval=true"
  local v
  for v in DB_PASSWORD JWT_SECRET DOMAIN PUBLIC_IP SSL_CERT SSL_KEY JAVA_OPTS EXTRA_ARGS; do
    [[ "${!v}" != *"'"* ]] || die "$v 不能包含单引号"
  done
}

backup_existing_db() {
  local ts out
  ts="$(date +%Y%m%d-%H%M%S)"
  out="$BACKUP_DIR/pre-reset-md_yzs-$ts.sql.gz"
  info "备份现有数据库到 $out"
  mysqldump_app --single-transaction --no-tablespaces --default-character-set=utf8mb4 "$DB_NAME" \
    | gzip -1 >"$out"
  chmod 600 "$out"
}

import_sql() {
  local src stage start_line
  if (( DEMO )); then
    src="$RELEASE_DIR/sql/init.sql"
    [[ -f "$src" ]] || die "发布包缺少 sql/init.sql（--demo 需要）"
    start_line="$(grep -n 'Current Database' "$src" | tail -1 | cut -d: -f1)"
    [[ "$start_line" =~ ^[0-9]+$ ]] || die "无法定位 init.sql 业务表段"
    stage="$(mktemp)"
    { sed -n '1,18p' "$src"; sed -n "${start_line},\$p" "$src"; } >"$stage"
  else
    src="$RELEASE_DIR/sql/deploy.sql"
    [[ -f "$src" ]] || die "发布包缺少 sql/deploy.sql"
    stage="$(mktemp)"
    grep -v -E '^(CREATE DATABASE|USE )' "$src" >"$stage"
  fi
  grep -q 'CREATE TABLE `sys_user`' "$stage" \
    || { rm -f "$stage"; die "导入内容校验失败（缺少 sys_user 建表语句）"; }

  # Linux MySQL 默认 lower_case_table_names=0（大小写敏感）。
  # 历史 dump 中 worker_node 的 ALTER 语句是小写，而建表/代码使用 WORKER_NODE，
  # 在 Mac 上因文件系统/MySQL 不敏感能跑，Linux 上会报 "Table ... was not locked"。
  sed -i 's/`worker_node`/`WORKER_NODE`/g' "$stage"

  info "导入数据库 $DB_NAME（$(basename "$src")）"
  mysql_root --default-character-set=utf8mb4 "$DB_NAME" <"$stage"
  rm -f "$stage"
}

apply_migrations() {
  local f
  shopt -s nullglob
  for f in "$RELEASE_DIR"/sql/migrations/*.sql; do
    info "应用迁移 $(basename "$f")"
    mysql_root --default-character-set=utf8mb4 "$DB_NAME" <"$f"
  done
  shopt -u nullglob
}

ensure_db() {
  validate_db_name
  info "创建数据库 $DB_NAME 与账号 $DB_USER@127.0.0.1"
  mysql_root <<SQL
CREATE DATABASE IF NOT EXISTS \`$DB_NAME\` DEFAULT CHARACTER SET utf8mb4;
CREATE USER IF NOT EXISTS '$DB_USER'@'127.0.0.1' IDENTIFIED BY '$DB_PASSWORD';
ALTER USER '$DB_USER'@'127.0.0.1' IDENTIFIED BY '$DB_PASSWORD';
CREATE USER IF NOT EXISTS '$DB_USER'@'localhost' IDENTIFIED BY '$DB_PASSWORD';
ALTER USER '$DB_USER'@'localhost' IDENTIFIED BY '$DB_PASSWORD';
GRANT ALL PRIVILEGES ON \`$DB_NAME\`.* TO '$DB_USER'@'127.0.0.1';
GRANT ALL PRIVILEGES ON \`$DB_NAME\`.* TO '$DB_USER'@'localhost';
FLUSH PRIVILEGES;
SQL

  local tables
  tables="$(mysql_root -N -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$DB_NAME'")"
  if (( tables == 0 )); then
    import_sql
  elif (( DO_RESET )); then
    backup_existing_db
    import_sql
  else
    info "数据库已有 $tables 张表，跳过导入（只跑迁移；需要覆盖请加 --reset-db）"
  fi

  apply_migrations

  local users
  users="$(mysql_root -N -e "SELECT COUNT(*) FROM \`$DB_NAME\`.sys_user")"
  tables="$(mysql_root -N -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$DB_NAME'")"
  (( users > 0 )) || die "数据库校验失败：sys_user 为空"
  info "数据库就绪：$tables 张表，sys_user $users 条"
}

deploy_release() {
  [[ -f "$RELEASE_DIR/app/gserver.jar" ]] || die "发布包缺少 app/gserver.jar"
  [[ -f "$RELEASE_DIR/web/index.html" ]] || die "发布包缺少 web/index.html"

  local ver dest
  ver="$(sed -n 's/^version=//p' "$RELEASE_DIR/VERSION" 2>/dev/null | head -1 || true)"
  [[ -n "$ver" ]] || ver="$(date +%Y%m%d-%H%M%S)"
  ver="$(printf '%s' "$ver" | tr -c 'A-Za-z0-9._-' '_')"
  dest="$RELEASES_DIR/$ver"
  if [[ -e "$dest" ]]; then
    ver="${ver}-$(date +%s)"
    dest="$RELEASES_DIR/$ver"
  fi

  info "部署发布版本 $ver 到 $dest"
  mkdir -p "$dest"
  cp -a "$RELEASE_DIR/app" "$RELEASE_DIR/web" "$RELEASE_DIR/sql" "$RELEASE_DIR/deploy" "$dest/"
  if [[ -f "$RELEASE_DIR/VERSION" ]]; then
    cp -a "$RELEASE_DIR/VERSION" "$dest/VERSION"
  fi
  chown -R root:openhis "$dest"
  find "$dest" -type d -exec chmod 755 {} +
  find "$dest" -type f -exec chmod 644 {} +
  find "$dest/deploy" -type f -name '*.sh' -exec chmod 755 {} +

  ln -sfnT "$dest" "$CURRENT_LINK"
  info "current -> $dest"

  # 稳定控制脚本与模板（升级后仍可用，openhis-install 从 bin 也能找到模板）
  local s d
  for s in "$SCRIPT_DIR"/*.sh; do
    install -m 755 "$s" "$BIN_DIR/$(basename "$s")"
  done
  for d in nginx systemd mysql logrotate; do
    rm -rf "${BIN_DIR:?}/$d"
    cp -a "$SCRIPT_DIR/$d" "$BIN_DIR/$d"
  done
  for s in deploy.env.example README.md; do
    [[ -f "$SCRIPT_DIR/$s" ]] && install -m 644 "$SCRIPT_DIR/$s" "$BIN_DIR/$s"
  done
  for s in install start stop status update backup restore; do
    ln -sfn "$BIN_DIR/$s.sh" "/usr/local/bin/openhis-$s"
  done
}

write_env() {
  info "写入配置 $ENV_FILE"
  umask 077
  cat >"$ENV_FILE" <<EOF
# 把脉云诊所 · 腾讯云轻量部署配置（自动生成，勿提交）
BACKEND_PORT='$BACKEND_PORT'
DB_HOST='$DB_HOST'
DB_PORT='$DB_PORT'
DB_NAME='$DB_NAME'
DB_USER='$DB_USER'
DB_PASSWORD='$DB_PASSWORD'
DB_URL='$DB_URL'
JWT_SECRET='$JWT_SECRET'
DOMAIN='$DOMAIN'
PUBLIC_IP='$PUBLIC_IP'
SSL_CERT='$SSL_CERT'
SSL_KEY='$SSL_KEY'
ENABLE_HSTS='$ENABLE_HSTS'
BACKUP_RETAIN_DAYS='$BACKUP_RETAIN_DAYS'
TZ='$TZ'
JAVA_OPTS='$JAVA_OPTS'
EXTRA_ARGS='$EXTRA_ARGS'
EOF
  chmod 600 "$ENV_FILE"
  chown root:root "$ENV_FILE"
  umask 022
}

install_systemd() {
  info "安装 systemd 服务"
  install -m 644 "$SCRIPT_DIR/systemd/openhis-backend.service" "$SYSTEMD_DIR/openhis-backend.service"
  install -m 644 "$SCRIPT_DIR/systemd/openhis-backup.service" "$SYSTEMD_DIR/openhis-backup.service"
  install -m 644 "$SCRIPT_DIR/systemd/openhis-backup.timer" "$SYSTEMD_DIR/openhis-backup.timer"
  systemctl daemon-reload
}

install_logrotate() {
  install -m 644 "$SCRIPT_DIR/logrotate/openhis-clinic" /etc/logrotate.d/openhis-clinic
}

ensure_cert() {
  # 正式证书优先
  if [[ -n "$SSL_CERT" && -n "$SSL_KEY" && -f "$SSL_CERT" && -f "$SSL_KEY" ]]; then
    CERT_PATH="$SSL_CERT"
    KEY_PATH="$SSL_KEY"
    info "使用正式证书: $CERT_PATH"
    return 0
  fi
  if [[ -n "$SSL_CERT" || -n "$SSL_KEY" ]]; then
    warn "SSL_CERT/SSL_KEY 未同时提供或文件不存在，回退自签名证书"
  fi

  CERT_PATH="$SSL_DIR/server.crt"
  KEY_PATH="$SSL_DIR/server.key"

  if [[ -f "$CERT_PATH" && -f "$KEY_PATH" ]] \
      && openssl x509 -checkend 86400 -noout -in "$CERT_PATH" >/dev/null 2>&1 \
      && { [[ -z "$DOMAIN" ]] || openssl x509 -in "$CERT_PATH" -noout -text 2>/dev/null | grep -q "DNS:$DOMAIN"; } \
      && { [[ -z "$PUBLIC_IP" ]] || openssl x509 -in "$CERT_PATH" -noout -text 2>/dev/null | grep -q "IP Address:$PUBLIC_IP"; }; then
    info "复用自签名证书: $CERT_PATH"
    return 0
  fi

  local cn san
  cn="${DOMAIN:-${PUBLIC_IP:-127.0.0.1}}"
  san="IP:127.0.0.1,DNS:localhost"
  [[ -n "$PUBLIC_IP" ]] && san="$san,IP:$PUBLIC_IP"
  [[ -n "$DOMAIN" ]] && san="$san,DNS:$DOMAIN"
  info "生成自签名证书（CN=$cn）"
  openssl req -x509 -newkey rsa:2048 -sha256 -nodes -days 825 \
    -keyout "$KEY_PATH" -out "$CERT_PATH" \
    -subj "/CN=$cn" -addext "subjectAltName=$san" >/dev/null 2>&1 \
    || die "证书生成失败"
  chmod 600 "$KEY_PATH"
  chmod 644 "$CERT_PATH"
}

install_nginx() {
  ensure_cert
  info "渲染 nginx 站点 $NGINX_SITE"
  local hsts="" tmp
  if [[ "$ENABLE_HSTS" == "1" ]]; then
    hsts='add_header Strict-Transport-Security "max-age=31536000; includeSubDomains" always;'
  fi
  tmp="$(mktemp)"
  sed \
    -e "s|__SERVER_NAME__|$(server_name)|g" \
    -e "s|__ACME_WEBROOT__|$ACME_WEBROOT|g" \
    -e "s|__SSL_CERT__|$CERT_PATH|g" \
    -e "s|__SSL_KEY__|$KEY_PATH|g" \
    -e "s|__WEB_ROOT__|$CURRENT_LINK/web|g" \
    -e "s|__BACKEND_PORT__|$BACKEND_PORT|g" \
    -e "s|__HSTS_HEADER__|$hsts|g" \
    "$SCRIPT_DIR/nginx/openhis-clinic.conf.template" >"$tmp"

  local backup=""
  if [[ -f "$NGINX_SITE" ]]; then
    backup="$NGINX_SITE.bak.$(date +%s)"
    cp -a "$NGINX_SITE" "$backup"
  fi
  install -m 644 "$tmp" "$NGINX_SITE"
  rm -f "$tmp"
  ln -sfn "$NGINX_SITE" "/etc/nginx/sites-enabled/$NGINX_SITE_NAME"
  rm -f /etc/nginx/sites-enabled/default

  if ! nginx -t; then
    if [[ -n "$backup" ]]; then
      mv -f "$backup" "$NGINX_SITE"
      warn "新配置校验失败，已恢复旧配置"
    else
      rm -f "/etc/nginx/sites-enabled/$NGINX_SITE_NAME" "$NGINX_SITE"
    fi
    die "nginx 配置校验失败"
  fi
}

start_services() {
  info "启动服务"
  systemctl enable --now mysql nginx
  systemctl enable openhis-backend >/dev/null 2>&1 || true
  if ! systemctl restart openhis-backend; then
    journalctl -u openhis-backend -n 80 --no-pager || true
    die "后端启动失败"
  fi
  reload_nginx
  systemctl enable --now openhis-backup.timer >/dev/null 2>&1 || true

  if ! wait_backend 180; then
    journalctl -u openhis-backend -n 80 --no-pager || true
    tail -40 "$LOG_DIR/geeke-$(date +%F).log" 2>/dev/null || true
    die "后端健康检查超时"
  fi
  ok "后端已就绪"
}

smoke() {
  info "冒烟检查"
  local code
  code="$(curl -k -s -o /dev/null -w '%{http_code}' "https://127.0.0.1/" || true)"
  printf '  页面        %s\n' "$code"
  [[ "$code" == "200" ]] || die "HTTPS 首页返回 $code"

  local i
  for i in $(seq 1 15); do
    code="$(curl -k -s -o /dev/null -w '%{http_code}' -X POST "https://127.0.0.1/api/auth/token" \
      -d 'loginName=super&password=123456' || true)"
    [[ "$code" == "200" || "$code" == "401" || "$code" == "403" ]] && break
    sleep 2
  done
  printf '  登录接口    %s\n' "$code"
  if [[ "$code" == "401" || "$code" == "403" ]]; then
    warn "登录接口返回 $code（默认密码已修改，可忽略）"
  elif [[ "$code" != "200" ]]; then
    journalctl -u openhis-backend -n 60 --no-pager || true
    die "登录接口异常（$code），后端未就绪"
  fi

  local p
  for p in /static/h5/appointment/index.html /static/queue/board.html; do
    code="$(curl -k -s -o /dev/null -w '%{http_code}' "https://127.0.0.1$p" || true)"
    printf '  %-42s %s\n' "$p" "$code"
    [[ "$code" == "200" ]] || warn "$p 返回 $code"
  done
}

reconfigure() {
  [[ -f "$ENV_FILE" ]] || die "$ENV_FILE 不存在；请先完成首次安装"
  [[ -d "$CURRENT_LINK" ]] || die "$CURRENT_LINK 不存在；请先完成首次安装"
  info "重配置（不动数据库与发布版本）"
  generate_secrets
  write_env
  install_nginx
  reload_nginx
  systemctl restart openhis-backend
  wait_backend 180 || die "后端重启后健康检查超时"
  smoke
  ok "重配置完成"
  print_urls
  exit 0
}

summary() {
  echo
  ok "安装完成"
  print_urls
  echo
  printf '  初始账号   super / 123456（另有 system / 123456）\n'
  printf '  配置       %s\n' "$ENV_FILE"
  printf '  发布版本   %s\n' "$(current_version)"
  printf '  日志       %s  （journalctl -u openhis-backend）\n' "$LOG_DIR"
  echo
  warn "上线前务必：1) 修改 super/system 默认口令；2) 配置正式域名证书；3) 轻量防火墙只开 22/80/443"
  if [[ -z "$SSL_CERT" || ! -f "${SSL_CERT:-/nonexistent}" ]]; then
    warn "当前为自签名证书，浏览器/微信会提示不受信任；证书就绪后执行：sudo openhis-install --reconfigure"
  fi
  echo
}

main() {
  preflight
  install_packages
  ensure_swap
  configure_sysctl
  ensure_user
  generate_secrets
  install_mysql_config
  ensure_db
  deploy_release
  write_env
  install_systemd
  install_logrotate
  install_nginx
  start_services
  smoke
  summary
}

if (( RECONFIGURE )); then
  reconfigure
else
  main
fi
