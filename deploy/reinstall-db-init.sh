#!/usr/bin/env bash
#
# 把脉云诊所 · 从 back/mysql/init.sql 重装数据库（南美初始化数据）
#
# 说明：
#   - 唯一数据源：<repo>/Code/medical2.0/back/mysql/init.sql（含南美初始化段与安装期 schema 补丁）。
#   - 这是“重装”，不是“升级”：会 DROP + 重建 md_yzs，再导入 back/mysql/init.sql。
#   - 不执行 Code/medical2.0/back/mysql/migrations/*，不对已有库做增量升级。
#   - 重装前自动备份；需要显式 --yes。
#
# 用法：
#   ./deploy/reinstall-db-init.sh --yes
#   ./deploy/reinstall-db-init.sh --yes --no-restart      # 只重建库，不动服务
#   DB_NAME=other_db ./deploy/reinstall-db-init.sh --yes --no-restart
#
set -euo pipefail

DEPLOY_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$DEPLOY_DIR/.." && pwd)"
DUMP="$ROOT_DIR/Code/medical2.0/back/mysql/init.sql"
BACKUP_DIR="$DEPLOY_DIR/backups"

DB_HOST="${DB_HOST:-127.0.0.1}"
DB_PORT="${DB_PORT:-3306}"
DB_USER="${DB_USER:-clinic}"
DB_PASSWORD="${DB_PASSWORD:-clinic123456}"
DB_NAME="${DB_NAME:-md_yzs}"
MYSQL_ROOT_USER="${MYSQL_ROOT_USER:-root}"

CONFIRM=0
RESTART=1
for arg in "$@"; do
  case "$arg" in
    --yes|-y) CONFIRM=1 ;;
    --no-restart) RESTART=0 ;;
    *) echo "未知参数: $arg"; echo "用法: $0 --yes [--no-restart]"; exit 1 ;;
  esac
done

if (( ! CONFIRM )); then
  cat <<EOF
用法: $0 --yes [--no-restart]

该脚本会：
  1. 备份 $DB_NAME 到 deploy/backups/；
  2. 停止本机后端/前端（除非 --no-restart）；
  3. DROP + 重建 $DB_NAME；
  4. 从 back/mysql/init.sql 导入业务段与南美初始化数据（不跑 migrations）；
  5. 授权 $DB_USER；
  6. 启动后端并运行 deploy/verify-nanmei-init.sql。

这是破坏性操作，必须显式 --yes。
EOF
  exit 1
fi

info() { printf '[reinstall] %s\n' "$*"; }
die()  { printf '[reinstall] ERROR: %s\n' "$*" >&2; exit 1; }

[[ -f "$DUMP" ]] || die "找不到 $DUMP"
[[ -x "$DEPLOY_DIR/start.sh" ]] || die "缺少 deploy/start.sh"
[[ -x "$DEPLOY_DIR/stop.sh" ]] || die "缺少 deploy/stop.sh"

command -v mysql >/dev/null 2>&1 || die "缺少 mysql 客户端"
command -v mysqldump >/dev/null 2>&1 || die "缺少 mysqldump"

# ---------- 1) 备份 ----------
mkdir -p "$BACKUP_DIR"
TS="$(date +%Y%m%d-%H%M%S)"
BACKUP="$BACKUP_DIR/${DB_NAME}-before-reinstall-$TS.sql.gz"
info "备份 $DB_NAME -> $BACKUP"
mysqldump --protocol=TCP -h"$DB_HOST" -P"$DB_PORT" -u"$DB_USER" -p"$DB_PASSWORD" \
  --single-transaction --no-tablespaces --default-character-set=utf8mb4 "$DB_NAME" \
  | gzip >"$BACKUP"
ls -lh "$BACKUP" | awk '{print "        " $5, $9}'

# ---------- 2) 停服务 ----------
if (( RESTART )); then
  info "停止本机服务"
  "$DEPLOY_DIR/stop.sh" >/dev/null 2>&1 || true
fi

# ---------- 3) 提取业务段 ----------
# back/mysql/init.sql 前 930 行是 MySQL 系统库；最后一个 Current Database 之后才是业务表。
START_LINE="$(grep -n 'Current Database' "$DUMP" | tail -1 | cut -d: -f1 || true)"
[[ "$START_LINE" =~ ^[0-9]+$ ]] || die "无法定位 back/mysql/init.sql 业务段"
STAGE="$(mktemp)"
trap 'rm -f "$STAGE"' EXIT
{
  sed -n '1,18p' "$DUMP"
  sed -n "${START_LINE},\$p" "$DUMP"
} | grep -v -E '^(CREATE DATABASE|USE )' >"$STAGE"

# 校验业务段与初始化段
awk '/CREATE TABLE `sys_user`/ {found=1} END {exit(found?0:1)}' "$STAGE" \
  || die "导入内容校验失败（缺少 sys_user 建表语句）"
grep -q '南美社区卫生服务中心 初始化 v1' "$STAGE" \
  || die "导入内容校验失败（缺少南美初始化段）"
grep -q "d8e9188a1a8888a54de9f7d6e62cdf5a" "$STAGE" \
  || die "导入内容校验失败（缺少 super 初始密码更新）"

info "业务段行数: $(wc -l <"$STAGE" | tr -d ' ')"

# ---------- 4) 重建并导入 ----------
info "重建数据库 $DB_NAME"
mysql --protocol=TCP -h"$DB_HOST" -P"$DB_PORT" -u"$MYSQL_ROOT_USER" \
  -e "DROP DATABASE IF EXISTS \`$DB_NAME\`; CREATE DATABASE \`$DB_NAME\` DEFAULT CHARACTER SET utf8mb4;"

info "导入 back/mysql/init.sql 业务段 + 南美初始化段（不执行 migrations）"
mysql --protocol=TCP -h"$DB_HOST" -P"$DB_PORT" -u"$MYSQL_ROOT_USER" \
  --default-character-set=utf8mb4 "$DB_NAME" <"$STAGE"

info "授权 $DB_USER@$DB_HOST"
mysql --protocol=TCP -h"$DB_HOST" -P"$DB_PORT" -u"$MYSQL_ROOT_USER" \
  -e "GRANT ALL PRIVILEGES ON \`$DB_NAME\`.* TO '$DB_USER'@'$DB_HOST'; FLUSH PRIVILEGES;" \
  2>/dev/null || true

# ---------- 5) 验证 ----------
info "运行验证脚本"
if [[ -f "$DEPLOY_DIR/verify-nanmei-init.sql" ]]; then
  mysql --protocol=TCP -h"$DB_HOST" -P"$DB_PORT" -u"$DB_USER" -p"$DB_PASSWORD" \
    --default-character-set=utf8mb4 "$DB_NAME" <"$DEPLOY_DIR/verify-nanmei-init.sql" || true
else
  info "缺少 verify-nanmei-init.sql，跳过验证"
fi

# ---------- 6) 启动后端 ----------
if (( RESTART )); then
  info "启动服务（后端 + nginx）"
  "$DEPLOY_DIR/start.sh"
fi

info "完成。南美账号：15800000001/000001，13900000001/000001，13900000003/000003 等"
info "平台账号：super/2026zs，system/2026zs"
info "备份：$BACKUP"
