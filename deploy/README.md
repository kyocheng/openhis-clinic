# 把脉云诊所 · 部署总览（macOS 本机 / 腾讯云轻量）

| 模式 | 适用 | 入口 |
| --- | --- | --- |
| **macOS 本机**（本文） | 诊所内网一体机，Homebrew MySQL + 本机 nginx | `./deploy/start.sh` |
| **腾讯云轻量** | 公网/多终端/扫码登记/大屏叫号，2C2G Ubuntu 22.04 | [deploy/linux/README.md](linux/README.md) |

> 两种模式共用同一套后端 jar + 前端 dist；腾讯云模式在 Mac 上打包，服务器只装 JRE8 / MySQL / nginx。

---

## macOS 本机模式

当前工程**不使用 Docker**：本机 MySQL + 自编译 jar + 自编译 dist + **nginx HTTPS**。

```
浏览器 https://<本机内网IP>/   （默认 443；无 root 时降级 8443）
   │
   ├── /            → nginx 直接托管 client/dist（HTTPS，自签名/正式证书）
   └── /api/**      → nginx 反代（去掉 /api）→ gserver 127.0.0.1:7016（profile=prod）
                                                      │
                                                      └── MySQL 8  127.0.0.1:3306 / md_yzs
```

| 组件 | 进程 / 端口 | 说明 |
| --- | --- | --- |
| 后端 | `java -jar gserver…jar` :7016 | **profile=prod**，本地数据源覆盖，JDK8（`.runtime/jdk8`） |
| 前端 | `nginx` :443（无 root 时 :8443） | HTTPS + 托管 `client/dist` + `/api` 反代；证书自动生成 |
| 数据库 | `mysqld` :3306 | 库 `md_yzs`，账号 `clinic / clinic123456`，**本次不改** |
| RabbitMQ | 不连接 | 指向 127.0.0.1，当前业务未使用 |

> 内网地址由脚本自动获取默认网卡 IP（当前 `192.168.50.118`），也可在 `deploy.env` 用 `LAN_IP` 指定。
> 旧的 Node 静态服务器（`frontend-server.js`、7020）已不再启动，仅保留作本地回退。

> **不再使用 Redis（2026-12 起）**：处方流水号改由 MySQL `sys_squence` 计数，院版 HIS token 改为进程内缓存，Shiro 会话仍在内存。部署不再需要 Redis 进程。

## 账号（back/mysql/init.sql 南美重装）

| 账号 | 密码 | 身份 | 菜单 |
| --- | --- | --- | --- |
| `super` | `2026zs` | 平台超级管理员 | 系统管理、代码生成 |
| `system` | `2026zs` | 系统管理员 | 系统管理 |
| `15800000001` | `000001` | 南美诊所管理员 | 南美社区卫生服务中心全部菜单 |
| `13900000001` / `13900000002` | `000001` / `000002` | 全科医生01/02 | 医生门诊、模板、处方 |
| `13900000003` / `13900000004` | `000003` / `000004` | 社区护士01/02 | 登记、执行、输液/皮试/检验 |
| `13900000005` | `000005` | 收费员01 | 登记、收费/退费 |
| `13900000006` | `000006` | 药师01 | 药房发药/退药、库存查看 |

> ⚠️ 以上是 `back/mysql/init.sql` 南美重装后的初始口令，**上线前必须改**。
> 旧的 `deploy.sql` 基线仍保留 `super/123456`、`system/123456`；
> 南美重装请使用 `./deploy/reinstall-db-init.sh --yes`（只读 `back/mysql/init.sql`，不跑 migrations）。
> 初始数据、模板、账号与维护说明见 [Doc/初始数据与模板体系.md](../Doc/初始数据与模板体系.md)。

---

## 一键操作

```bash
cd <项目根目录>

./deploy/start.sh          # 启动后端 + nginx（交互终端会提示 sudo 密码以绑定 443）
./deploy/status.sh         # 状态 + 访问地址
./deploy/stop.sh           # 停止 nginx/后端（不动 MySQL）

./deploy/start.sh backend  # 只重启后端
./deploy/start.sh frontend # 只重启 nginx

./deploy/nginx.sh status   # nginx 状态/证书/访问地址
./deploy/nginx.sh restart  # 重启 nginx
```

启动后自动冒烟：`GET https://<LAN_IP>/`、`POST /api/auth/token` 应返回 200。

产物：`deploy/logs/{backend,nginx-error,nginx-access}.log`、`deploy/run/{backend,nginx}.pid`。

日志排查：`./deploy/diagnose.sh summary` / `errors` / `trace <requestId>` / `report`，详见
[运维诊断工具](../Doc/运维诊断工具.md)。

---

## 生产配置（deploy/deploy.env）

`start.sh` 会加载 `deploy/deploy.env`（已被 git 忽略）。当前生产值：

```bash
PROFILE=prod
JWT_SECRET='<随机生成，32 字节 base64>'
JAVA_OPTS='-Xms512m -Xmx2048m'
EXTRA_ARGS='--spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver
            --spring.rabbitmq.host=127.0.0.1 --spring.rabbitmq.port=5672
            --mybatis.configuration.log-impl=org.apache.ibatis.logging.slf4j.Slf4jImpl
            --logging.level.com.geeke=info --logging.level.org.camunda=info'
```

- `application-prod.yml` 已改为环境变量 + 本机默认值；`EXTRA_ARGS` 仍会显式覆盖数据源/RabbitMQ
- 生产日志已关闭 MyBatis 的 `StdOutImpl` SQL 打印
- 模板见 `deploy.env.example`

---

## HTTPS / nginx（443）

### 启动方式

- **推荐**：在终端执行 `./deploy/start.sh`。脚本启动后端后，会为 nginx 请求 `sudo` 密码并绑定 **443**；
  后端仍以当前用户运行，不是 root。
- 如果脚本在**无 TTY** 环境（Agent/launchd）运行，或当前用户没有 sudo 权限：
  自动降级到 `FALLBACK_HTTPS_PORT`（默认 **8443**），保证内网可访问：
  `https://192.168.50.118:8443/`。
- 需要切回 443：在终端执行 `sudo ./deploy/nginx.sh start`（会停掉 8443 实例并监听 443），
  或交互终端运行 `./deploy/start.sh` 输入 sudo 密码。

> ⚠️ 不要用 `sudo ./deploy/start.sh` 整体启动：那会让**后端也以 root**运行。
> 推荐在终端正常执行 `./deploy/start.sh`，脚本只对 nginx 这一步请求 sudo；
> 后端已在运行时，也可以只执行 `sudo ./deploy/nginx.sh start`。

### 证书（自动部署）

- 首次启动自动生成自签名证书：`deploy/nginx/ssl/server.crt` / `server.key`
  （SAN = **本机内网 IP** + `127.0.0.1` + `localhost` + 主机名；当前 IP：`192.168.50.118`）。
- 内网 IP 变化或证书临近过期时，启动会**自动重新生成**。
- 使用正式证书（域名/公网证书）时，在 `deploy/deploy.env` 设置：
  ```bash
  SSL_CERT=/path/to/fullchain.pem
  SSL_KEY=/path/to/privkey.pem
  ```
  设置后不再生成本机自签名证书。
- 自签名证书首次访问会有浏览器警告，手动信任即可：
  - 本机：`sudo security add-trusted-cert -d -r trustRoot -k /Library/Keychains/System.keychain deploy/nginx/ssl/server.crt`
  - 内网其他机器：首次访问点“继续访问”，或导入 `server.crt` 到系统信任。
  - 微信内置浏览器对自签名证书较严格；手机端扫码建议配置正式证书或先用系统浏览器打开。

### 内网访问

- nginx 监听 `0.0.0.0`（IPv4），同一局域网机器访问 `https://192.168.50.118/`（或 `:8443`）。
- macOS 首次运行 nginx 会弹“是否允许接受传入网络连接”，选择**允许**；
  若未弹窗，到「系统设置 → 网络 → 防火墙」放行 nginx。
- 二维码/大屏链接都使用**当前浏览器地址**（`location.origin`），用内网 IP 打开后台即可生成内网二维码。

### 相关文件

| 文件 | 说明 |
| --- | --- |
| `deploy/nginx/nginx.conf.template` | 站点配置模板（443 TLS、/api 反代、SPA 回退、静态缓存） |
| `deploy/nginx.sh` | 证书生成/配置渲染/启动停止/状态 |
| `deploy/run/nginx.conf` | 渲染后的实际配置（含当前 IP/端口/证书路径） |
| `deploy/nginx/ssl/` | 自签名证书（已 gitignore） |

---

## 重新构建产物

```bash
./deploy/build-backend.sh    # mvn -P prod clean package（JDK8）→ 成功后重启后端
./deploy/build-frontend.sh   # Node12 生产构建 → dist 校验
```

**后端**：`mvn -B -ntp -DskipTests -P prod clean package`，产物约 135 MB。

**前端**：必须 Node 12（`node-sass 4.14.1` 只有 `darwin-x64-72` 预编译二进制）。

前端构建配置已在源码固定，直接 `node build/build.js` 即可产出正确结果：

| 文件 | 值 | 作用 |
| --- | --- | --- |
| `build/webpack.prod.conf.js` | DefinePlugin → `config/prod.env` | `NODE_ENV=production`，路由按 chunk 懒加载 |
| `config/prod.env.js` | `BASE_API: "/api"` | 走同源反代（nginx；`frontend-server.js` 仅遗留回退） |

校验标准：dist ≈ 70 MB、367 个 JS chunk、`NODE_ENV:"production"`、bundle 内含 `"/api"`。

### 本地可运行所需的源码修正

上游代码直接构建在本机跑不通，已做 5 处最小修正（均已包含在源码中）：

| 位置 | 问题 | 修正 |
| --- | --- | --- |
| `back/pom.xml` | 默认 `mysql-connector-java:5.1.41` 不支持 MySQL 8.4 `caching_sha2_password` | 改用 `8.0.31` |
| `back/.../application-local.yml` | 无本机 profile | 新增 `local` profile（本地库、无 Redis） |
| `back/.../shiro/UserRealm.java` | 只校验 6 次迭代，`init.sql` 账号是 10000 次 | 兼容 6 次与 10000 次 |
| `back/.../shiro/ShiroConfiguration.java` | stateless 会话被 `isRedisCache()` 包住，无 Redis 时登录成功但接口全 401 | 内存 `MemorySessionDAO` + 无条件启用（Redis 已整体移除） |
| `back/.../sys/controller/AuthController.java` | `System.err.println(redisProperties)` 每次登录打印 Redis 密码 | 已删除相关字段与打印 |

---

## 处方编号与缓存（无 Redis）

- **处方号**：`yyyyMMdd` + 6 位日序号，计数在 MySQL `sys_squence` 表；编号规则是 `sys_code_rule.recipel_code`（由迁移 `mysql/migrations/V20261202_01__recipel_code_rule.sql` 写入）。
- **院版 HIS token**：后端进程内缓存，重启后自动重新换取；不再写入 Redis `Histoken`。
- **会话**：Shiro `MemorySessionDAO` + JWT，仍保存在 JVM 内存（重启后端需重新登录）。
- `deploy/start.sh` 不再检查/拉起 Redis，`deploy.env` 也不再有 `REDIS_PASSWORD`。

升级已有数据库（或重置后）执行迁移：

```bash
mysql -h 127.0.0.1 -uclinic -p md_yzs < Code/medical2.0/back/mysql/migrations/V20261202_01__recipel_code_rule.sql
```

> 若切换当天已经用旧版本（Redis 计数）开过处方，先停后端并执行一次种子 SQL，避免当天重号：
>
> ```sql
> SET @prefix := CONCAT(DATE_FORMAT(CURDATE(), '%Y%m%d'), '000000');
> SET @next := (SELECT COALESCE(MAX(CAST(RIGHT(code, 6) AS UNSIGNED)), 0) + 1
>               FROM recipel_info
>               WHERE code REGEXP CONCAT('^', DATE_FORMAT(CURDATE(), '%Y%m%d'), '[0-9]{6}$'));
> SET @id := (SELECT COALESCE(MAX(id), 0) + 1 FROM sys_squence);
> INSERT INTO sys_squence
>   (id, company_id, code, prefix, val, create_by, create_date, update_by, update_date, del_flag)
> VALUES (@id, 0, 'recipel_code', @prefix, @next, 'system', NOW(), 'system', NOW(), '0')
> ON DUPLICATE KEY UPDATE val = GREATEST(val, @next), update_date = NOW();
> ```
>
> 若在当天首次开方前完成升级，可跳过种子步骤。

---

## 扫码登记与大屏叫号

| 入口 | 地址 | 说明 |
| --- | --- | --- |
| 患者扫码登记 | `/static/h5/appointment/index.html?c=<companyId>&t=<appointmentQrToken>` | 微信内打开；**当天登记提交后立即排号**，未来日期为预约（到店签到后自动排号） |
| 候诊区大屏 | `/static/queue/board.html?c=<companyId>&token=<queueScreenToken>` | 电视/盒子浏览器全屏；3 秒轮询 + 中文语音播报；**右下角展示“微信扫码登记”二维码**；医生叫号无人时自动清空当前号 |
| 医生叫号 | 登录 → 门诊 → 医生工作台 → 待就诊 | 顶部叫号条：叫下一位 / 重呼 / 过号 |
| 二维码/令牌 | 登录 → 门诊 → 叫号大屏 | 大屏链接、预约二维码、语音测试、重置令牌 |

升级数据库（幂等，可重复执行）：

```bash
mysql -h 127.0.0.1 -uclinic -p md_yzs < Code/medical2.0/back/mysql/migrations/V20261203_01__queue_ticket_and_menu.sql
```

迁移内容：`queue_ticket` 排队号表、「门诊/叫号大屏」菜单及角色授权、`sys_param_config` 唯一索引修正
（原索引把 `config_name` 建成全局唯一，第二个诊所无法保存同名参数）。

上线步骤：

1. `./deploy/build-backend.sh` → `./deploy/build-frontend.sh` → `./deploy/start.sh`
2. 用诊所管理员登录 → 门诊 → 叫号大屏 → 生成并复制「预约二维码」与「大屏链接」
3. 电视/盒子打开大屏链接并全屏，点一次「开启语音播报」
4. 打印张贴预约二维码；当天扫码登记会自动出号，未来日期预约到店签到后出号

> HTTPS：前端静态页与 `/api/` 由 nginx 同域反代；`/static/h5/`、`/static/queue/` 由 nginx 直接返回真实文件。
> 二维码/大屏链接都取**当前浏览器地址**（`location.origin`），所以请用 `https://<LAN_IP>/`（或 `:8443`）
> 打开管理后台再生成二维码，内网手机扫码后访问的也是同一个内网地址。
> 自签名证书首次访问需手动信任；微信内置浏览器对自签名证书较严格，正式使用建议配置 `SSL_CERT`/`SSL_KEY`。

配置项（`sys_param_config`，按公司，叫号大屏页首次访问自动生成令牌）：

| key | 默认 | 说明 |
| --- | --- | --- |
| `appointmentQrToken` | 随机 32 位 | 预约/登记二维码令牌 |
| `appointmentMaxDays` | 14 | 可预约天数 |
| `appointmentPerPhoneDaily` | 3 | 同手机号当日预约上限 |
| `appointmentRequireSchedule` | false | 未来预约是否必须排班 |
| `queueScreenToken` | 随机 32 位 | 大屏令牌（泄露后在叫号大屏页重置） |
| `queueMaskName` | true | 大屏姓名脱敏 |
| `queueVoiceEnabled` | true | 大屏默认语音 |
| `queueRecentCount` | 3 | 每诊室最近叫号条数 |

---

## 业务流程测试

核心链路（登记 → 开方 → 收费、入库 → 开方占库存）有集成测试，详见
[Doc/业务流程与单元测试.md](../Doc/业务流程与单元测试.md)。

```bash
./deploy/test-db.sh                        # 初始化独立测试库 md_yzs_test
cd Code/medical2.0/back && mvn -B -ntp test # 90 个流程/功能用例
```

- 测试库 `md_yzs_test` 由 `deploy.sql` 初始化，与生产库 `md_yzs` 隔离
- 用例：登录鉴权（含双哈希）、登记、入库、开方、收费、发药/退药、退费、盘点，以及患者、字典/参数、药品、会员卡、处方模板、排班、流水号等功能域
- 每个用例 `@Transactional` 回滚；流水号走 `sys_squence`，不依赖外部缓存/Redis

---

## 数据库

MySQL 8.4（`brew services start mysql@8.4`），库/账号：

```sql
CREATE DATABASE md_yzs DEFAULT CHARACTER SET utf8mb4;
CREATE USER 'clinic'@'127.0.0.1' IDENTIFIED BY 'clinic123456';
GRANT ALL PRIVILEGES ON md_yzs.* TO 'clinic'@'127.0.0.1';
```

两个 dump：

| 文件 | 内容 | 用途 |
| --- | --- | --- |
| `mysql/deploy.sql` | 98 张表 + 基础数据（8 用户 / 6 机构 / 3 患者 / 6 挂号） | **生产基线** |
| `mysql/init.sql` | 97 张表 + 完整演示数据（172 用户 / 115 机构 / 85 挂号） | 演示/验收 |

### 重置数据库

```bash
./deploy/reset-db.sh --yes              # 生产基线（默认）：deploy.sql + 清空扩展表数据
./deploy/reset-db.sh --yes --demo       # 演示数据：init.sql
./deploy/reset-db.sh --yes --no-restart # 只导入不重启
./deploy/reset-db.sh --yes --keep-extras# 保留扩展表数据
```

流程：**备份** → 停服 → 导入 → 校验统计 → 重启。备份在 `deploy/backups/<库名>-<时间戳>.sql.gz`。

> **`init.sql` 不能整份导入**：它把 MySQL 系统表（`db`/`user`/`help_*`…）和业务表拼在一起，
> 最后一个 `-- Current Database: test` 之后才是业务表；脚本自动切分并校验 `sys_user`。
>
> `deploy.sql` 之外还有 8 张医保/字典扩展表（`dzcf_d00*_output`、`patient_md_data`、`pres_drug`、
> `xt_zd`、`xt_zyzh`、`ybjk_logcontent` 等），结构保留，生产模式下默认清空数据。
>
> 当前库 = 98 + 8 = **106 张表**（`his_zs_dist` 在 deploy.sql 内）。

### 南美重装（back/mysql/init.sql，数据唯一来源）

南美社区卫生服务中心的初始数据只写在 `Code/medical2.0/back/mysql/init.sql` 末尾的「南美初始化 v1」段，
包括：诊所/版本/角色/账号、34 个药品及批次库存、8 个诊疗项目、12 个病例模板、16 个处方模板、
排班、参数、`queue_ticket` 等安装期 schema 补丁，以及 `super/system` 初始密码 `2026zs`。

```bash
./deploy/reinstall-db-init.sh --yes             # 备份 → 停服 → 重建 md_yzs → 导入 back/mysql/init.sql → 启动
./deploy/reinstall-db-init.sh --yes --no-restart # 只重建库，不动服务
```

- 这是**重装**，会 DROP + 重建 `md_yzs`；脚本自动备份到 `deploy/backups/`。
- **不执行** `Code/medical2.0/back/mysql/migrations/*`；升级只发代码/前端/文档，不修改数据库。
- 脚本从 `back/mysql/init.sql` 的最后一个 `Current Database` 后截取业务段，过滤 `CREATE DATABASE`/`USE`，
  因此不会导入 MySQL 系统库。
- 重装后运行 `deploy/verify-nanmei-init.sql` 做只读校验；预期最后输出 `ALL CHECKS OK`。
- `./deploy/reset-db.sh --yes --demo` 也读取同一个 `back/mysql/init.sql`，会包含南美数据，
  但它还会执行 `migrations/`；只想重装初始数据、不跑迁移时使用上面的 `reinstall-db-init.sh`。

---

## 常见问题

| 现象 | 处理 |
| --- | --- |
| 页面 502「后端服务不可用」 | 后端未起或还在启动（约 20s）：看 `deploy/logs/backend.log` |
| 登录报账号密码错误 | 当前是生产基线还是演示库？生产只有 `super`/`system`；演示库用 `13679087628` |
| 端口被占用 | 脚本会自动停掉 `deploy/run/*.pid` 记录的进程；其它程序占用请改 `deploy.env` |
| 重启后 token 失效 | 会话在内存，重启后端需重新登录 |
| 页面仍请求外部地址 | 检查 `client/dist` 是否重新构建：`./deploy/build-frontend.sh`；并确认浏览器未命中旧缓存 |
| nginx 只监听 8443 不是 443 | 当前会话无 root；在终端执行 `sudo ./deploy/nginx.sh start`，或交互终端运行 `./deploy/start.sh` 输入 sudo 密码 |
| 浏览器提示证书不受信任 | 自签名证书：本机导入 `deploy/nginx/ssl/server.crt`，或内网机器首次点“继续访问”；正式环境配置 `SSL_CERT`/`SSL_KEY` |
| 内网其他机器访问不了 | 确认同一局域网；macOS 防火墙放行 nginx；`./deploy/status.sh` 查看访问地址与端口 |
| 改了内网 IP 后证书报错 | 重启 nginx 会自动检测 IP 变化并重签证书：`./deploy/nginx.sh restart` |

---

## 上线前检查清单

- [ ] 修改 `super` / `system` 默认口令（系统管理 → 用户管理，或直接改 `sys_user.login_password`）
- [ ] 更换 `deploy/deploy.env` 里的 `JWT_SECRET`（已随机生成，勿外泄）
- [ ] 修改 MySQL `clinic` 账号密码，并同步 `deploy.env`
- [ ] 已执行 `V20261202_01__recipel_code_rule.sql`（或用 `deploy/test-db.sh --keep` 应用迁移）
- [ ] 已执行 `V20261203_01__queue_ticket_and_menu.sql`（扫码登记/大屏叫号；`reset-db.sh`/`test-db.sh` 会自动应用）
- [ ] nginx HTTPS 已内置；**443 需要 sudo**：`sudo ./deploy/nginx.sh start`（无 root 时自动降级 8443）
- [ ] 正式对外建议配置 `SSL_CERT` / `SSL_KEY`（替换自签名证书），并确认内网 IP 的 SAN
- [ ] macOS 防火墙已放行 nginx；内网机器可访问 `https://<LAN_IP>/`
- [ ] 关闭或限制 `/actuator/*` 暴露范围
- [ ] 配置 `deploy/backups` 的定期备份与保留策略
- [ ] 确认 `spring.hosconfig.enabled=false`（默认已关闭院版 HIS 外联）
- [ ] 未配置 `WX_APP_ID` / `WX_APP_SECRET` 时微信外联默认关闭；如需启用请显式注入
- [ ] 确认 `application-prod.yml` 无第三方密钥（本次已清理）
