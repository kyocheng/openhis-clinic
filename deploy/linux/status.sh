#!/usr/bin/env bash
#
# 把脉云诊所 · Linux 部署状态
#
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$(readlink -f "${BASH_SOURCE[0]}")")" && pwd)"
# shellcheck source=common.sh
source "$SCRIPT_DIR/common.sh"

require_root
load_env

echo "把脉云诊所 · 腾讯云轻量部署状态"
echo "  版本       $(current_version)"
echo "  配置       $ENV_FILE"
print_urls
echo

for unit in openhis-backend nginx mysql openhis-backup.timer; do
  if systemctl is-active --quiet "$unit"; then
    printf '  %-22s ✅ active\n' "$unit"
  else
    printf '  %-22s ❌ %s\n' "$unit" "$(systemctl is-active "$unit" 2>/dev/null || echo unknown)"
  fi
done

echo
backend_code="$(backend_http_code)"
if [[ -n "$backend_code" && "$backend_code" != "000" ]]; then
  echo "  后端 HTTP  ✅ $(backend_health_url)（$backend_code）"
else
  echo "  后端 HTTP  ❌ $(backend_health_url)"
fi

echo "  监听端口"
ss -lntp 2>/dev/null | awk 'NR==1 || /:(80|443|7016|3306)[[:space:]]/ {print "    "$0}'

echo
echo "  内存"
free -m | awk 'NR<=3 {print "    "$0}'
echo "  磁盘"
df -h / | awk 'NR<=2 {print "    "$0}'
if [[ -d /var/lib/mysql ]]; then
  printf '  MySQL 数据 %s\n' "$(du -sh /var/lib/mysql 2>/dev/null | awk '{print $1}')"
fi

echo
last_backup="$(backup_latest || true)"
if [[ -n "$last_backup" ]]; then
  printf '  最近备份   %s (%s)\n' "$last_backup" "$(du -h "$last_backup" 2>/dev/null | awk '{print $1}')"
else
  echo "  最近备份   （无）"
fi

if mysql_root -N -e "SELECT 1" >/dev/null 2>&1; then
  printf '  数据库     %s 张表 / sys_user %s 条\n' \
    "$(mysql_root -N -e "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$DB_NAME'")" \
    "$(mysql_root -N -e "SELECT COUNT(*) FROM \`$DB_NAME\`.sys_user" 2>/dev/null || echo '?')"
fi

oom="$(journalctl -k --no-pager 2>/dev/null | grep -Ei 'out of memory|killed process' | tail -3 || true)"
if [[ -n "$oom" ]]; then
  echo
  warn "检测到 OOM 记录："
  printf '%s\n' "$oom" | sed 's/^/    /'
fi

echo
echo "  常用命令"
echo "    sudo openhis-status          状态"
echo "    sudo openhis-start           启动"
echo "    sudo openhis-stop            停止（保留 MySQL）"
echo "    sudo openhis-backup          立即备份"
echo "    sudo openhis-update <包>     升级"
echo "    journalctl -u openhis-backend -f   后端日志"
