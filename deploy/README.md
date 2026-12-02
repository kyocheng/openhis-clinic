# OpenHIS 云诊所 · 本机生产部署（macOS 原生）

当前工程**不使用 Docker**：本机 MySQL + 自编译 jar + 自编译 dist + Node 静态服务器。

```
浏览器 http://127.0.0.1:7020
   │
   ├── /            → deploy/frontend-server.js（Node16 静态服务器，托管 client/dist）
   └── /api/**      → 反代（去掉 /api）→ gserver 127.0.0.1:7016（profile=prod）
                                                  │
                                                  └── MySQL 8  127.0.0.1:3306 / md_yzs
```

| 组件 | 进程 / 端口 | 说明 |
| --- | --- | --- |
| 后端 | `java -jar gserver…jar` :7016 | **profile=prod**，本地数据源覆盖，JDK8（`.runtime/jdk8`） |
| 前端 | `node deploy/frontend-server.js` :7020 | 生产构建产物 `client/dist`，Node16（`.runtime/node16`） |
| 数据库 | `mysqld` :3306 | 库 `md_yzs`，账号 `clinic / clinic123456` |
| Redis | `redis-server` :6379 | **已启用**（requirepass 认证），Spring Cache + 院版 HIS token 缓存 |
| RabbitMQ | 不连接 | 指向 127.0.0.1，当前业务未使用 |

## 账号（生产基线）

| 账号 | 密码 | 身份 | 菜单 |
| --- | --- | --- | --- |
| `super` | `123456` | 平台超级管理员 | 系统管理、代码生成 |
| `system` | `123456` | 系统管理员 | 系统管理 |

> ⚠️ 这是 `deploy.sql` 自带口令，**上线前必须改**（见文末检查清单）。
> 需要演示数据（172 用户 / 115 机构 / 85 挂号）时执行 `./deploy/reset-db.sh --yes --demo`，
> 账号为 `super/123456`、`13679087628/123456`（诊所管理员·金秀诊所2）等。

---

## 一键操作

```bash
cd /Users/kyo/code/openhis-clinic

./deploy/start.sh          # 启动（已在跑则先停后起）
./deploy/status.sh         # 状态
./deploy/stop.sh           # 停止（不动 MySQL）

./deploy/start.sh backend  # 只重启后端
./deploy/start.sh frontend # 只重启前端
```

启动后自动冒烟：`GET /`、`POST /api/auth/token` 应返回 200。

产物：`deploy/logs/{backend,frontend}.log`、`deploy/run/{backend,frontend}.pid`。

---

## 生产配置（deploy/deploy.env）

`start.sh` 会加载 `deploy/deploy.env`（已被 git 忽略）。当前生产值：

```bash
PROFILE=prod
JWT_SECRET='<随机生成，32 字节 base64>'
REDIS_PASSWORD='<本机 Redis requirepass>'
CACHE_TYPE=redis
JAVA_OPTS='-Xms512m -Xmx2048m'
EXTRA_ARGS='--spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver
            --spring.redis.cacheType=redis --spring.redis.host=127.0.0.1 --spring.redis.port=6379
            --spring.rabbitmq.host=127.0.0.1 --spring.rabbitmq.port=5672
            --mybatis.configuration.log-impl=org.apache.ibatis.logging.slf4j.Slf4jImpl
            --logging.level.com.geeke=info --logging.level.org.camunda=info'
```

- `application-prod.yml` 已改为环境变量 + 本机默认值；`EXTRA_ARGS` 仍会显式覆盖数据源/Redis/RabbitMQ
- Redis 密码通过环境变量 `SPRING_REDIS_PASSWORD`（由 `REDIS_PASSWORD` 注入）传给后端，避免出现在 `ps` 命令行里
- 生产日志已关闭 MyBatis 的 `StdOutImpl` SQL 打印
- 模板见 `deploy.env.example`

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
| `config/prod.env.js` | `BASE_API: "/api"` | 走同源反代（nginx 或 frontend-server.js） |

校验标准：dist ≈ 70 MB、367 个 JS chunk、`NODE_ENV:"production"`、bundle 内含 `"/api"`。

### 本地可运行所需的源码修正

上游代码直接构建在本机跑不通，已做 5 处最小修正（均已包含在源码中）：

| 位置 | 问题 | 修正 |
| --- | --- | --- |
| `back/pom.xml` | 默认 `mysql-connector-java:5.1.41` 不支持 MySQL 8.4 `caching_sha2_password` | 改用 `8.0.31` |
| `back/.../application-local.yml` | 无本机 profile | 新增 `local` profile（本地库、无 Redis） |
| `back/.../shiro/UserRealm.java` | 只校验 6 次迭代，`init.sql` 账号是 10000 次 | 兼容 6 次与 10000 次 |
| `back/.../shiro/ShiroConfiguration.java` | stateless 会话被 `isRedisCache()` 包住，无 Redis 时登录成功但接口全 401 | 内存 `MemorySessionDAO` + 无条件启用 |
| `back/.../sys/controller/AuthController.java` | `System.err.println(redisProperties)` 每次登录打印 Redis 密码 | 注释掉 |

---

## Redis

```bash
redis-cli -a "$REDIS_PASSWORD" ping      # 需要认证
brew services info redis                 # Running: true
```

- 由 `brew services` 托管（launchd，开机自启），配置 `/opt/homebrew/etc/redis.conf`
- 已设置 `requirepass`，原配置备份为 `/opt/homebrew/etc/redis.conf.bak-*`
- `deploy/start.sh` 启动时会检查 `REDIS_PASSWORD` 能否 `PING`，未运行则自动拉起
- 用途：Spring Cache（`CACHE_TYPE=redis`）+ `HttpUtil` 缓存院版 HIS token（`Histoken`）

> 本机 Redis 8.12 加载模块约需 2～3 秒；`brew services start` 后立刻 `ping` 可能失败，等待几秒即可。
> 若 `brew services` 启动失败（端口被手动实例占用等），可 `launchctl kickstart -k gui/$(id -u)/sh.brew.redis`。

---

## 业务流程测试

核心链路（登记 → 开方 → 收费、入库 → 开方占库存）有集成测试，详见
[Doc/业务流程与单元测试.md](../Doc/业务流程与单元测试.md)。

```bash
./deploy/test-db.sh                        # 初始化独立测试库 md_yzs_test
cd Code/medical2.0/back && mvn -B -ntp test # 27 个流程/功能用例
```

- 测试库 `md_yzs_test` 由 `deploy.sql` 初始化，与生产库 `md_yzs` 隔离
- 用例：登录鉴权（含双哈希）、登记、入库、开方、收费、发药/退药、退费、盘点，以及患者、字典/参数、药品、会员卡、处方模板、排班、流水号等功能域
- 每个用例 `@Transactional` 回滚；Redis 用内存 Mock，不依赖外部服务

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

---

## 常见问题

| 现象 | 处理 |
| --- | --- |
| 页面 502「后端服务不可用」 | 后端未起或还在启动（约 20s）：看 `deploy/logs/backend.log` |
| 登录报账号密码错误 | 当前是生产基线还是演示库？生产只有 `super`/`system`；演示库用 `13679087628` |
| 端口被占用 | 脚本会自动停掉 `deploy/run/*.pid` 记录的进程；其它程序占用请改 `deploy.env` |
| 重启后 token 失效 | 会话在内存，重启后端需重新登录 |
| 页面仍请求外部地址 | 检查 `client/dist` 是否重新构建：`./deploy/build-frontend.sh`；并确认浏览器未命中旧缓存 |

---

## 上线前检查清单

- [ ] 修改 `super` / `system` 默认口令（系统管理 → 用户管理，或直接改 `sys_user.login_password`）
- [ ] 更换 `deploy/deploy.env` 里的 `JWT_SECRET`（已随机生成，勿外泄）
- [ ] 修改 MySQL `clinic` 账号密码，并同步 `deploy.env`
- [ ] 修改 Redis `requirepass`（`/opt/homebrew/etc/redis.conf`），同步 `deploy.env` 的 `REDIS_PASSWORD`
- [ ] 对外提供服务时前置 HTTPS 反向代理（当前只监听 127.0.0.1，需自行加 nginx）
- [ ] 关闭或限制 `/actuator/*` 暴露范围
- [ ] 配置 `deploy/backups` 的定期备份与保留策略
- [ ] 确认 `spring.hosconfig.enabled=false`（默认已关闭院版 HIS 外联）
- [ ] 未配置 `WX_APP_ID` / `WX_APP_SECRET` 时微信外联默认关闭；如需启用请显式注入
- [ ] 确认 `application-prod.yml` 无第三方密钥（本次已清理）
