#!/usr/bin/env bash
#
# 把脉云诊所 · 停止 Linux 服务（默认不动 MySQL）
#
# 用法：
#   sudo openhis-stop           停止后端 + nginx
#   sudo openhis-stop --all     连 MySQL 一起停
#
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$(readlink -f "${BASH_SOURCE[0]}")")" && pwd)"
# shellcheck source=common.sh
source "$SCRIPT_DIR/common.sh"

require_root
load_env

STOP_ALL=0
for arg in "$@"; do
  case "$arg" in
    --all) STOP_ALL=1 ;;
    *) die "未知参数: $arg（支持 --all）" ;;
  esac
done

info "停止 openhis-backend"
systemctl stop openhis-backend 2>/dev/null || true

info "停止 nginx"
systemctl stop nginx 2>/dev/null || true

if (( STOP_ALL )); then
  info "停止 MySQL"
  systemctl stop mysql 2>/dev/null || true
else
  info "MySQL 保持运行（需要一起停请加 --all）"
fi

ok "已停止"
