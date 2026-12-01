#!/usr/bin/env bash
#
# OpenHIS 云诊所 · 本地一键启动
#
# 组件：
#   MySQL 8（本机 3306，库 md_yzs，账号 clinic/clinic123456）
#   后端 gserver（JDK8，127.0.0.1:7016，profile 由 deploy.env 决定，生产为 prod）
#   Redis（127.0.0.1:6379，requirepass；Spring Cache + 院版 HIS token 缓存）
#   前端 dist（Node16 静态服务器，127.0.0.1:7020，/api 反向代理到 7016）
#
# 用法：
#   deploy/start.sh            启动 / 重启全部服务
#   deploy/start.sh backend    只（重）启后端
#   deploy/start.sh frontend   只（重）启前端
#   deploy/status.sh           查看状态
#   deploy/stop.sh             停止全部
#
set -euo pipefail

DEPLOY_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "$DEPLOY_DIR/.." && pwd)"

# ---------- 可覆盖配置（也可写在 deploy/deploy.env） ----------
DB_URL_DEFAULT='jdbc:mysql://127.0.0.1:3306/md_yzs?useUnicode=true&characterEncoding=UTF-8&serverTimezone=GMT%2B8&useSSL=false&allowPublicKeyRetrieval=true'
DB_USER_DEFAULT='clinic'
DB_PASSWORD_DEFAULT='clinic123456'
JWT_SECRET_DEFAULT='47/hXD0shu1q9mJN55BTCs7I7fBXPY/psnWTA2A9/H4='
BACKEND_PORT_DEFAULT=7016
FRONTEND_PORT_DEFAULT=7020
PROFILE_DEFAULT=local
HEAP_DEFAULT='-Xms256m -Xmx1536m'

if [[ -f "$DEPLOY_DIR/deploy.env" ]]; then
  # shellcheck disable=SC1091
  source "$DEPLOY_DIR/deploy.env"
fi

DB_URL="${DB_URL:-$DB_URL_DEFAULT}"
DB_USER="${DB_USER:-$DB_USER_DEFAULT}"
DB_PASSWORD="${DB_PASSWORD:-$DB_PASSWORD_DEFAULT}"
JWT_SECRET="${JWT_SECRET:-$JWT_SECRET_DEFAULT}"
BACKEND_PORT="${BACKEND_PORT:-$BACKEND_PORT_DEFAULT}"
FRONTEND_PORT="${FRONTEND_PORT:-$FRONTEND_PORT_DEFAULT}"
PROFILE="${PROFILE:-$PROFILE_DEFAULT}"
JAVA_OPTS="${JAVA_OPTS:-$HEAP_DEFAULT}"
CACHE_TYPE="${CACHE_TYPE:-none}"
REDIS_PASSWORD="${REDIS_PASSWORD:-}"
EXTRA_ARGS="${EXTRA_ARGS:-}"

JAVA_HOME_LOCAL="$ROOT_DIR/.runtime/jdk8/Contents/Home"
NODE_BIN_DEFAULT="$ROOT_DIR/.runtime/node16/bin/node"
JAR="$ROOT_DIR/Code/medical2.0/back/target/gserver-1.0.0-SNAPSHOT.jar"
DIST="$ROOT_DIR/Code/medical2.0/client/dist"
LOG_DIR="$DEPLOY_DIR/logs"
RUN_DIR="$DEPLOY_DIR/run"
BACKEND_PID_FILE="$RUN_DIR/backend.pid"
FRONTEND_PID_FILE="$RUN_DIR/frontend.pid"

mkdir -p "$LOG_DIR" "$RUN_DIR"

red()   { printf '\033[31m%s\033[0m\n' "$*"; }
green() { printf '\033[32m%s\033[0m\n' "$*"; }
yellow(){ printf '\033[33m%s\033[0m\n' "$*"; }
info()  { printf '[deploy] %s\n' "$*"; }

need() {
  command -v "$1" >/dev/null 2>&1 || { red "缺少命令: $1"; exit 1; }
}
need curl
need lsof

port_pid() {
  lsof -nP -iTCP:"$1" -sTCP:LISTEN -t 2>/dev/null | head -1 || true
}

wait_port_free() { # port timeout_sec
  local port="$1" timeout="${2:-20}" i=0
  while (( i < timeout )); do
    [[ -z "$(port_pid "$port")" ]] && return 0
    sleep 0.5
    i=$((i + 1))
  done
  [[ -z "$(port_pid "$port")" ]]
}

stop_port_owner() { # port label
  local port="$1" label="$2" pid
  pid="$(port_pid "$port")"
  [[ -n "$pid" ]] || return 0
  yellow "端口 $port 已被 PID $pid 占用，先停止"
  kill "$pid" 2>/dev/null || true
  if ! wait_port_free "$port" 15; then
    kill -9 "$pid" 2>/dev/null || true
    if ! wait_port_free "$port" 10; then
      red "端口 $port 仍被 PID $(port_pid "$port") 占用，请手动处理"
      return 1
    fi
  fi
  return 0
}

wait_http() { # url timeout_sec label
  local url="$1" timeout="${2:-120}" label="${3:-service}" i=0
  until curl -fsS -o /dev/null --max-time 2 "$url" 2>/dev/null; do
    i=$((i + 2))
    if (( i >= timeout )); then red "$label 启动超时（${timeout}s）：$url"; return 1; fi
    sleep 2
  done
  green "$label 就绪: $url"
}

ensure_redis() {
  if REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli ping >/dev/null 2>&1; then
    info "Redis 已就绪 (127.0.0.1:6379)"
    return 0
  fi
  yellow "Redis 未运行，尝试启动 ..."
  if command -v brew >/dev/null 2>&1; then
    brew services restart redis >/dev/null 2>&1 || true
  fi
  for _ in $(seq 1 40); do
    if REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli ping >/dev/null 2>&1; then green "Redis 已启动"; return 0; fi
    sleep 0.5
  done
  # brew 服务不可用时直接后台启动
  if command -v redis-server >/dev/null 2>&1; then
    redis-server /opt/homebrew/etc/redis.conf --daemonize yes >/dev/null 2>&1 || redis-server --daemonize yes >/dev/null 2>&1 || true
    for _ in $(seq 1 40); do
      if REDISCLI_AUTH="$REDIS_PASSWORD" redis-cli ping >/dev/null 2>&1; then green "Redis 已启动（direct）"; return 0; fi
      sleep 0.5
    done
  fi
  red "Redis 启动失败：依赖 Redis 的功能（院版 HIS token 缓存）将不可用"
  return 1
}

check_mysql() {
  if mysqladmin --protocol=TCP -h127.0.0.1 -u"$DB_USER" -p"$DB_PASSWORD" ping >/dev/null 2>&1; then
    info "MySQL 已就绪 (127.0.0.1:3306)"
    return 0
  fi
  yellow "MySQL 未响应，尝试启动 brew 服务 mysql@8.4 ..."
  if command -v brew >/dev/null 2>&1; then
    brew services start mysql@8.4 >/dev/null 2>&1 || brew services start mysql >/dev/null 2>&1 || true
    for _ in $(seq 1 30); do
      if mysqladmin --protocol=TCP -h127.0.0.1 -u"$DB_USER" -p"$DB_PASSWORD" ping >/dev/null 2>&1; then
        green "MySQL 已启动"
        return 0
      fi
      sleep 1
    done
  fi
  red "MySQL 不可用：请确认 127.0.0.1:3306 与账号 $DB_USER 已创建（见 deploy/README.md）"
  return 1
}

kill_pid_file() { # pid_file label
  local f="$1" label="$2"
  [[ -f "$f" ]] || return 0
  local pid; pid="$(cat "$f" 2>/dev/null || true)"
  [[ -n "$pid" ]] || { rm -f "$f"; return 0; }
  if kill -0 "$pid" 2>/dev/null; then
    info "停止旧 $label (PID $pid)"
    kill "$pid" 2>/dev/null || true
    for _ in $(seq 1 20); do
      kill -0 "$pid" 2>/dev/null || break
      sleep 0.5
    done
    kill -0 "$pid" 2>/dev/null && kill -9 "$pid" 2>/dev/null || true
  fi
  rm -f "$f"
}

rotate_log() { # log_file
  local f="$1"
  [[ -f "$f" ]] || return 0
  local size
  size="$(wc -c <"$f" 2>/dev/null | tr -d ' ' || echo 0)"
  if (( ${size:-0} > 20971520 )); then # > 20MB
    mv -f "$f" "$f.1"
  fi
}

start_backend() {
  if [[ ! -f "$JAR" ]]; then
    red "后端 jar 不存在: $JAR"
    red "请先构建：cd Code/medical2.0/back && mvn clean package -DskipTests"
    exit 1
  fi
  stop_port_owner "$BACKEND_PORT" "后端" || exit 1

  info "启动后端 (profile=$PROFILE, port=$BACKEND_PORT, db=${DB_URL%%\?*})"
  rotate_log "$LOG_DIR/backend.log"
  (
    export JAVA_HOME="$JAVA_HOME_LOCAL"
    export PATH="$JAVA_HOME_LOCAL/bin:$PATH"
    export SPRING_REDIS_PASSWORD="$REDIS_PASSWORD"
    exec "$JAVA_HOME_LOCAL/bin/java" $JAVA_OPTS \
      -Dfile.encoding=UTF-8 -Duser.timezone=Asia/Shanghai \
      -jar "$JAR" \
      --spring.profiles.active="$PROFILE" \
      --server.port="$BACKEND_PORT" \
      --server.address=127.0.0.1 \
      --spring.datasource.url="$DB_URL" \
      --spring.datasource.username="$DB_USER" \
      --spring.datasource.password="$DB_PASSWORD" \
      --spring.cache.type="$CACHE_TYPE" \
      --jwtUtils.secret="$JWT_SECRET" \
      $EXTRA_ARGS
  ) >>"$LOG_DIR/backend.log" 2>&1 &
  echo $! >"$BACKEND_PID_FILE"
  info "后端 PID $(cat "$BACKEND_PID_FILE")，日志 $LOG_DIR/backend.log"
  wait_http "http://127.0.0.1:$BACKEND_PORT/actuator/health" 180 "后端" || {
    tail -40 "$LOG_DIR/backend.log" || true
    exit 1
  }
  # 防止“旧进程仍在监听、健康检查误判成功”
  local listen_pid; listen_pid="$(port_pid "$BACKEND_PORT")"
  if [[ "$listen_pid" != "$(cat "$BACKEND_PID_FILE")" ]]; then
    red "端口 $BACKEND_PORT 实际监听 PID=$listen_pid，与本次启动 PID=$(cat "$BACKEND_PID_FILE") 不一致"
    tail -40 "$LOG_DIR/backend.log" || true
    exit 1
  fi
}

start_frontend() {
  if [[ ! -f "$DIST/index.html" ]]; then
    red "前端产物不存在: $DIST/index.html"
    red "请先构建：cd Code/medical2.0/client && yarn build（需 Node16）"
    exit 1
  fi
  local node_bin="${NODE_BIN:-$NODE_BIN_DEFAULT}"
  [[ -x "$node_bin" ]] || node_bin="$(command -v node || true)"
  [[ -n "$node_bin" ]] || { red "找不到 Node，可设置 NODE_BIN"; exit 1; }

  stop_port_owner "$FRONTEND_PORT" "前端" || exit 1

  info "启动前端静态服务器 (port=$FRONTEND_PORT, api=http://127.0.0.1:$BACKEND_PORT)"
  rotate_log "$LOG_DIR/frontend.log"
  (
    export PORT="$FRONTEND_PORT"
    export API_TARGET="http://127.0.0.1:$BACKEND_PORT"
    export ROOT="$DIST"
    exec "$node_bin" "$DEPLOY_DIR/frontend-server.js"
  ) >>"$LOG_DIR/frontend.log" 2>&1 &
  echo $! >"$FRONTEND_PID_FILE"
  info "前端 PID $(cat "$FRONTEND_PID_FILE")，日志 $LOG_DIR/frontend.log"
  wait_http "http://127.0.0.1:$FRONTEND_PORT/healthz" 60 "前端" || {
    tail -20 "$LOG_DIR/frontend.log" || true
    exit 1
  }
  local listen_pid; listen_pid="$(port_pid "$FRONTEND_PORT")"
  if [[ "$listen_pid" != "$(cat "$FRONTEND_PID_FILE")" ]]; then
    red "端口 $FRONTEND_PORT 实际监听 PID=$listen_pid，与本次启动 PID=$(cat "$FRONTEND_PID_FILE") 不一致"
    tail -20 "$LOG_DIR/frontend.log" || true
    exit 1
  fi
}

smoke_test() {
  info "健康检查"
  local code
  code="$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1:$FRONTEND_PORT/" || true)"
  printf '  页面      http://127.0.0.1:%s/        -> %s\n' "$FRONTEND_PORT" "$code"
  code="$(curl -s -o /dev/null -w '%{http_code}' -X POST "http://127.0.0.1:$FRONTEND_PORT/api/auth/token" -d 'loginName=super&password=123456' || true)"
  printf '  登录接口  POST /api/auth/token          -> %s\n' "$code"
  local body
  body="$(curl -s -X POST "http://127.0.0.1:$FRONTEND_PORT/api/auth/token" -d 'loginName=super&password=123456' | head -c 120 || true)"
  printf '  返回      %s\n' "${body:-<空>}"
}

main() {
  local only="${1:-all}"
  case "$only" in
    all)
      check_mysql
      ensure_redis || true
      kill_pid_file "$BACKEND_PID_FILE" "后端"
      kill_pid_file "$FRONTEND_PID_FILE" "前端"
      start_backend
      start_frontend
      smoke_test
      printf '\n'
      green "部署完成：http://127.0.0.1:$FRONTEND_PORT/  账号 super / 123456"
      ;;
    backend)
      check_mysql
      ensure_redis || true
      start_backend
      ;;
    frontend)
      start_frontend
      ;;
    *)
      red "用法: deploy/start.sh [all|backend|frontend]"
      exit 1
      ;;
  esac
}

main "$@"
