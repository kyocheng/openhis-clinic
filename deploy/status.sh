#!/usr/bin/env bash
#
# OpenHIS 云诊所 · 本地服务状态
#
set -euo pipefail

DEPLOY_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
RUN_DIR="$DEPLOY_DIR/run"

DB_USER="${DB_USER:-clinic}"
DB_PASSWORD="${DB_PASSWORD:-clinic123456}"
REDIS_PASSWORD="${REDIS_PASSWORD:-}"
if [[ -f "$DEPLOY_DIR/deploy.env" ]]; then
  # shellcheck disable=SC1091
  source "$DEPLOY_DIR/deploy.env"
fi

show() { # pid_file label port
  local f="$1" label="$2" port="$3" pid=""
  [[ -f "$f" ]] && pid="$(cat "$f" 2>/dev/null || true)"
  if [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null; then
    printf '  %-8s ✅ 运行中  PID %-7s 端口 %s\n' "$label" "$pid" "$port"
  else
    printf '  %-8s ❌ 未运行          端口 %s\n' "$label" "$port"
  fi
}

echo "OpenHIS 本地部署状态"
show "$RUN_DIR/backend.pid"  "后端" 7016
show "$RUN_DIR/frontend.pid" "前端" 7020

echo -n "  Redis    "
if REDISCLI_AUTH="${REDIS_PASSWORD:-}" redis-cli ping >/dev/null 2>&1; then
  echo "✅ 运行中  端口 6379"
else
  echo "❌ 未运行  端口 6379"
fi

echo -n "  MySQL    "
if mysqladmin --protocol=TCP -h127.0.0.1 -u"$DB_USER" -p"$DB_PASSWORD" ping >/dev/null 2>&1; then
  echo "✅ 运行中  端口 3306 (库 md_yzs)"
else
  echo "❌ 未运行  端口 3306"
fi

for p in 7016 7020; do
  if [[ "$p" == "7016" ]]; then
    url="http://127.0.0.1:$p/actuator/health"
  else
    url="http://127.0.0.1:$p/"
  fi
  printf '  HTTP :%s ' "$p"
  curl -s -o /dev/null -w '%{http_code}\n' --max-time 2 "$url" 2>/dev/null || echo "-"
done
