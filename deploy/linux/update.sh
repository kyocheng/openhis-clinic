#!/usr/bin/env bash
#
# 把脉云诊所 · 升级 / 回滚
#
# 用法：
#   sudo openhis-update /root/openhis-clinic-<ver>.tar.gz
#   sudo openhis-update --rollback                 # 回到上一个 release
#   sudo openhis-update --rollback <版本目录名>     # 回到指定 release
#
# 升级流程：校验 → 解压 → 备份数据库 → 跑迁移 → 切 current → 重启 → 冒烟
# 失败时自动切回原 release。数据库迁移不回滚（要求迁移向后兼容）。
#
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$(readlink -f "${BASH_SOURCE[0]}")")" && pwd)"
# shellcheck source=common.sh
source "$SCRIPT_DIR/common.sh"

require_root
load_env

exec 9>/var/lock/openhis-update.lock
if ! flock -n 9; then
  die "已有升级/回滚任务在运行"
fi

TARBALL=""
ROLLBACK=0
ROLLBACK_VER=""

while (($#)); do
  case "$1" in
    --rollback)
      ROLLBACK=1; shift
      if (($#)) && [[ "$1" != -* ]]; then ROLLBACK_VER="$1"; shift; fi
      ;;
    -h|--help) sed -n '2,18p' "$0"; exit 0 ;;
    -*) die "未知参数: $1" ;;
    *) TARBALL="$1"; shift ;;
  esac
done

smoke_after_restart() {
  if ! wait_backend 180; then
    journalctl -u openhis-backend -n 80 --no-pager || true
    return 1
  fi
  local code
  code="$(curl -k -s -o /dev/null -w '%{http_code}' "https://127.0.0.1/" || true)"
  [[ "$code" == "200" ]] || { warn "首页返回 $code"; return 1; }
  for _ in $(seq 1 15); do
    code="$(curl -k -s -o /dev/null -w '%{http_code}' -X POST "https://127.0.0.1/api/auth/token" \
      -d 'loginName=super&password=123456' || true)"
    [[ "$code" == "200" || "$code" == "401" || "$code" == "403" ]] && break
    sleep 2
  done
  if [[ "$code" == "401" || "$code" == "403" ]]; then
    warn "登录接口返回 $code（默认密码已修改，可忽略）"
  elif [[ "$code" != "200" ]]; then
    journalctl -u openhis-backend -n 60 --no-pager || true
    return 1
  fi
  return 0
}

switch_to() { # release_dir
  local dest="$1"
  ln -sfnT "$dest" "$CURRENT_LINK.tmp"
  mv -Tf "$CURRENT_LINK.tmp" "$CURRENT_LINK"
}

rollback() {
  local current target=""
  current="$(readlink -f "$CURRENT_LINK" 2>/dev/null || true)"
  [[ -n "$current" ]] || die "current 软链不存在"

  if [[ -n "$ROLLBACK_VER" ]]; then
    target="$RELEASES_DIR/$ROLLBACK_VER"
    [[ -d "$target" ]] || die "指定版本不存在: $target"
  else
    target="$(find "$RELEASES_DIR" -mindepth 1 -maxdepth 1 -type d -printf '%T@ %p\n' \
      | sort -nr | awk '{print $2}' | grep -v -F -x "$current" | head -1 || true)"
    [[ -n "$target" ]] || die "没有可回滚的旧版本"
  fi

  info "回滚到 $target"
  switch_to "$target"
  systemctl restart openhis-backend
  if ! smoke_after_restart; then
    die "回滚后冒烟失败，请检查 $target"
  fi
  ok "已回滚到 $(basename "$target")"
  warn "数据库迁移未回滚；若新版本迁移不向后兼容，请同时恢复升级前备份"
  exit 0
}

(( ROLLBACK )) && rollback
[[ -n "$TARBALL" ]] || die "用法: openhis-update <发布包.tar.gz> 或 --rollback"
[[ -f "$TARBALL" ]] || die "发布包不存在: $TARBALL"

# 校验 sha256（存在则校验）
if [[ -f "$TARBALL.sha256" ]]; then
  info "校验发布包 sha256"
  (cd "$(dirname "$TARBALL")" && sha256sum -c "$(basename "$TARBALL").sha256")
fi

TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
info "解压发布包"
tar -xzf "$TARBALL" -C "$TMP"

ROOT_IN_TMP=""
if [[ -f "$TMP/VERSION" && -f "$TMP/app/gserver.jar" ]]; then
  ROOT_IN_TMP="$TMP"
else
  ROOT_IN_TMP="$(find "$TMP" -maxdepth 3 -name VERSION -printf '%h\n' | head -1 || true)"
fi
[[ -n "$ROOT_IN_TMP" && -f "$ROOT_IN_TMP/app/gserver.jar" ]] \
  || die "发布包结构不正确（缺少 VERSION/app/gserver.jar）"

VER="$(sed -n 's/^version=//p' "$ROOT_IN_TMP/VERSION" | head -1)"
[[ -n "$VER" ]] || VER="$(date +%Y%m%d-%H%M%S)"
VER="$(printf '%s' "$VER" | tr -c 'A-Za-z0-9._-' '_')"
DEST="$RELEASES_DIR/$VER"
if [[ -e "$DEST" ]]; then
  VER="${VER}-$(date +%s)"
  DEST="$RELEASES_DIR/$VER"
fi

PREV="$(readlink -f "$CURRENT_LINK" 2>/dev/null || true)"
info "当前版本: ${PREV:-<none>}"
info "升级到:   $DEST"

# 备份
"$SCRIPT_DIR/backup.sh" || die "升级前备份失败，已中止"

# 落地新 release
mkdir -p "$DEST"
cp -a "$ROOT_IN_TMP/app" "$ROOT_IN_TMP/web" "$ROOT_IN_TMP/sql" "$ROOT_IN_TMP/deploy" "$DEST/"
cp -a "$ROOT_IN_TMP/VERSION" "$DEST/VERSION"
chown -R root:openhis "$DEST"
find "$DEST" -type d -exec chmod 755 {} +
find "$DEST" -type f -exec chmod 644 {} +
find "$DEST/deploy" -type f -name '*.sh' -exec chmod 755 {} +

# 迁移（旧版本仍在 current，失败则中止）
shopt -s nullglob
for f in "$DEST"/sql/migrations/*.sql; do
  info "应用迁移 $(basename "$f")"
  mysql_root --default-character-set=utf8mb4 "$DB_NAME" <"$f" || die "迁移失败: $(basename "$f")"
done
shopt -u nullglob

# 切换 + 重启
switch_to "$DEST"
install -m 755 "$DEST"/deploy/*.sh "$BIN_DIR/" 2>/dev/null || true
for d in nginx systemd mysql logrotate; do
  rm -rf "${BIN_DIR:?}/$d"
  cp -a "$DEST/deploy/$d" "$BIN_DIR/$d"
done
for f in deploy.env.example README.md; do
  [[ -f "$DEST/deploy/$f" ]] && install -m 644 "$DEST/deploy/$f" "$BIN_DIR/$f"
done

if ! systemctl restart openhis-backend; then
  warn "后端启动失败，回滚到上一版本"
  [[ -n "$PREV" ]] && switch_to "$PREV"
  systemctl restart openhis-backend || true
  die "升级失败，已回滚"
fi

if ! nginx -t >/dev/null 2>&1; then
  warn "nginx 配置校验失败，回滚到上一版本"
  [[ -n "$PREV" ]] && switch_to "$PREV"
  systemctl restart openhis-backend || true
  die "升级失败，已回滚"
fi
reload_nginx || true

if ! smoke_after_restart; then
  warn "升级后冒烟失败，回滚到上一版本"
  [[ -n "$PREV" ]] && switch_to "$PREV"
  systemctl restart openhis-backend || true
  die "升级失败，已回滚"
fi

# 清理旧版本，保留最近 2 个（不删 current）
current_real="$(readlink -f "$CURRENT_LINK")"
keep=0
while IFS= read -r d; do
  [[ "$d" == "$current_real" ]] && continue
  keep=$((keep + 1))
  if (( keep > 2 )); then
    info "清理旧版本 $(basename "$d")"
    rm -rf "$d"
  fi
done < <(find "$RELEASES_DIR" -mindepth 1 -maxdepth 1 -type d -printf '%T@ %p\n' | sort -nr | awk '{print $2}')

ok "升级完成：$(current_version)"
print_urls
