# 开源多门店采购协同 + 门店仓两本流水｜AI 只起草不提交
 <p align="center">
    <a href="https://atomgit.com/Liushengdong123/supply-chain"><img alt="AtomGit Star" src="https://atomgit.com/Liushengdong123/supply-chain/star/badge.svg"></a>
    <a href="https://atomgit.com/Liushengdong123/supply-chain"><img alt="AtomGit Fork" src="https://atomgit.com/Liushengdong123/supply-chain/fork/badge.svg"></a>
    <a href="https://atomgit.com/Liushengdong123/supply-chain"><img alt="AtomGit Download" src="https://atomgit.com/Liushengdong123/supply-chain/download/badge.svg"></a>
</p>
服务有多家门店、总部统一采购的连锁：门店要货、需求汇总、询价报价、采购下单、配货发货、收货与异常是一条链路；门店仓的入库、出库、盘点、调拨、库存流水与成本，销售和退货毛利，采购产生的应付与结算，都落在这条链路后面。后端是 Spring Boot 3 单体，前端有 Vue 3 管理后台和门店端、供应商端两个 uni-app 小程序。

采购、仓储、销售三段，加库存和应付两本流水，就是它的全部范围：库存粒度到门店仓、商品和系统生成的批次，批次带生产日期与有效期，出库按先到期先出，不做库位和货架；资金只到应付，没有总账凭证、没有应收、没有生产计划。

所谓协同，是门店在小程序提要货、供应商在小程序报价回单，不是总部一个人替两端录单。两本流水都只增不改，余额不落在字段上，读的时候现算，那几条规矩由构建期检查守着，见下一节。AI 挂在登记过的 14 个环节上，只起草不提交，开关关掉业务链路照旧。

| 应付台账 | 补货建议 | 询价对比 |
|:--:|:--:|:--:|
| ![应付台账](docs/screenshots/应付台账.png) | ![补货建议](docs/screenshots/补货建议.png) | ![询价对比](docs/screenshots/询价对比.png) |

[![CI](https://github.com/yuntongsoft/supply-chain/actions/workflows/ci.yml/badge.svg)](https://github.com/yuntongsoft/supply-chain/actions/workflows/ci.yml)

## 账是怎么做的

同类系统大多把余额存在单据和库存表上，界面对字段做加减。这里反过来，余额是流水的结果：

- 库存：`wms_inventory.quantity` 恒等于该仓库该商品全部 `wms_inventory_log.change_qty` 之和。入库、出库、盘点、调拨、销售、退货都只经 `InventoryMovementSupport` 改库存，作废写一条反向流水，不删历史行。
- 应付：`ledger_entry` 记下下单承诺、收货、退供、折让、发票、付款六类事件，行只增不改（唯一的例外是下单承诺可以整行重述金额）。库里没有余额列，未开票、未付款和账龄都是读取时按分录算出来的投影，账龄要满足「未到期 + 四个逾期桶 − 超付 = 未付」。

光把规矩写在注释里等于没写，下一个人不知道。所以这几条另有构建期拦截：

| 检查 | 拦住什么 |
| --- | --- |
| `LedgerWriteAccessScanTest` | 扫全部源码和 Mapper XML：台账的写调用只允许出现在 `LedgerSupport` 里，`LedgerEntryMapper` 不允许出 finance 模块 |
| `LedgerSqlParityTest` | XML 里每条语句对回 Mapper 方法、别名对回 DTO 字段、状态字面量对回枚举、余额阈值对回 `LedgerSupport.OPEN_UNIT` |
| `AdminEndpointPermissionScanTest` | 管理端写接口漏挂 `@SaCheckPermission` |
| `MoneyPrecisionScanTest` | 单价 4 位、金额 2 位、数量 2 位的列口径被写歪，直接解析 `sql/` 下的建表语句 |

四个检查都带「扫不到东西就算失败」的反向断言，不会因为目录改动而悄悄变成恒真。当前 836 个用例全绿，跑法见下面「快速开始」。

表关系、字段含义和完整不变式在 [docs/database-design.md](docs/database-design.md)。

## 在线体验（注：服务器资源有限，开源版可基于演示版看最终效果）

### 管理后台（PC 端）

https://scm.yuntongsoft.cn

| 角色 | 账号 | 密码 |
| --- | --- | --- |
| 管理员 | admin | admin123 |

### 门店端与供应商端（手机）

两端共用这一个入口，登录后按账号落到各自的界面：

![门店端与供应商端入口](docs/screenshots/app-qrcode.png)

| 角色 | 账号 | 密码 |
| --- | --- | --- |
| 门店 | DEMO_RT01 | 123456 |
| 供应商 | 13905341001 | 123456 |

### 连锁餐饮供应链平台（PC 端）
https://catering.scm.yuntongsoft.cn

| 角色 | 账号 | 密码 |
| --- | --- | --- |
| 管理员 | admin | 123456 |

线上演示跑的是功能更多的一个构建，界面品牌显示为「店采销」，和仓库名不同；上面的口令也与仓库种子不一致。本地导入 `supply-chain-backend/sql/supply_chain.sql` 之后是另外三个账号：后台 `admin`、门店 `store_bj_cy`、供应商 `supp_xinyuan`，口令统一 `123456`。演示数据会定期重置。

## 快速开始

### 环境

JDK 17、Maven 3.8+、MySQL 8.0.13+（迁移脚本用了函数索引）、Redis 6+、Node 18+ 与 pnpm。跑小程序需要 HBuilderX。

### 建库

```bash
mysql -u root -p -e "CREATE DATABASE IF NOT EXISTS gitee_supply_chain DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;"
```

然后按文件名顺序执行 `supply-chain-backend/sql/` 下的脚本：先基线 `supply_chain.sql`，再 19 个日期迁移（覆盖仓储、销售、成本、AI、直采、金额精度、往来台账、批次与临期预警）。每个脚本都能重复执行，开头有一段依赖自检，缺前置数据时会明确说先跑哪个。各期改了什么见 [CHANGELOG.md](CHANGELOG.md)。

数据库账号密码不进仓库，启动前用环境变量给：

```bash
export SPRING_DATASOURCE_USERNAME=root
export SPRING_DATASOURCE_PASSWORD=你的数据库密码
```

### 起服务

```bash
docker run -d --name supply-chain-redis -p 6379:6379 redis:7-alpine

cd supply-chain-backend
mvn clean package
java -jar target/supply-chain-backend.jar

cd ../supply-chain-admin
pnpm install && pnpm dev
```

后端默认 `dev` 配置、端口 8081，接口文档 http://localhost:8081/doc.html ；管理后台 http://localhost:3000 ，Vite 已把 `/api` 代理过去。小程序用 HBuilderX 打开 `supply-chain-app` 运行到微信模拟器，后端地址由 `VITE_API_BASE_URL` 注入，本地调试可在开发者工具里勾掉域名校验。

Redis 连不上后端直接启动失败，登录态会话和分布式锁都在那里，键统一带 `supply-chain:satoken:` 前缀，本机共用一个 Redis 也不会跟别的项目撞。

### Docker

根目录 `docker-compose.yml` 用 `include` 引入 `supply-chain-backend/docker-compose.yml`，需要 Compose v2.20+。

```bash
cp supply-chain-backend/.env.example supply-chain-backend/.env   # 填实际值
docker compose up -d --build
```

MySQL 卷为空时会自动按顺序执行上面那 20 个脚本，不用手工导入。`.env` 里 `SPRING_DATASOURCE_URL` 的主机名必须是 `mysql`，`FILE_ACCESS_SECRET` 不足 32 字节后端会拒绝启动，`AI_CREDENTIAL_KEY` 可以留空。已有数据卷要升级就手工补跑新增的迁移。变量清单见 `supply-chain-backend/.env.example`。

## 功能

### 管理后台

- 数据看板：卡片按采购待办、仓储积压、销售毛利三组排，每张卡片和每行待办点进去都是同一个筛选，数字与列表同源
- 要货审核：单条与批量，驳回必填原因，弹窗里先给数量、重复、库存覆盖、紧急度四项信号
- 补货建议：按门店与商品测算净销量、可用库存、待到货与供货周期，可忽略并进入冷却期，门店端建要货单时按建议填充
- 询价与报价对比：需求汇总后自动发起或手工建，按价格、可供量、供货周期、质保、配送、售后等维度对比定标
- 采购下单：询价定标、直接询价、总部直采三条入口。直采单提交即待审核并占用需求，审核通过才生成配货任务，待审核阶段可以整单改供应商和数量
- 履约与异常：配货、发货、收货、完结全程可查，逾期与数量差异走异常单，总部和供应商在线往来
- 门店仓储：入库、出库、盘点（抽盘和全盘）、调拨、库存流水、库存成本，库存按批次记生产日期、有效期与来源供应商，出库按先到期先出，临期预警单列一页；作废按反向流水冲销并回到原批次
- 销售与毛利：总部代录或按外部单号导入，退货挂原销售明细按累计可退量校验，毛利按门店与商品汇总
- 应付与结算：应付台账、账龄、发票与付款登记、供应商对账单，对账单可导出 Excel
- 报表：门店分析、品类分析、供应商绩效、运营周报
- 系统管理：用户、角色、菜单、字典、参数、操作日志、文件、AI 模型与调用记录

### 门店端小程序

工作台待办（做完即清零）、新建要货、按建议填充、要货进度与驳回原因、收货确认（自动生成入库单）、异常上报、门店库存（按批次显示效期）与流水、入库单、出库申请、抽盘与全盘、门店间调拨、销售登记与作废、消息中心。

### 供应商端小程序

询价中心、报价填报（单价和可供量可拍照、PDF 或 Excel 由服务端读入后回填）、配货与发货登记、异常响应、消息中心。

门店端不下发成本、进价和毛利，供应商端只看自己的单据。

## 界面

### 管理后台

首屏三张之外的主要页面：

| 要货审核 | 采购履约 | 门店库存 |
|:--:|:--:|:--:|
| ![要货审核](docs/screenshots/要货审核.png) | ![采购履约](docs/screenshots/采购履约.png) | ![门店库存](docs/screenshots/门店库存.png) |

| 销售单 | 毛利分析 | 异常处理 |
|:--:|:--:|:--:|
| ![销售单](docs/screenshots/销售单.png) | ![毛利分析](docs/screenshots/毛利分析.png) | ![异常处理](docs/screenshots/异常处理.png) |

### 门店端与供应商端

| 登录 | 门店要货 | 供应商询价 |
|:--:|:--:|:--:|
| ![登录](docs/screenshots/登录.png) | ![门店要货](docs/screenshots/门店要货.png) | ![供应商询价](docs/screenshots/供应商询价.png) |

## 架构

```mermaid
flowchart TB
    admin["管理后台 Vue 3"]
    store["门店端小程序"]
    supplier["供应商端小程序"]
    auth(["Sa-Token：前缀决定账号来源"])

    subgraph backend["Spring Boot 3 单体 · 13 个业务模块"]
        direction TB
        biz["purchase · inquiry · wms · sales<br/>finance · report · product · store …"]
        inv["InventoryMovementSupport"]
        led["LedgerSupport"]
        biz --> inv
        biz --> led
    end

    db[("MySQL 8<br/>库存 + 库存流水 + 往来台账")]
    cache[("Redis<br/>会话 · 分布式锁")]
    aigw["common/ai 网关<br/>脱敏分级 · 独立线程池"]
    model["模型（可选）"]

    admin -->|"/api/admin"| auth
    store -->|"/api/store"| auth
    supplier -->|"/api/supplier"| auth
    auth --> biz
    biz --> db
    inv --> db
    led --> db
    auth -.-> cache
    biz -.-> aigw -.-> model
```

三类客户端共用一个后端，前缀决定账号来源，门店与供应商的 Token 调不动 `/api/admin/**`。业务 Service 不直接改库存表、不直接写台账行，两边各只有一个写入口。AI 那一层是可选的：出网只收在 `common/ai`，没有可用模型或开关关闭时不发起任何调用，业务链路照常走完。

## 技术栈

| 后端 | 版本 | | 管理后台 | 版本 |
| --- | --- | --- | --- | --- |
| Java | 17 | | Vue | 3.4 |
| Spring Boot | 3.5.16 | | TypeScript | 5.4 |
| MyBatis Plus | 3.5.9 | | Element Plus | 2.6 |
| Sa-Token | 1.46.0 | | Vite | 5.2 |
| Springdoc / Knife4j | 2.8.17 / 4.5.0 | | Pinia / Vue Router | 2.1 / 4.3 |
| Redisson | 3.50.0 | | ECharts | 5.5 |
| Hutool / Apache POI | 5.8.44 / 5.2.5 | | xlsx | 0.18 |
| PDFBox / X-File-Storage | 3.0.1 / 2.0.0 | | | |

小程序是 uni-app（Vue 3），出微信小程序、H5 和 App。依赖版本统一在根 `pom.xml` 管理。

## 目录结构

```
supply-chain/
├── docker-compose.yml              # 一键启动入口
├── supply-chain-backend/
│   ├── src/main/java/com/supplychain/
│   │   ├── common/                 # 统一返回、异常、日志、锁、工具
│   │   │   └── ai/                 # 模型调用网关、脱敏、密钥、任务台账
│   │   └── module/                 # 13 个业务模块
│   │       ├── purchase/           # 要货、询价、下单、履约、异常、补货建议
│   │       ├── wms/                # 门店仓、出入库、盘点、调拨、库存、成本
│   │       ├── sales/              # 销售、退货、毛利
│   │       ├── finance/            # 往来台账、结算单、对账单
│   │       └── ...                 # dashboard dict file inquiry product report store supplier system
│   ├── src/main/resources/mapper/  # 复杂 SQL
│   └── sql/                        # 基线与 19 个迁移
├── supply-chain-admin/             # Vue 3 管理后台
│   └── src/views/                  # 按业务域分目录
├── supply-chain-app/               # 小程序
│   └── pages/store/ pages/supplier/
└── docs/                           # 库表设计与截图
```

后端按 `controller/admin|store|supplier` → `service` → `mapper` 分层，请求入参用 VO、响应出参用 DTO，entity 不直接出前端。

## AI 辅助

链路上登记了 14 个环节，10 个会调用模型，4 个是纯规则算出来的，没有模型也照常出结果。四条约束贯穿始终：

- 业务代码不直接持有 `HttpClient`，出网收在 `common/ai` 一个包里，调用前先过脱敏，姓名手机号这类个人信息永不进 prompt；
- 是否调用模型由一个数据库开关决定，关掉之后所有入口不再渲染、不发起任何调用，业务链路照旧，没有任何环节把「先开 AI」做成提交或审核的前置条件；
- AI 只起草，人点「填入」后仍走原有保存与审核接口，不直接写库、不碰库存写入口，也不在审核事务内调用模型；
- 采纳与修改按结构化数据回查实际单据算得出来，不是靠「用户改过没有」的标记列。

每个环节出现在哪个页面、上送哪些字段、结论怎么来，见 [docs/ai-tasks.md](docs/ai-tasks.md)。

## 不做的事

- 不做多租户。系统是单组织多角色，数据边界靠门店、供应商和单据绑定。
- 不做库位与货架管理；批次号由系统按入库单生成，不支持手工维护、拆批或并批。
- 资金只到应付方向：台账、发票付款登记、对账单。不做总账凭证、不做应收、不做生产计划。
- 不接 Actuator、指标、APM、traceId 和告警。这类系统按私有化低流量部署，运维监控留给外部。
- 不引 Spring AI、向量库、工作流引擎和 Agent 编排框架。

## 后续

- 收款对账：接入待收款数据后与销售单核对实收和差异

逐期的改动记录在 [CHANGELOG.md](CHANGELOG.md)。

## 参与贡献

Bug 和需求请开 Issue，带上复现步骤、日志或截图；改代码之前先开一个 Issue 对齐方案，PR 保持单一主题。门禁命令和代码约定见 [CONTRIBUTING.md](CONTRIBUTING.md)，CI 跑在 GitHub 镜像仓的 Actions 上，Gitee 侧的推送会同步过去。安全漏洞请不要开公开 Issue，按 [SECURITY.md](SECURITY.md) 私下发我。

文档、截图、演示数据的改进同样欢迎。觉得有用的话欢迎 Star。

## 许可

Apache License 2.0，详见 [LICENSE](LICENSE)。

## 安装包与技术支持

不想自己配 JDK、MySQL 和 Redis 的话，有一个带完整运行环境的 Windows 安装包，功能比仓库版本多一些，数据留在本机：https://www.yuntongsoft.cn/?utm_source=gitee&utm_medium=readme&utm_campaign=install

技术交流可加微信 `mtools123`（备注供应链项目）。

![微信二维码](docs/screenshots/wechat-qr.png)
