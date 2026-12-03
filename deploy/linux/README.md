# 把脉云诊所 · 腾讯云轻量应用服务器部署（Ubuntu 22.04 / 2C2G）

本目录是第二条部署链路：**Mac 构建、Linux 运行**。现有 Mac 本机部署（[../README.md](../README.md)）保持不变。

```
Mac（构建机）                         腾讯云轻量（2C2G / Ubuntu 22.04）
  package-release.sh  ── scp ──▶  tar.gz
                                     │
                                     ├── /opt/openhis-clinic/{releases,current,bin}
                                     ├── /etc/openhis-clinic/{deploy.env,ssl}
                                     ├── MySQL 8.0（127.0.0.1:3306）
                                     ├── openhis-backend（systemd，127.0.0.1:7016）
                                     └── nginx（80/443，静态 web + /api 反代）
```

## 1. 与 Mac 模式对比

| 项 | Mac 本机模式 | 腾讯云轻量模式 |
| --- | --- | --- |
| 入口 | `./deploy/start.sh` | `sudo openhis-start` |
| 运行时 | Homebrew MySQL、`.runtime/jdk8`、Homebrew nginx | apt `mysql-server`、`openjdk-8-jre-headless`、`nginx` |
| 进程管理 | `deploy/run/*.pid` | systemd |
| 构建 | `deploy/build-*.sh` | Mac 上 `deploy/package-release.sh --build` |
| HTTPS | 自签名/正式证书 | 自签名起步，证书就绪后 `openhis-install --reconfigure` |
| 适用 | 诊所内网一体机 | 公网/多终端/扫码登记/大屏叫号 |

## 2. 前置条件

- 腾讯云轻量应用服务器：**2 核 2G 起**（1C1G 不支持；2C4G 可调大参数）。
- 系统镜像：**Ubuntu 22.04 LTS**（24.04 也可，脚本会提示未验证）。
- 系统盘 ≥ 40 GB，根分区可用 ≥ 10 GB。
- 公网 IPv4；轻量防火墙放行 **22 / 80 / 443**，不要放行 3306 / 7016。
- 域名已解析到公网 IP；中国大陆地域需完成 **ICP 备案**，否则 80/443 可能被拦截。
- 证书可稍后申请：先用自签名验证，再切腾讯云免费证书或 certbot。

## 3. 在 Mac 上构建发布包

```bash
cd /Users/kyo/code/openhis-clinic

# 需要 .runtime/jdk8、.runtime/maven、.runtime/node12
./deploy/package-release.sh --build

# 或使用现有 jar/dist，只打包
./deploy/package-release.sh
```

产物：

```
deploy/dist/openhis-clinic-<sha7>-<时间戳>.tar.gz
deploy/dist/openhis-clinic-<sha7>-<时间戳>.tar.gz.sha256
```

包内包含：`app/gserver.jar`、`web/`（已剔除 `*.map`）、`sql/deploy.sql`、`sql/init.sql`、`sql/migrations/`、`deploy/`（本目录内容）、`VERSION`。

> **跨架构**：后端是 Java 8 字节码（class major 52），前端是纯静态资源；Mac ARM 构建的产物可直接在 Linux x86_64 的 JRE 8 上运行。打包脚本会检查 jar 内原生库、class 版本、dist 符号链接/大小写引用；服务器只需要 JRE 8，不需要 Maven/Node。

## 4. 上传与安装

```bash
# Mac
scp deploy/dist/openhis-clinic-*.tar.gz \
    deploy/dist/openhis-clinic-*.tar.gz.sha256 \
    root@<轻量公网IP>:/root/

# 服务器
cd /root
sha256sum -c openhis-clinic-*.tar.gz.sha256
tar xzf openhis-clinic-*.tar.gz
cd openhis-clinic-*/

# 有域名（推荐）
sudo ./deploy/install.sh --domain clinic.example.com

# 只有公网 IP（自签名）
sudo ./deploy/install.sh --public-ip <公网IP>

# 需要演示数据（init.sql，172 用户/115 机构）
sudo ./deploy/install.sh --domain clinic.example.com --demo

# 覆盖现有库（会先自动备份）
sudo ./deploy/install.sh --domain clinic.example.com --reset-db
```

安装脚本会：

1. 预检系统/内存/磁盘/端口，1C1G 直接拒绝；
2. 安装 JRE8、nginx、MySQL 8.0、openssl、fontconfig；
3. 创建 2 GB swap、低内存 sysctl、时区；
4. 写 MySQL 低内存配置，建库 `md_yzs`、账号 `clinic`（随机密码）；
5. 导入 `deploy.sql`（或 `--demo` 的 `init.sql`），按顺序执行 migrations；
6. 部署到 `/opt/openhis-clinic/releases/<ver>`，切 `current`；
7. 生成 `/etc/openhis-clinic/deploy.env`（随机 JWT/DB 密码）；
8. 安装 systemd、logrotate、每日备份 timer、nginx 站点、自签名证书；
9. 启动并冒烟（页面/登录/H5/大屏/表数）。

安装完成会打印访问地址与初始账号：

- `super / 123456`（平台超管）
- `system / 123456`（系统管理员）

> ⚠️ 上线前必须改密；安装脚本会再次提醒。

## 5. 域名、证书与备案

### 5.1 腾讯云免费证书（推荐）

1. 腾讯云控制台 → SSL 证书 → 申请免费 DV 证书（域名 `clinic.example.com`）。
2. 下载 **Nginx** 格式，得到 `*_bundle.crt` / `*.key`。
3. 上传并改名：

```bash
sudo mkdir -p /etc/openhis-clinic/ssl
sudo cp clinic.example.com_bundle.crt /etc/openhis-clinic/ssl/fullchain.pem
sudo cp clinic.example.com.key        /etc/openhis-clinic/ssl/privkey.pem
sudo chmod 600 /etc/openhis-clinic/ssl/privkey.pem
```

4. 编辑 `/etc/openhis-clinic/deploy.env`：

```bash
SSL_CERT='/etc/openhis-clinic/ssl/fullchain.pem'
SSL_KEY='/etc/openhis-clinic/ssl/privkey.pem'
ENABLE_HSTS='1'          # 确认 HTTPS 正常后再开
```

5. 重配置：

```bash
sudo openhis-install --reconfigure
curl -I https://clinic.example.com/
```

### 5.2 certbot（备选）

```bash
sudo apt-get install -y certbot
sudo certbot certonly --webroot -w /var/www/openhis-acme \
  -d clinic.example.com --email admin@example.com --agree-tos --non-interactive

# deploy.env 改为：
# SSL_CERT='/etc/letsencrypt/live/clinic.example.com/fullchain.pem'
# SSL_KEY='/etc/letsencrypt/live/clinic.example.com/privkey.pem'

sudo openhis-install --reconfigure
sudo certbot renew --deploy-hook "systemctl reload nginx" --dry-run
```

### 5.3 备案

- 中国大陆地域：域名必须完成 ICP 备案，且解析到该轻量公网 IP，否则 80/443 可能被运营商/云厂商拦截。
- 未备案时：先用 `--public-ip` + 自签名证书验证功能；微信内打开会提示证书不受信任，正式使用务必切正式证书。
- 香港/海外地域不需要备案，但访问延迟与合规需自行评估。

## 6. 日常运维

```bash
sudo openhis-status                  # 状态、端口、内存、备份、版本
sudo openhis-start                   # 启动（MySQL + 后端 + nginx）
sudo openhis-stop                    # 停止后端 + nginx，保留 MySQL
sudo openhis-stop --all              # 连 MySQL 一起停
sudo openhis-backup                  # 立即备份
sudo openhis-update <tar.gz>         # 升级
sudo openhis-update --rollback       # 回滚到上一个版本

journalctl -u openhis-backend -f     # 后端日志
sudo nginx -t && sudo systemctl reload nginx
systemctl list-timers openhis-backup.timer
```

文件位置：

| 路径 | 说明 |
| --- | --- |
| `/opt/openhis-clinic/releases/<ver>` | 发布版本 |
| `/opt/openhis-clinic/current` | 当前版本软链 |
| `/opt/openhis-clinic/bin` | 稳定控制脚本 |
| `/etc/openhis-clinic/deploy.env` | 配置（600 root） |
| `/etc/openhis-clinic/ssl` | 证书 |
| `/var/lib/openhis-clinic/logs` | 应用日志（logback） |
| `/var/backups/openhis-clinic` | 数据库备份 |
| `/etc/nginx/sites-available/openhis-clinic` | nginx 站点 |

## 7. 升级与回滚

```bash
# Mac：打新包
./deploy/package-release.sh --build
scp deploy/dist/openhis-clinic-*.tar.gz* root@<IP>:/root/

# 服务器
sudo openhis-update /root/openhis-clinic-<ver>.tar.gz
```

升级流程：校验 sha256 → 解压到新 release → **备份数据库** → 执行 migrations → 原子切 `current` → 重启后端 → nginx 校验 → 冒烟；任一步失败自动切回上一版本。

回滚：

```bash
sudo openhis-update --rollback
sudo openhis-update --rollback <版本目录名>
```

> 数据库迁移不会自动回滚；新版本迁移必须保持向后兼容。若迁移不兼容，需同时恢复升级前备份。

## 8. 备份与恢复

- 自动：`openhis-backup.timer` 每天 **02:30** 执行，产物 `/var/backups/openhis-clinic/md_yzs-<时间戳>.sql.gz`，保留 14 天（`BACKUP_RETAIN_DAYS`）。
- 手动：`sudo openhis-backup`。
- 演练（恢复到独立库，不影响生产）：

```bash
sudo openhis-restore --yes --db md_yzs_restore /var/backups/openhis-clinic/md_yzs-*.sql.gz
```

- 生产恢复（会停后端、先备份当前库）：

```bash
sudo openhis-restore --yes --force /var/backups/openhis-clinic/md_yzs-*.sql.gz
```

- 建议同时在腾讯云控制台开启**快照/自动快照**，并定期把备份下载到本地或 COS。

## 9. 低内存参数（2C2G）

`/etc/openhis-clinic/deploy.env`：

```bash
JAVA_OPTS='-Xms256m -Xmx768m ... -Djava.awt.headless=true'
EXTRA_ARGS='--server.tomcat.max-threads=40 ...'
```

`/etc/mysql/mysql.conf.d/zz-openhis-lowmem.cnf`：

```ini
innodb_buffer_pool_size = 192M
performance_schema = OFF
skip-log-bin
mysqlx = 0
max_connections = 50
```

- 实测参考：JVM 堆 used ≈ 540 MB、Metaspace ≈ 80 MB；MySQL 数据 ≈ 18 MB。
- 2C2G 目标常驻 1.3–1.6 GB；已创建 2 GB swap 兜底。
- 关闭 binlog 的代价是无法 PITR，用每日全量备份 + 云快照补偿。
- 2C4G 可调大：`-Xmx1024m`、`innodb_buffer_pool_size=384M`，改完重启后端/MySQL。

检查 OOM：

```bash
free -m
journalctl -k | grep -Ei 'out of memory|killed process'
```

## 10. 跨架构说明

| 产物 | 说明 |
| --- | --- |
| 后端 jar | Java 8 字节码（major 52）；无 `.so/.dylib` 运行库；125 个依赖中只有 Lombok 的 Windows installer DLL（构建期，不加载） |
| 前端 dist | 纯 HTML/JS/CSS/图片/字体；无 `.node/.wasm`、无符号链接；Linux 大小写敏感已检查 |
| 运行环境 | Linux x86_64/arm64 + **JRE 8**；不要用 JDK 17/21 跑 Spring Boot 2.1 |
| AWT | 已加 `-Djava.awt.headless=true`；二维码用 ImageIO，无需字体；服务端中文 PDF/报表如需要可装 `fonts-noto-cjk` |

`package-release.sh` 会在打包时拒绝：非白名单原生库、class 版本 > 52、dist 符号链接、静态引用大小写不匹配。

> **Linux 大小写敏感已修复的两处**：`deploy.sql`/`init.sql` 中 `worker_node` 的 ALTER 统一为 `WORKER_NODE`；
> `TollInfoDao.xml` 的 `recipel_Detail` 改为 `recipel_detail`。Linux MySQL 默认 `lower_case_table_names=0`，
> 后续新增 SQL/表名必须与建表语句大小写完全一致。


## 11. 故障排查

| 现象 | 处理 |
| --- | --- |
| 页面 502 | `sudo openhis-status`；`journalctl -u openhis-backend -n 100`；确认后端 health |
| 登录 401/账号密码错误 | 默认 `super/123456`；若已改密用新密码；查 `sys_user` |
| `Access denied for user 'clinic'` | `/etc/openhis-clinic/deploy.env` 的 DB_PASSWORD 与 MySQL 用户不一致；重装或 `ALTER USER` |
| 浏览器证书警告 | 仍是自签名；按第 5 节切正式证书后 `--reconfigure` |
| `nginx -t` 失败 | 看 `/var/log/nginx/error.log`；证书路径/权限；`openhis-install --reconfigure` |
| 80/443 不通 | 轻量防火墙是否放行；域名是否备案/解析；`ss -lntp` |
| 内存不足/OOM | `free -m`；`journalctl -k`；降 `-Xmx` 或升 2C4G；确认 swap 生效 |
| 首屏慢 | 2C2G 轻量常见 3–4 Mbps；dist 已 gzip+7 天缓存；必要时接 CDN |
| 升级失败 | 脚本会自动回滚；查 `/var/lock/openhis-update.lock`、`journalctl` |
| 二维码/大屏地址不对 | 用正式域名打开后台再生成；链接取 `location.origin` |

## 12. 上线安全检查清单

- [ ] 修改 `super` / `system` 默认口令
- [ ] `JWT_SECRET`、MySQL `clinic` 密码为随机值（安装已生成，勿外泄）
- [ ] 轻量防火墙只开 22/80/443；22 建议限制管理 IP
- [ ] 公网访问 `https://域名/actuator/health` 返回 403
- [ ] `nc -z <IP> 3306`、`nc -z <IP> 7016` 失败
- [ ] 正式证书生效，HTTP 自动跳转 HTTPS；确认后再开 HSTS
- [ ] SSH 密钥登录，禁用密码登录（按需）
- [ ] 每日备份正常，且做过一次恢复演练
- [ ] 腾讯云快照/自动快照已开启
- [ ] 系统 `unattended-upgrades` 已启用

## 13. 验收命令

```bash
systemctl is-active openhis-backend nginx mysql
curl -s -o /dev/null -w 'backend %{http_code}\n' http://127.0.0.1:7016/
curl -kI https://127.0.0.1/
curl -k -X POST https://127.0.0.1/api/auth/token \
  -d 'loginName=super&password=123456'
mysql -uclinic -p md_yzs -e "SELECT COUNT(*) FROM sys_user; SHOW TABLES LIKE 'queue_ticket';"
free -m
ss -lntp | grep -E ':(80|443|7016|3306)\b'
```
