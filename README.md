<p align="center">
  <h1 align="center">供应链协同采购平台</h1>
  <p align="center">
    <strong>Supply Chain Collaborative Procurement Platform</strong>
  </p>
  <p align="center">
    <a href="#-交流反馈">联系</a> •
    <a href="#-在线体验">体验</a> •
    <a href="#-功能特性">功能</a> •
    <a href="#-技术栈">技术栈</a> •
    <a href="#-项目结构">结构</a> •
    <a href="#-快速开始">部署</a> •
    <a href="#-后续规划">规划</a> •
    <a href="#-项目预览">预览</a>
  </p>
</p>

---

基于 Java 17 + Spring Boot 3 + Vue 3 构建的企业级供应链协同采购平台，包含后端服务、PC 管理后台，以及面向门店和供应商的双角色小程序。覆盖“门店要货 → 总部审核 → 需求汇总 → 询价报价 → 采购下单 → 配货发货 → 门店收货 → 异常处理”的完整采购协同流程，并把采购末端落到门店仓：收货确认自动生成入库单，门店库存与库存流水逐笔可查。适用于零售、餐饮、制造等有多门店采购与库存台账需求的场景。

> 业务流程：门店要货 → 总部审核 → 需求汇总 → 询价/报价 → 采购下单 → 配货发货（直配/集采） → 门店收货（确认后自动入库） → 异常处理

> **⚠️ 项目状态**：核心功能已实现并跑通，部分功能持续迭代优化中。欢迎 Star ⭐ 关注更新，也期待你的反馈和贡献。

---

## 📮 交流反馈

如需技术交流或试用咨询，请添加微信 `mtools123`（备注：供应链项目）

![微信二维码](docs/screenshots/wechat-qr.png)

---

## 🌐 在线体验

### 管理后台（PC端）

🔗 访问地址：[https://scm.yuntongsoft.cn](https://scm.yuntongsoft.cn)

| 角色 | 账号 | 密码 |
|------|------|------|
| 管理员 | admin | admin123 |

### 供应商 & 门店入口（移动端）

🔗 访问地址：[https://app.yuntongsoft.cn](https://app.yuntongsoft.cn) ｜ 扫码直达 ↓

![APP应用](docs/screenshots/app-qrcode.png)

| 角色 | 账号 | 密码 |
|------|------|------|
| 门店 | DEMO_RT01 | 123456 |
| 供应商 | 13905341001 | 123456 |

> 💡 **提示**：演示数据会定期重置，请放心操作。微信内如无法直接打开链接，请点击右上角「⋯」→「在浏览器中打开」。
>
> 本地导入 `supply-chain-backend/sql/supply_chain.sql` 后，内置账号为：门店 `store_bj_cy / admin123`、供应商 `supp_xinyuan / admin123`、后台管理员 `admin / admin123`。

---

## ✨ 功能特性

### 总部管理后台
- **数据看板** — 采购统计卡片、待处理事项、金额趋势与品类分布
- **要货审核** — 单条/批量审核与驳回，驳回需填写原因并保留审核日志；支持按商品智能汇总多门店需求、导入 Excel 要货数据
- **询价管理** — 基于需求汇总自动发起、手工新建或直接询价，可调整参与供应商并跟踪报价进度
- **报价对比** — 按价格、可供数量、供货周期、质保、配送方式、售后承诺等维度对比，支持分店分配、采购价维护与历史报价查询
- **采购下单** — 选中报价后生成采购单，支持预编辑和异常标记
- **履约跟踪** — 跟踪配货、发货、门店收货到完结的全过程，查看各门店收货进度
- **异常管理** — 覆盖逾期未配货/未发货、数量差异、质量问题等场景，支持总部标记处理与供应商在线响应
- **门店仓储** — 门店仓库存、入库单、出库单、盘点单、调拨单与库存流水查询；入库单由门店收货确认自动生成；出库单覆盖报损、领用、退供、其他出库，门店发起或总部代登记，总部审核通过后扣减库存，退供按采购明细校验可退量；盘点单按抽盘登记实盘数量，审核通过时以当时库存重算差异并生成盘盈入库/盘亏出库流水；调拨单在审核通过时成对生成调拨出库（类型 `9`）与调拨入库（类型 `4`），调入仓待收货期间计入在途占用，确认收货后解锁
- **数据报表** — 门店多维分析、采购品类分析、供应商绩效分析（中标率、履约表现），支持导出
- **基础档案** — 商品与分类、供应商绑定、门店档案、门店与供应商账号管理
- **供应商管理** — 入驻审核、绑定商品、报价与订单记录、中标率与履约评分
- **系统管理** — 用户、角色、菜单、数据字典、系统参数、操作日志、消息配置与文件管理

### 门店端（小程序）
- **新建要货单** — 按商品分类选品，填写数量、期望到货时间和紧急程度
- **要货进度** — 要货单列表与详情、状态筛选、撤回待审核单据、查看驳回原因与采购进度
- **收货确认** — 待收货与历史记录、按实收数量确认、支持部分收货，确认后自动生成入库单并入门店仓库存
- **收货异常上报** — 数量差异、质量问题时提交异常并上传图片/视频材料
- **门店库存** — 在库商品数量与库存流水，按商品名称/编码搜索
- **入库单** — 收货确认自动生成的入库单，按入库单号或来源单号回查
- **出库申请** — 报损、领用、其他出库由门店发起，总部审核通过后扣减库存
- **门店盘点** — 按本店在库商品登记实盘数量发起抽盘，查看差异与审核结果，待审核单据可撤回
- **门店调拨** — 选择调入门店与商品发起门店间调拨，总部审核通过后调出仓扣减、调入仓待收货；调入店在详情页确认收货后解除在途占用
- **消息与设置** — 通知提醒、个人中心、修改密码、协议与隐私政策

### 供应商端（小程序）
- **询价中心** — 待报价、已报价、已中标、未中标统计与询价列表
- **报价填报** — 填写单价、可供数量、供货周期、质保、配送方式与售后说明，支持材料上传和撤回报价
- **履约管理** — 待配货/待发货任务、配货登记、按直配或集采集配模式登记发货与物流信息
- **异常响应** — 查看门店或总部提交的异常并在线反馈处理结果
- **消息与设置** — 通知提醒、个人中心、修改密码、协议与隐私政策

---

## 🛠 技术栈

### 后端
| 技术 | 版本 | 说明 |
|------|------|------|
| Java | 17 | LTS 版本 |
| Spring Boot | 3.2.2 | 企业级框架 |
| MyBatis Plus | 3.5.5 | 增强 ORM |
| Sa-Token | 1.37.0 | 权限认证 |
| Knife4j | 4.5.0 | API 文档 |
| MySQL | 8.0+ | 关系型数据库 |
| Hutool | 5.8.44 | 工具类库 |
| Apache POI | 5.2.5 | Excel 导入导出 |
| X-File-Storage | 2.0.0 | 文件存储 |

### 管理后台前端
| 技术 | 版本 | 说明 |
|------|------|------|
| Vue | 3.4.21 | 组合式 API |
| TypeScript | 5.4 | 类型安全 |
| Element Plus | 2.6.1 | UI 组件库 |
| Vite | 5.2 | 构建工具 |
| Pinia | 2.1.7 | 状态管理 |
| Vue Router | 4.3 | 路由管理 |
| ECharts | 5.5.0 | 数据可视化 |
| xlsx | 0.18.5 | Excel 导入导出 |

### 移动端
| 技术 | 说明 |
|------|------|
| UniApp（Vue 3） | 跨平台开发框架 |
| 微信小程序 / H5 / App | 目标平台 |

---

## 📁 项目结构

```
supply-chain/
├── supply-chain-backend/                # 后端服务（Spring Boot）
│   ├── src/main/java/com/supplychain/
│   │   ├── common/                      # 公共能力：注解、切面、配置、常量、枚举、异常、工具
│   │   └── module/                      # 业务模块
│   │       ├── dashboard/               # 数据看板
│   │       ├── dict/                    # 数据字典
│   │       ├── file/                    # 文件管理
│   │       ├── inquiry/                 # 询价与报价
│   │       ├── product/                 # 商品管理
│   │       ├── purchase/                # 采购下单、履约跟踪、异常处理
│   │       ├── report/                  # 报表统计
│   │       ├── store/                   # 门店要货与收货
│   │       ├── supplier/                # 供应商管理
│   │       ├── system/                  # 用户、角色、菜单、通知、日志
│   │       └── wms/                     # 门店仓储：门店仓、出入库单、盘点单、调拨单、库存与库存流水
│   ├── src/main/resources/              # 配置文件
│   ├── sql/                             # 数据库脚本（初始化 + 升级迁移）
│   ├── Dockerfile                       # 后端镜像构建
│   ├── docker-compose.yml               # 容器编排
│   └── pom.xml
├── supply-chain-admin/                  # 管理后台（Vue 3）
│   ├── src/
│   │   ├── api/                         # 接口请求
│   │   ├── components/                  # 公共组件
│   │   ├── directives/                  # 权限指令
│   │   ├── layout/                      # 布局组件
│   │   ├── router/                      # 路由配置
│   │   ├── store/                       # 状态管理
│   │   ├── styles/                      # 全局样式
│   │   ├── types/                       # TypeScript 类型
│   │   ├── utils/                       # 工具函数
│   │   └── views/                       # 页面视图（看板、要货、询价、采购、供应商、仓储、系统管理等）
│   ├── package.json
│   └── vite.config.ts
├── supply-chain-app/                    # 微信小程序（UniApp）
│   ├── components/                      # 公共组件（自定义 TabBar、空状态）
│   ├── pages/
│   │   ├── login/                       # 登录、协议签署
│   │   ├── store/                       # 门店端
│   │   │   ├── index/                   # 首页
│   │   │   ├── inquiry/                 # 要货单：新建、列表、详情、采购进度、消息
│   │   │   ├── receipt/                 # 收货确认
│   │   │   ├── inventory/               # 门店库存：在库商品与库存流水
│   │   │   ├── inbound/                 # 入库单：列表与详情
│   │   │   ├── outbound/                # 出库单：列表、发起申请与详情
│   │   │   ├── stocktake/               # 盘点单：列表、发起抽盘与详情
│   │   │   ├── transfer/                # 调拨单：列表、发起调拨、详情与确认收货
│   │   │   └── mine/                    # 个人中心、异常上报、设置
│   │   └── supplier/                    # 供应商端
│   │       ├── inquiry/                 # 询价中心
│   │       ├── quote/                   # 报价填报
│   │       ├── fulfillment/             # 履约管理（配货、发货、异常）
│   │       ├── shipping/                # 发货登记
│   │       ├── notification/            # 消息通知
│   │       └── profile/                 # 个人中心、设置
│   ├── utils/                           # 请求封装、登录态、字典、状态映射等
│   ├── manifest.json
│   └── pages.json
├── docs/                                # 文档 & 截图
└── pom.xml                              # Maven 父工程
```

---

## 🚀 快速开始

### 环境要求

- JDK 17+
- Node.js 18+
- MySQL 8.0+
- Maven 3.8+
- pnpm（推荐）或 npm
- HBuilderX（运行微信小程序）

### 方式一：本地开发（推荐）

**1. 初始化数据库**

```bash
# 创建数据库（脚本本身不包含建库语句）
mysql -u root -p -e "CREATE DATABASE IF NOT EXISTS gitee_supply_chain DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;"

# 导入初始化脚本
mysql -u root -p gitee_supply_chain < supply-chain-backend/sql/supply_chain.sql
```

> 初始化脚本尚未包含门店仓储（`wms_`）表与菜单，导入后需再依次执行 `supply-chain-backend/sql/upgrade_2026_11_wms.sql`（一期：入库单与库存）、`supply-chain-backend/sql/upgrade_2026_11_19_wms_outbound.sql`（二期：出库单）、`supply-chain-backend/sql/upgrade_2026_11_21_wms_stocktake.sql`（三期：盘点单）和 `supply-chain-backend/sql/upgrade_2026_11_23_wms_transfer.sql`（四期：调拨单）。已有旧库升级时，按需执行 `supply-chain-backend/sql/upgrade_flow_2026_11_01.sql` 和 `supply-chain-backend/sql/upgrade_menu_2026_11_01.sql`（以上脚本均幂等，可重复执行）。

**2. 启动后端**

```bash
cd supply-chain-backend

# 数据库连接在 src/main/resources/application-dev.yml 中配置
mvn clean package -DskipTests
java -jar target/supply-chain-backend.jar
```

- 默认启用 `dev` 配置，数据库为 `gitee_supply_chain`
- 服务端口为 `8081`，API 文档：`http://localhost:8081/doc.html`
- 生产环境启动时追加 `--spring.profiles.active=prod`

**3. 启动管理后台**

```bash
cd supply-chain-admin
pnpm install
pnpm dev
```

访问 `http://localhost:3000`。开发代理已在 `vite.config.ts` 中指向 `http://localhost:8081`，后端端口不同时修改该处即可。

**4. 启动微信小程序**

使用 HBuilderX 打开 `supply-chain-app`，运行到微信小程序模拟器。后端地址配置在 `supply-chain-app/utils/request.js` 的 `apiBaseUrl`，请改为实际可访问的地址；本地调试可在微信开发者工具中勾选「不校验合法域名」，正式发布需在微信公众平台配置 request 合法域名。

### 方式二：Docker Compose（可选）

仓库提供 `supply-chain-backend/Dockerfile` 与 `docker-compose.yml` 作为容器化参考，使用前需按实际环境补齐：

- 准备 `.env`，配置 `MYSQL_ROOT_PASSWORD`、`MYSQL_DATABASE`、`SPRING_DATASOURCE_URL/USERNAME/PASSWORD`
- 将初始化 SQL 放到 `supply-chain-backend/sql/init.sql`
- 后端实际端口为 `8081`，需将 compose 中的 `8080:8080` 调整为 `8081:8081`

```bash
cd supply-chain-backend
docker compose up -d --build
```

---

## 📷 项目预览

### 管理后台

| 管理登录 | 要货审核 |
|:---:|:---:|
| ![管理登录](docs/screenshots/管理登录.png) | ![要货审核](docs/screenshots/要货审核.png) |

| 询价管理 | 询价对比 |
|:---:|:---:|
| ![询价管理](docs/screenshots/询价管理.png) | ![询价对比](docs/screenshots/询价对比.png) |

| 采购履约 | 异常处理 |
|:---:|:---:|
| ![采购履约](docs/screenshots/采购履约.png) | ![异常处理](docs/screenshots/异常处理.png) |

| 商品管理 | |
|:---:|:---:|
| ![商品管理](docs/screenshots/商品管理.png) | |

### 微信小程序/H5（供应商/门店端）

| 登录 | 供应商询价 |
|:---:|:---:|
| ![登录](docs/screenshots/登录.png) | ![供应商询价](docs/screenshots/供应商询价.png) |
| 门店要货 | |
|:---:|:---:|
| ![门店要货](docs/screenshots/门店要货.png) | |

---

## 🗺 后续规划

门店仓储已推进到四期：一期打通“门店收货确认 → 自动生成入库单 → 计入门店仓库存 → 逐笔库存流水”，二期在其上新增出库单——报损、领用、退供、其他出库由门店发起或总部代登记，总部审核通过的同一事务里逐条扣减库存并写流水，任一商品数量不足整笔拦截、单据留在待审核；三期再新增盘点单——门店或总部代登记实盘数量发起抽盘，总部审核通过的同一事务里以审核时点的实时库存重算差异，正向写盘盈入库、负向写盘亏出库流水，零差异行不动库存，盘亏数量不足整笔回滚；四期新增调拨单——门店发起或总部代登记门店间调拨，审核通过的同一事务里调出仓扣减并写调拨出库流水（类型 `9`）、调入仓增加并写调拨入库流水（类型 `4`），同时在调入仓锁在途占用并成对生成已出库出库单与待收货入库单，调入店确认收货只解锁在途占用。库存粒度仍是门店仓 + 商品，不含批次与库位。后续按单据类型分期推进：

- **全盘盘点** — 盘点类型 `0-全盘` 已预留码值，发起入口按 `requireInitiable` 拦住，待整店清点与漏盘兜底规则确定后开放
- **单据作废冲销** — 入库单作废按“入库作废回滚”（类型 `13`）、出库单作废按“出库作废回滚”（类型 `14`）反向冲销流水；当前入库、出库、盘点单据的作废都只作用于待审核单据，类型 `14` 已占位但尚未写入
- **库存成本** — `wms_inventory.unit_cost` 落账后用于损耗核算与毛利分析

各期沿用一期固化的不变量：库存行数量等于该仓库该商品的库存流水之和；入库量 = 实收 − 破损；库存变动只有单一写入口；入库单靠来源唯一索引去重，出库单、盘点单与调拨单靠状态的原子更新防止重复改账；盘点单登记时的账面快照只用于展示，改账一律以审核时刻的实时库存为准。四期引入的 `wms_inventory.locked_qty` 只承载在途占用、不参与流水，可用量 = 数量 − 在途占用；出库扣减、调拨登记与盘点账面基准都按可用量校验，同一调拨单两侧凭证各只生成一次。

---

## 📄 开源协议

本项目基于 [Apache License 2.0](LICENSE) 开源。
