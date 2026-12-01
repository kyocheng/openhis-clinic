#!/usr/bin/env bash
#
# OpenHIS 云诊所 · 初始化单元测试数据库 md_yzs_test
#
# 测试使用独立的 md_yzs_test（deploy.sql 生产基线），测试方法在事务内执行并回滚，
# 不会污染 md_yzs。
#
# 用法：
#   ./deploy/test-db.sh            # 重建测试库并授权
#   ./deploy/test-db.sh --keep     # 仅确保存在，不重建
#
set -euo pipefail

DEPLOY_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$DEPLOY_DIR/.." && pwd)"
SQL_DIR="$ROOT_DIR/Code/medical2.0/back/mysql/deploy.sql"
DB_NAME="${TEST_DB_NAME:-md_yzs_test}"
DB_USER="${DB_USER:-clinic}"
DB_PASSWORD="${DB_PASSWORD:-clinic123456}"

KEEP=0
[[ "${1:-}" == "--keep" ]] && KEEP=1

info() { printf '[test-db] %s\n' "$*"; }

info "MySQL: 127.0.0.1  库: $DB_NAME"
if (( KEEP )); then
  mysql -h 127.0.0.1 -uroot -e "CREATE DATABASE IF NOT EXISTS $DB_NAME DEFAULT CHARACTER SET utf8mb4;"
else
  info "重建（会清空旧测试数据）"
  mysql -h 127.0.0.1 -uroot -e "DROP DATABASE IF EXISTS $DB_NAME; CREATE DATABASE $DB_NAME DEFAULT CHARACTER SET utf8mb4;"
  grep -v -E '^(CREATE DATABASE|USE )' "$SQL_DIR" \
    | mysql -h 127.0.0.1 -uroot --default-character-set=utf8mb4 "$DB_NAME"
fi

# 应用结构迁移（deploy.sql 基线可能落后于代码）
MIG_DIR="$ROOT_DIR/Code/medical2.0/back/mysql/migrations"
if [[ -d "$MIG_DIR" ]]; then
  for f in "$MIG_DIR"/*.sql; do
    [[ -f "$f" ]] || continue
    info "迁移: $(basename "$f")"
    mysql -h 127.0.0.1 -uroot --default-character-set=utf8mb4 "$DB_NAME" < "$f"
  done
fi

mysql -h 127.0.0.1 -uroot -e "GRANT ALL PRIVILEGES ON $DB_NAME.* TO '$DB_USER'@'127.0.0.1'; FLUSH PRIVILEGES;"

info "完成：$(mysql -h 127.0.0.1 -uroot -N -e "select count(*) from information_schema.tables where table_schema='$DB_NAME'") 张表，$(mysql -h 127.0.0.1 -uroot -N -e "select count(*) from $DB_NAME.sys_user") 个用户"
info "运行测试：cd Code/medical2.0/back && mvn -B -ntp test"
