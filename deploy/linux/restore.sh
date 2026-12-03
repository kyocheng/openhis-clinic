#!/usr/bin/env bash
#
# 把脉云诊所 · MySQL 恢复
#
# 用法：
#   sudo openhis-restore --yes /var/backups/openhis-clinic/md_yzs-20261203-023000.sql.gz
#   sudo openhis-restore --yes --db md_yzs_restore <备份文件>     # 演练，不动生产库
#   sudo openhis-restore --yes --force <备份文件>                 # 覆盖生产库
#
# 安全策略：
#   - 目标库非空时必须加 --force；
#   - 恢复生产库前自动停止后端并备份当前库；
#   - 恢复生产库后自动启动后端并做健康检查。
#
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$(readlink -f "${BASH_SOURCE[0]}")")" && pwd)"
# shellcheck source=common.sh
source "$SCRIPT_DIR/common.sh"

require_root
load_env

TARGET_DB="$DB_NAME"
CONFIRM=0
FORCE=0
FILE=""

while (($#)); do
  case "$1" in
    --yes|-y) CONFIRM=1; shift ;;
    --force)  FORCE=1; shift ;;
    --db)     TARGET_DB="${2:-}"; shift 2 ;;
    -h|--help)
      sed -n '2,20p' "$0"; exit 0 ;;
    -*) die "未知参数: $1" ;;
    *)  FILE="$1"; shift ;;
  esac
done

(( CONFIRM )) || die "恢复会覆盖数据，请加 --yes 确认"
[[ -n "$FILE" ]] || FILE="$(backup_latest || true)"
[[ -n "$FILE" && -f "$FILE" ]] || die "备份文件不存在：${FILE:-<未指定>}"
[[ "$TARGET_DB" =~ ^[A-Za-z0-9_]+$ ]] || die "目标库名不合法"

info "恢复 $FILE -> $TARGET_DB"

# 目标库不存在则创建
mysql_root -e "CREATE DATABASE IF NOT EXISTS \`$TARGET_DB\` DEFAULT CHARACTER SET utf8mb4;"

tables="$(mysql_root -N -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$TARGET_DB'")"
if (( tables > 0 )) && (( ! FORCE )); then
  die "目标库 $TARGET_DB 已有 $tables 张表；确认覆盖请加 --force（演练建议 --db md_yzs_restore）"
fi

if [[ "$TARGET_DB" == "$DB_NAME" ]]; then
  info "恢复生产库：停止后端并备份当前库"
  systemctl stop openhis-backend 2>/dev/null || true
  "$SCRIPT_DIR/backup.sh" || warn "恢复前备份失败（继续恢复）"
fi

info "导入中..."
gzip -dc "$FILE" | mysql_root --default-character-set=utf8mb4 "$TARGET_DB"

users="$(mysql_root -N -e "SELECT COUNT(*) FROM \`$TARGET_DB\`.sys_user")"
(( users > 0 )) || die "恢复后校验失败：sys_user 为空"

if [[ "$TARGET_DB" == "$DB_NAME" ]]; then
  systemctl start openhis-backend
  wait_backend 180 || die "恢复后后端健康检查超时"
  info "后端已恢复运行"
fi

ok "恢复完成：$TARGET_DB（sys_user $users 条）"
