#!/usr/bin/env bash
#
# 把脉云诊所 · 数据库重置
#
# 两种模式：
#   默认（生产基线）  导入 mysql/deploy.sql：98 张业务表 + 少量基础数据（8 用户 / 6 机构），
#                    并清空 dump 之外的扩展表（默认清理旧数据）
#   --demo           导入 mysql/init.sql：97 张业务表 + 完整演示数据（172 用户 / 115 机构）
#
# 流程：备份 → 停服 → 导入 → 校验统计 → 重启
#
# 用法：
#   ./deploy/reset-db.sh --yes                # 生产基线（默认）
#   ./deploy/reset-db.sh --yes --demo         # 演示数据
#   ./deploy/reset-db.sh --yes --no-restart   # 只导入不重启
#   ./deploy/reset-db.sh --yes --keep-extras  # 不清空 dump 之外的扩展表
#
set -euo pipefail

DEPLOY_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$DEPLOY_DIR/.." && pwd)"
SQL_DIR="$ROOT_DIR/Code/medical2.0/back/mysql"
DUMP_PROD="$SQL_DIR/deploy.sql"
DUMP_DEMO="$SQL_DIR/init.sql"
BACKUP_DIR="$DEPLOY_DIR/backups"

DB_URL_DEFAULT='jdbc:mysql://127.0.0.1:3306/md_yzs?useUnicode=true&characterEncoding=UTF-8&serverTimezone=GMT%2B8&useSSL=false&allowPublicKeyRetrieval=true'
DB_USER_DEFAULT='clinic'
DB_PASSWORD_DEFAULT='clinic123456'

if [[ -f "$DEPLOY_DIR/deploy.env" ]]; then
  # shellcheck disable=SC1091
  source "$DEPLOY_DIR/deploy.env"
fi
DB_URL="${DB_URL:-$DB_URL_DEFAULT}"
DB_USER="${DB_USER:-$DB_USER_DEFAULT}"
DB_PASSWORD="${DB_PASSWORD:-$DB_PASSWORD_DEFAULT}"
DB_HOST="${DB_HOST:-127.0.0.1}"
DB_NAME="${DB_NAME:-$(sed -E 's#^[^/]+//[^/]+/([^?]+).*#\1#' <<<"$DB_URL")}"

CONFIRM=0
RESTART=1
MODE=prod
KEEP_EXTRAS=0
for arg in "$@"; do
  case "$arg" in
    --yes|-y) CONFIRM=1 ;;
    --no-restart) RESTART=0 ;;
    --demo) MODE=demo ;;
    --prod) MODE=prod ;;
    --keep-extras) KEEP_EXTRAS=1 ;;
    *) echo "未知参数: $arg"; exit 1 ;;
  esac
done

if (( ! CONFIRM )); then
  echo "用法: ./deploy/reset-db.sh --yes [--demo] [--no-restart] [--keep-extras]"
  echo "默认导入生产基线 deploy.sql 并清空扩展表数据；--demo 导入 init.sql 演示数据。"
  echo "该操作会覆盖数据库 $DB_NAME 的数据（会先自动备份）。"
  exit 1
fi

info() { printf '[reset-db] %s\n' "$*"; }
MYSQL=(mysql --protocol=TCP -h"$DB_HOST" -u"$DB_USER" -p"$DB_PASSWORD" --default-character-set=utf8mb4)

mysqladmin --protocol=TCP -h"$DB_HOST" -u"$DB_USER" -p"$DB_PASSWORD" ping >/dev/null 2>&1 || { echo "MySQL 不可用或账号错误（$DB_USER@$DB_HOST）"; exit 1; }

# --- 生成待导入 SQL（含分段/过滤，保证不导入 MySQL 系统表与建库语句） ---
STAGE_FILE="$(mktemp)"
trap 'rm -f "$STAGE_FILE"' EXIT

if [[ "$MODE" == "prod" ]]; then
  [[ -f "$DUMP_PROD" ]] || { echo "找不到 dump: $DUMP_PROD"; exit 1; }
  info "模式: 生产基线（deploy.sql）"
  grep -v -E '^(CREATE DATABASE|USE )' "$DUMP_PROD" >"$STAGE_FILE"
else
  [[ -f "$DUMP_DEMO" ]] || { echo "找不到 dump: $DUMP_DEMO"; exit 1; }
  info "模式: 演示数据（init.sql）"
  # init.sql 前 930 行是 MySQL 系统表，最后一个 Current Database 之后才是业务表
  START_LINE="$(grep -n 'Current Database' "$DUMP_DEMO" | tail -1 | cut -d: -f1)"
  [[ "$START_LINE" =~ ^[0-9]+$ ]] || { echo "无法定位 init.sql 业务表段"; exit 1; }
  { sed -n '1,18p' "$DUMP_DEMO"; sed -n "${START_LINE},\$p" "$DUMP_DEMO"; } >"$STAGE_FILE"
fi

# 校验 + 提取表清单
awk '/CREATE TABLE `sys_user`/ {found=1} END {exit(found?0:1)}' "$STAGE_FILE" || {
  echo "导入内容校验失败（缺少 sys_user 建表语句），已中止，未改动数据库"; exit 1; }
grep -oE "^CREATE TABLE (IF NOT EXISTS )?\`[^\`]+\`" "$STAGE_FILE" \
  | sed -E 's/.*`([^`]+)`/\1/' | sort -fu >"$STAGE_FILE.tables"
info "待导入表数量: $(wc -l <"$STAGE_FILE.tables" | tr -d ' ')"

# --- 备份 ---
mkdir -p "$BACKUP_DIR"
TS="$(date +%Y%m%d-%H%M%S)"
BACKUP="$BACKUP_DIR/${DB_NAME}-$TS.sql.gz"
info "备份 $DB_NAME -> $BACKUP"
mysqldump --protocol=TCP -h"$DB_HOST" -u"$DB_USER" -p"$DB_PASSWORD" \
  --single-transaction --no-tablespaces --default-character-set=utf8mb4 "$DB_NAME" | gzip >"$BACKUP"
ls -lh "$BACKUP" | awk '{print "        " $5, $9}'

# --- 停服 ---
if (( RESTART )); then
  info "停止服务"
  "$DEPLOY_DIR/stop.sh" >/dev/null 2>&1 || true
fi

# --- 导入 ---
info "导入中"
"${MYSQL[@]}" "$DB_NAME" <"$STAGE_FILE" 2>/tmp/reset-db-import.log || true
if [[ -s /tmp/reset-db-import.log ]]; then
  info "导入告警/错误（前 5 行）:"
  head -5 /tmp/reset-db-import.log
fi

# --- 应用结构迁移（deploy.sql 基线可能落后于代码） ---
MIG_DIR="$ROOT_DIR/Code/medical2.0/back/mysql/migrations"
if [[ -d "$MIG_DIR" ]]; then
  for f in "$MIG_DIR"/*.sql; do
    [[ -f "$f" ]] || continue
    info "迁移: $(basename "$f")"
    "${MYSQL[@]}" "$DB_NAME" < "$f"
  done
fi

# --- 清理 dump 之外的扩展表数据（生产模式默认） ---
if [[ "$MODE" == "prod" ]] && (( ! KEEP_EXTRAS )); then
  "${MYSQL[@]}" -N "$DB_NAME" -e "show tables" >"$STAGE_FILE.db"
  # 大小写不敏感地比对，避免把 WORKER_NODE/worker_node 误判为扩展表
  EXTRA_TABLES=""
  while IFS= read -r t; do
    [[ -n "$t" ]] || continue
    grep -qixF "$t" "$STAGE_FILE.tables" || EXTRA_TABLES+="$t"$'\n'
  done <"$STAGE_FILE.db"
  EXTRA_TABLES="$(printf '%s' "$EXTRA_TABLES" | sed '/^$/d')"
  if [[ -n "$EXTRA_TABLES" ]]; then
    info "清空扩展表: $(echo "$EXTRA_TABLES" | tr '\n' ' ')"
    {
      echo "SET FOREIGN_KEY_CHECKS=0;"
      while IFS= read -r t; do [[ -n "$t" ]] && echo "TRUNCATE TABLE \`$t\`;"; done <<<"$EXTRA_TABLES"
      echo "SET FOREIGN_KEY_CHECKS=1;"
    } | "${MYSQL[@]}" "$DB_NAME" 2>/dev/null || true
  fi
fi

# --- 统计 ---
info "导入完成，统计："
"${MYSQL[@]}" -N "$DB_NAME" -e "
select concat('  表数量      ', count(*)) from information_schema.tables where table_schema='$DB_NAME';
select concat('  用户        ', count(*)) from sys_user;
select concat('  机构/诊所   ', count(*)) from org_company;
select concat('  菜单        ', count(*)) from sys_router;
select concat('  患者        ', count(*)) from patient;
select concat('  挂号单      ', count(*)) from registration;" 2>/dev/null || true

# --- 重启 ---
if (( RESTART )); then
  info "启动服务"
  "$DEPLOY_DIR/start.sh"
fi

if [[ "$MODE" == "prod" ]]; then
  info "生产基线完成。账号: super/123456、system/123456（上线前请立即修改默认口令）"
else
  info "演示数据完成。平台账号: super/2026zs、system/2026zs；南美管理员: 15800000001/000001"
fi
