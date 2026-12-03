#!/usr/bin/env bash
#
# OpenHIS 云诊所 · 本地服务状态（后端 + nginx HTTPS + MySQL）
#
set -euo pipefail

DEPLOY_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
RUN_DIR="$DEPLOY_DIR/run"

# 默认值
BACKEND_PORT_DEFAULT=7016
DB_USER_DEFAULT=clinic
DB_PASSWORD_DEFAULT=clinic123456

if [[ -f "$DEPLOY_DIR/deploy.env" ]]; then
  # shellcheck disable=SC1091
  source "$DEPLOY_DIR/deploy.env"
fi

BACKEND_PORT="${BACKEND_PORT:-$BACKEND_PORT_DEFAULT}"
DB_USER="${DB_USER:-$DB_USER_DEFAULT}"
DB_PASSWORD="${DB_PASSWORD:-$DB_PASSWORD_DEFAULT}"

show() { # pid_file label port
  local f="$1" label="$2" port="$3" pid=""
  if [[ -f "$f" ]]; then
    pid="$(cat "$f" 2>/dev/null || true)"
  fi
  if [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null; then
    printf '  %-8s ✅ 运行中  PID %-7s 端口 %s\n' "$label" "$pid" "$port"
  else
    printf '  %-8s ❌ 未运行          端口 %s\n' "$label" "$port"
  fi
}

echo "OpenHIS 本地部署状态"
show "$RUN_DIR/backend.pid" "后端" "$BACKEND_PORT"

if [[ -x "$DEPLOY_DIR/nginx.sh" ]]; then
  "$DEPLOY_DIR/nginx.sh" status || true
else
  printf '  %-8s ❌ nginx.sh 不存在\n' "nginx"
fi

echo -n "  MySQL    "
if mysqladmin --protocol=TCP -h127.0.0.1 -u"$DB_USER" -p"$DB_PASSWORD" ping >/dev/null 2>&1; then
  echo "✅ 运行中  端口 3306 (库 md_yzs)"
else
  echo "❌ 未运行  端口 3306"
fi

printf '  HTTP :%s ' "$BACKEND_PORT"
curl -s -o /dev/null -w '%{http_code}\n' --max-time 2 "http://127.0.0.1:$BACKEND_PORT/actuator/health" 2>/dev/null || echo "-"

# 旧 Node 前端（已废弃）如果还在跑，提示清理
if [[ -f "$RUN_DIR/frontend.pid" ]]; then
  old_pid="$(cat "$RUN_DIR/frontend.pid" 2>/dev/null || true)"
  if [[ -n "$old_pid" ]] && kill -0 "$old_pid" 2>/dev/null; then
    printf '  旧前端   ⚠️ 仍在运行（PID %s，端口 7020）；执行 ./deploy/stop.sh 清理\n' "$old_pid"
  fi
fi
