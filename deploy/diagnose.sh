#!/usr/bin/env bash
#
# 把脉云诊所 · 后台日志诊断入口
#
# 用法：
#   ./deploy/diagnose.sh summary
#   ./deploy/diagnose.sh errors --since 30m
#   ./deploy/diagnose.sh trace <requestId/路径/关键字>
#   ./deploy/diagnose.sh slow
#   ./deploy/diagnose.sh health
#   ./deploy/diagnose.sh report
#
set -euo pipefail

DEPLOY_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$DEPLOY_DIR/.." && pwd)"

if command -v python3 >/dev/null 2>&1; then
  PYTHON=python3
elif command -v python >/dev/null 2>&1; then
  PYTHON=python
else
  echo "未找到 python3，请先安装 Python 3.8+" >&2
  exit 127
fi

exec "$PYTHON" "$DEPLOY_DIR/tools/log_diagnose.py" --root "$ROOT_DIR" "$@"
