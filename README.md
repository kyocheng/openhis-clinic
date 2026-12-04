# 把脉云诊所

给诊所把把脉。

面向社区卫生服务站、村卫生室、各类民营诊所的门诊管理系统，覆盖预约登记、就诊、收费发药、报表查询和库存管理 5 个核心模块。支持本地化/SaaS 部署、二次开发与医保对接。

## 功能模块

| 模块 | 内容 |
| --- | --- |
| 预约登记 | 预约、挂号、签到、退号、患者档案 |
| 就诊 | 接诊、病历、处方、检验检查、诊疗执行、输液 |
| 收费发药 | 收费、退费、折扣、发药、退药、会员卡 |
| 报表查询 | 收费汇总/明细、医生工作量、药品销售、发药、库存估值 |
| 库存管理 | 药品/材料、供应商、入库出库、盘点、效期与下限预警 |

另有工作台、排班、叫号大屏、扫码登记、系统管理与权限等配套功能。

## 技术栈

- 后端：Spring Boot 2.1、MyBatis、Shiro、MySQL 8、JDK 8
- 前端：Vue 2、Vuex、Vue Router、Element UI 2.15
- 部署：本机 MySQL + 编译 jar + nginx HTTPS（macOS 原生，不使用 Docker）

## 本地部署

```bash
cd <项目根目录>

./deploy/start.sh          # 启动后端 + nginx
./deploy/status.sh         # 查看状态与访问地址
./deploy/stop.sh           # 停止服务
./deploy/nginx.sh status   # nginx/HTTPS 状态
```

- 部署细节、账号、证书、内网访问：[deploy/README.md](deploy/README.md)
- 前端构建：`./deploy/build-frontend.sh`（Node 12）
- 后端构建：`./deploy/build-backend.sh`（JDK 8 + Maven）

## 文档

- [业务流程与单元测试](Doc/业务流程与单元测试.md)
- [初始数据与模板体系](Doc/初始数据与模板体系.md)
- [代码分析与二次开发指南](Doc/代码分析与二次开发指南.md)
- [扫码登记与大屏叫号](Doc/扫码登记与大屏叫号.md)
- [安全与对外连接审查报告](Doc/安全与对外连接审查报告.md)
- [运维诊断工具](Doc/运维诊断工具.md)
- [品牌视觉源文件](Doc/brand/README.md)

## 源码结构

```
Code/medical2.0/
  back/    Spring Boot 后端
  client/  Vue2 前端
deploy/    本机部署脚本与 nginx 配置
DB/        演示数据库基线
Doc/       业务、开发、安全与品牌文档
```

## 部署方式

| 模式 | 适用 | 入口 |
| --- | --- | --- |
| macOS 本机 | 诊所内网一体机（Homebrew MySQL + 本机 nginx） | [deploy/README.md](deploy/README.md) |
| 腾讯云轻量 2C2G | 公网/多终端/扫码登记/大屏叫号（Ubuntu 22.04） | [deploy/linux/README.md](deploy/linux/README.md) |

腾讯云模式在 Mac 上执行 `./deploy/package-release.sh --build` 生成发布包，上传到轻量服务器后执行
`sudo ./deploy/install.sh --domain <域名>`；服务器只装 JRE8 / MySQL / nginx，不需要 Maven/Node。

## 许可

请阅读仓库根目录的 `LICENSE` 与 `Code/medical2.0/LICENSE`。二次分发时请保留许可证与第三方许可声明。
