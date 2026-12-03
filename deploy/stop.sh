#!/usr/bin/env bash
#
# OpenHIS 云诊所 · 停止本地服务（不停止 MySQL）
#
set -euo pipefail

DEPLOY_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
RUN_DIR="$DEPLOY_DIR/run"

stop_one() { # pid_file label
  local f="$1" label="$2"
  [[ -f "$f" ]] || { echo "[deploy] $label 未运行（无 pid 文件）"; return 0; }
  local pid; pid="$(cat "$f" 2>/dev/null || true)"
  if [[ -z "$pid" ]] || ! kill -0 "$pid" 2>/dev/null; then
    echo "[deploy] $label 未运行（清理过期 pid 文件）"
    rm -f "$f"
    return 0
  fi
  echo "[deploy] 停止 $label (PID $pid)"
  kill "$pid" 2>/dev/null || true
  for _ in $(seq 1 20); do
    kill -0 "$pid" 2>/dev/null || break
    sleep 0.5
  done
  if kill -0 "$pid" 2>/dev/null; then
    echo "[deploy] $label 未响应，强制结束"
    kill -9 "$pid" 2>/dev/null || true
  fi
  rm -f "$f"
  echo "[deploy] $label 已停止"
}

if [[ -x "$DEPLOY_DIR/nginx.sh" ]]; then
  "$DEPLOY_DIR/nginx.sh" stop || true
fi
stop_one "$RUN_DIR/frontend.pid" "旧前端"
stop_one "$RUN_DIR/backend.pid" "后端"
