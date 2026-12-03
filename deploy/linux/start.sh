#!/usr/bin/env bash
#
# 把脉云诊所 · 启动 Linux 服务（MySQL + 后端 + nginx）
#
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$(readlink -f "${BASH_SOURCE[0]}")")" && pwd)"
# shellcheck source=common.sh
source "$SCRIPT_DIR/common.sh"

require_root
load_env

info "启动 MySQL / nginx / openhis-backend"
systemctl enable --now mysql nginx >/dev/null 2>&1 || true
systemctl start mysql
systemctl start nginx

if ! systemctl start openhis-backend; then
  journalctl -u openhis-backend -n 80 --no-pager || true
  die "后端启动失败"
fi

if ! wait_backend 180; then
  journalctl -u openhis-backend -n 80 --no-pager || true
  die "后端健康检查超时"
fi

systemctl start openhis-backup.timer >/dev/null 2>&1 || true
ok "服务已启动"
print_urls
