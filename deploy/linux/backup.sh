#!/usr/bin/env bash
#
# 把脉云诊所 · MySQL 备份
#
# 由 openhis-backup.timer 每天 02:30 调用，也可手动执行。
# 产物：/var/backups/openhis-clinic/md_yzs-<时间戳>.sql.gz，保留 N 天。
#
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$(readlink -f "${BASH_SOURCE[0]}")")" && pwd)"
# shellcheck source=common.sh
source "$SCRIPT_DIR/common.sh"

require_root
load_env

mkdir -p "$BACKUP_DIR"
chmod 700 "$BACKUP_DIR"

exec 9>/var/lock/openhis-backup.lock
if ! flock -n 9; then
  die "已有备份任务在运行"
fi

ts="$(date +%Y%m%d-%H%M%S)"
out="$BACKUP_DIR/${DB_NAME}-${ts}.sql.gz"
tmp="$out.tmp"

info "备份 $DB_NAME -> $out"
mysqldump_app --single-transaction --no-tablespaces --default-character-set=utf8mb4 "$DB_NAME" \
  | gzip -1 >"$tmp"
mv -f "$tmp" "$out"
chmod 600 "$out"

# 保留 N 天
find "$BACKUP_DIR" -maxdepth 1 -type f -name '*.sql.gz' -mtime "+${BACKUP_RETAIN_DAYS}" -delete

ok "备份完成：$(du -h "$out" | awk '{print $1}')"
