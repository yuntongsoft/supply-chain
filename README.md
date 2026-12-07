<p align="center">
  <h1 align="center">轻量级 ERP · AI 辅助提效平台</h1>
  <p align="center">
    <strong>Open-Source Lightweight ERP with AI-Assisted Workflows</strong>
  </p>
  <p align="center">
    <a href="#-快速开始">快速开始</a> •
    <a href="#-在线体验">在线体验</a> •
    <a href="#-功能特性">功能</a> •
    <a href="#-技术栈">技术栈</a> •
    <a href="#-系统架构">架构</a> •
    <a href="#-项目结构">结构</a> •
    <a href="#-项目预览">预览</a> •
    <a href="#安装包与技术支持">安装包</a>
  </p>
</p>

<p align="center">
  <a href="https://github.com/yuntongsoft/supply-chain/actions/workflows/ci.yml"><img src="https://github.com/yuntongsoft/supply-chain/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
</p>

---

基于 Java 17 + Spring Boot 3 + Vue 3 的开源轻量级 ERP，面向有多门店采购、门店仓库存与销售核算需求的企业，包含后端服务、PC 管理后台，以及门店端与供应商端小程序。

系统把“门店要货 → 总部审核 → 需求汇总 → 询价报价 → 采购下单 → 配货发货 → 门店收货 → 异常处理”串成一条链路；收货确认后自动生成门店仓入库单，后续出库、盘点、调拨、销售与毛利都在同一套库存流水上记录。采购、仓储、销售三段共用一本台账，模块只铺这三段，「轻量级」就是这个意思。

**解决的问题**

- 通用 ERP 对多门店连锁过重：实施要顾问，批次、库位、生产、财务模块大多空转，日常只用它录进销存；
- 采购与门店库存分属两套系统，收货后要手工再录一次入库，账实容易脱节；
- 多门店各记各的库存，流水对不上、作废与冲销没留痕，盘不出差异出在哪一笔；
- 询价、报价、中标、履约和异常处理散落在表格与聊天里，进度不可追溯；
- 门店、供应商、总部之间缺少统一入口，异常只能靠电话沟通；
- 想用 AI 省点手工活，却不知道该从哪个环节下手，更担心数据出网、结论没人复核。

**核心设计**

- **采购结果自动进仓**：收货确认即生成门店仓入库单，出库、盘点、调拨、销售与成本都记在同一套流水上；
- **三方在线协同**：门店小程序要货、收货、盘点、调拨、销售；供应商小程序报价、配货、发货、响应异常；总部后台审核、询价、下单、处理异常；
- **账实可核对**：库存变动只有单一写入口，库存行数量恒等于流水累计；作废与冲销写反向流水，不删除历史；
- **私有化单体部署**：Spring Boot + MySQL + Redis，提供 Dockerfile 与 Docker Compose 参考；单组织多角色，不使用多租户；
- **AI 收在起草位**：唯一外呼入口、数据库开关、模型与密钥管理、脱敏、调用留痕这套基座已落地；业务环节的起草位按阶段接入，AI 只起草不自动提交、不直接写库。

**范围和边界**：核心链路已跑通，提供在线演示环境与初始化脚本，仍在持续迭代；库存粒度是门店仓 + 商品，不含批次与库位，也不含财务核算与生产计划。AI 这一侧现在能验证的是总开关、模型管理、数据脱敏与调用记录，以及采购决策段的评标建议、分店分配与报价识别（本地已跑通从生成到定标、提交的回写）；询价供应商名单与截止日是纯规则结论，补货建议等门店运营段起草位仍在按 [AI 接入分阶段执行计划](docs/ai-integration-plan.md) 接入。仓库名与包名沿用 `supply-chain`、`com.supplychain`，不随定位改动。适合想自建采购协同与门店进销存台账、并愿意按自己流程改造它的团队，不适合需要批次追溯、库位管理、财务总账或 SaaS 多租户的场景。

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
> 演示环境运行的是功能更全的发行版，界面品牌为「店采销…」，与仓库名称不一致属正常。
>
> 本地导入 `supply-chain-backend/sql/supply_chain.sql` 后，内置账号为：门店 `store_bj_cy / 123456`、供应商 `supp_xinyuan / 123456`、后台管理员 `admin / 123456`。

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
- **门店仓储** — 门店仓库存、入库单、出库单、盘点单、调拨单、库存流水与库存成本查询；入库单由门店收货确认自动生成；出库单覆盖报损、领用、退供、其他出库，门店发起或总部代登记，总部审核通过后扣减库存，退供按采购明细校验可退量；盘点单支持全盘与抽盘，抽盘登记实盘数量即待审核，全盘按在库商品生成清单、门店分批清点后提交，漏盘按账面保留，审核通过时均以当时库存重算差异并生成盘盈入库/盘亏出库流水；调拨单在审核通过时成对生成调拨出库（类型 `9`）与调拨入库（类型 `4`），调入仓待收货期间计入在途占用，确认收货后解锁；单据作废一并冲销库存，入库单按合格入库数量写「入库作废回滚」（类型 `13`），已出库的出库单按明细写「出库作废回滚」（类型 `14`）把库存加回；库存单位成本按移动加权平均落账，流水逐笔记录成本单价与成本金额，成本报表给出期末库存金额、期间出入库成本与报损、盘盈亏金额
- **销售管理** — 总部可代门店登记销售单，或按外部单号批量导入；折扣先扣行内再按净额摊整单，提交即扣减门店仓库存并快照出库时点的移动加权成本；退货挂原销售明细，按累计可退量校验并把实收与成本按原价冲减、回补库存；销售与退货作废仅限业务时间为当日或次日，按类型 `14`/`13` 回滚库存；毛利分析按门店与商品汇总销售额、退款、成本快照与退货冲减，算出净销售额、净成本、毛利率
- **数据报表** — 门店多维分析、采购品类分析、供应商绩效分析（中标率、履约表现），支持导出
- **基础档案** — 商品与分类、供应商绑定、门店档案、门店与供应商账号管理
- **供应商管理** — 入驻审核、绑定商品、报价与订单记录、中标率与履约评分
- **系统管理** — 用户、角色、菜单、数据字典、系统参数、操作日志、消息配置与文件管理；AI 能力管理维护总开关、按环节的模型开关与模型列表（新增、启停、设为默认、连通测试），AI 调用记录按环节、发起端、模型、状态回查每一次起草与拦截，时间窗默认最近 7 天、跨度上限 90 天并在页面标注实际统计区间

### 门店端（小程序）
- **新建要货单** — 按商品分类选品，填写数量、期望到货时间和紧急程度
- **要货进度** — 要货单列表与详情、状态筛选、撤回待审核单据、查看驳回原因与采购进度
- **收货确认** — 待收货与历史记录、按实收数量确认、支持部分收货，确认后自动生成入库单并入门店仓库存
- **收货异常上报** — 数量差异、质量问题时提交异常并上传图片/视频材料
- **门店库存** — 在库商品数量与库存流水，按商品名称/编码搜索
- **入库单** — 收货确认自动生成的入库单，按入库单号或来源单号回查
- **出库申请** — 报损、领用、其他出库由门店发起，总部审核通过后扣减库存
- **门店盘点** — 发起抽盘或全盘：抽盘手选差异商品登记实盘数量；全盘按本店在库商品生成清单，可分批量保存、补齐后提交，漏盘按账面保留，并可追加商品做盘盈登记
- **门店调拨** — 选择调入门店与商品发起门店间调拨，总部审核通过后调出仓扣减、调入仓待收货；调入店在详情页确认收货后解除在途占用
- **门店销售** — 手工登记销售单（商品、数量、成交价、业务时间），提交即扣减本店库存；销售单列表与详情、当日与次日窗口内作废；成本与毛利不下发门店端，退货由总部处理
- **消息与设置** — 通知提醒、个人中心、修改密码、协议与隐私政策

### 供应商端（小程序）
- **询价中心** — 待报价、已报价、已中标、未中标统计与询价列表
- **报价填报** — 填写单价、可供数量、供货周期、质保、配送方式与售后说明，支持材料上传和撤回报价
- **履约管理** — 待配货/待发货任务、配货登记、按直配或集采集配模式登记发货与物流信息
- **异常响应** — 查看门店或总部提交的异常并在线反馈处理结果
- **消息与设置** — 通知提醒、个人中心、修改密码、协议与隐私政策

---

## 🤖 AI 辅助

治理基座已落地：调用网关、数据库开关、模型管理、数据脱敏、调用留痕与记录查询，以及上游单据确认后产出下游草稿的串联组件。业务环节的起草位按 [AI 接入分阶段执行计划](docs/ai-integration-plan.md) 的四个阶段推进，采购决策段已全部接入：报价对比里生成评标建议（规则基准 + 模型推荐位次 + 推荐行的分店分配，人工可推翻，按建议定标后这次调用记为已采纳，取消中标退回待采纳）；供应商在小程序上传报价附件即可识别——图片与 PDF 交视觉模型，Excel/CSV 先在服务端本地读格，列名对不齐时才把首行送模型认一次列，回填的单价与数量仍可改，提交后回写采纳、撤回报价退回待采纳；中标确认后自动准备这张单的采购单草稿，预编辑弹窗内人工确认，仍走原有保存接口；询价供应商名单与报价截止日是纯规则结论，不产生模型调用，建单页实时计算。门店运营段的补货建议与收货预填、协同分析段的异常草稿、审批风险摘要与报表问答尚未接入。

**接入方式**：JDK 17 自带 `java.net.http.HttpClient` + Jackson 打 OpenAI 兼容的 `/chat/completions`，唯一入口是 `common/ai/AiGateway`。AI 链路只多一个第三方依赖：PDFBox 3.0.1，把报价 PDF 按页渲染成位图交给视觉模型，不抽文本层。不引 Spring AI、向量库、工作流引擎与 Agent 编排框架。

**开关与密钥**：开闸只有 `sys_config.ai_global_enabled` 一个键，`ai_llm_disabled_tasks` 只能按环节再收、不能反向放开。关闭时不发起任何外呼，三端的入口判定接口一律回未启用，管理端的 AI 入口与依据抽屉不再渲染，库里已存的结论只在出参屏蔽、字节不动。模型由管理端维护，密钥 AES-GCM 加密落库、只写不回显，口令来自环境变量 `AI_CREDENTIAL_KEY`：不配也能启动，本地与内网模型照常可用，保存带密钥的云端模型会被拒。

**脱敏与留痕**：上送前过 `AiDataSanitizer`——个人信息永不进 prompt，价格与成本默认只送本地模型，云端模型要管理员显式上调该模型的敏感级别；出境字段以环节登记的白名单为唯一守点，名单外即剔除并留痕。模型回复复扫一遍，命中个人信息时整条结果丢弃、按失败降级。每次起草、拦截与采纳落一行 `ai_task_log`，外呼在独立线程池 `aiTaskExecutor` 异步执行，业务事务内只排记录，进程中断由定时任务补跑，历史记录按保留期清理。

**边界**：AI 不直接写业务表、不绕过库存唯一写入口，人工确认后仍走原有提交接口；门店端与供应商端不下发模型生成的自由文本理由，只给数量与固定文案，也不开放模型配置入口。

---

## 🛠 技术栈

### 后端
| 技术 | 版本 | 说明 |
|------|------|------|
| Java | 17 | LTS 版本 |
| Spring Boot | 3.5.16 | 企业级框架 |
| MyBatis Plus | 3.5.9 | 增强 ORM |
| Sa-Token | 1.46.0 | 权限认证 · 登录态存 Redis |
| Knife4j | 4.5.0 | API 文档 |
| Springdoc | 2.8.17 | OpenAPI 规范，覆盖 Knife4j 传递的旧版本 |
| MySQL | 8.0.13+ | 关系型数据库 |
| Redisson | 3.50.0 | Redis 分布式锁 |
| Hutool | 5.8.44 | 工具类库 |
| Apache POI | 5.2.5 | Excel 导入导出 |
| Apache PDFBox | 3.0.1 | 报价 PDF 按页渲染成位图，交给视觉模型识别 |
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

## 🏗 系统架构

单体后端 + 三类客户端的私有化部署形态：管理后台、门店端与供应商端共用同一后端，按路由前缀和登录类型隔离数据边界。

```mermaid
flowchart TB
    subgraph client["客户端"]
        admin["管理后台<br/>Vue 3 + Element Plus"]
        store["门店端小程序<br/>uni-app"]
        supplier["供应商端小程序<br/>uni-app"]
    end

    subgraph backend["后端服务 · Spring Boot 3 / JDK 17"]
        gateway["认证与路由隔离<br/>Sa-Token<br/>/api/admin · /api/store · /api/supplier"]
        modules["业务模块<br/>dashboard · dict · file · inquiry · product · purchase<br/>report · sales · store · supplier · system · wms"]
        common["公共能力<br/>统一返回 · 全局异常 · 操作日志 · 参数校验"]
        ai["AI 调用底座<br/>AiGateway · AiDataSanitizer<br/>aiTaskExecutor 异步外呼"]
        scheduler["分布式锁与定时任务<br/>Redisson · 过期询价 / 逾期检查 / 异常升级<br/>AI 串联兜底与记录清理"]
    end

    subgraph storage["数据与存储"]
        mysql[("MySQL 8<br/>业务数据 · 库存台账 · AI 模型与调用记录")]
        redis[("Redis<br/>登录会话 · 分布式锁")]
        file[("文件存储<br/>本地磁盘 / 对象存储")]
    end

    llm["模型服务 · OpenAI 兼容<br/>本地 / 内网 / 云端（可选依赖）"]

    admin -->|HTTP| gateway
    store -->|HTTP| gateway
    supplier -->|HTTP| gateway
    gateway --> modules
    common -.-> modules
    modules -.->|起草与回查| ai
    ai -->|脱敏后调用| llm
    ai --> mysql
    scheduler --> modules
    scheduler -.-> ai
    modules --> mysql
    modules --> file
    gateway --> redis
    scheduler --> redis
```

- **接入层**：三类客户端分别走 `/api/admin`、`/api/store`、`/api/supplier`，Sa-Token 按登录类型隔离；门店与供应商 Token 不能调用管理端接口。
- **业务层**：按业务域分包，统一采用 Controller（admin / store / supplier）→ Service → Mapper 分层，复杂 SQL 放在 `resources/mapper` 下的 XML。
- **公共层**：统一返回、异常处理、权限注解、操作日志等横切能力；库存变动只允许经由 `InventoryMovementSupport` 写入口，保证库存数量与流水累计一致。
- **AI 层**：`common/ai` 收全部出网调用、脱敏判定与记账，业务 Service 不直接持有 `HttpClient`、不读密钥；调用记录写在独立事务里，业务回滚带不走拦截记录，记账失败也不会带崩业务；模型服务是可选依赖，未开闸、无可用模型或未配口令时不发起任何外呼，业务链路照旧。
- **中间件**：MySQL 承载业务数据与库存流水；Redis 承载 Sa-Token 登录态会话（重启不丢登录、多实例共享）与分布式锁（多实例互斥与定时任务防重）；文件按配置落本地磁盘或对象存储。

表关系、关键字段与库存台账不变式见 [docs/database-design.md](docs/database-design.md)。

---

## 📁 项目结构

```
supply-chain/
├── docker-compose.yml                   # 一键启动入口，include 引入后端子目录编排
├── supply-chain-backend/                # 后端服务（Spring Boot）
│   ├── src/main/java/com/supplychain/
│   │   ├── common/                      # 公共能力：注解、切面、配置、常量、枚举、异常、工具
│   │   │   └── ai/                      # AI 底座：调用网关、脱敏、密钥加解密、环节注册表、任务台账与串联
│   │   └── module/                      # 业务模块
│   │       ├── dashboard/               # 数据看板
│   │       ├── dict/                    # 数据字典
│   │       ├── file/                    # 文件管理
│   │       ├── inquiry/                 # 询价与报价
│   │       ├── product/                 # 商品管理
│   │       ├── purchase/                # 采购下单、履约跟踪、异常处理
│   │       ├── report/                  # 报表统计
│   │       ├── sales/                   # 门店销售：销售单、销售退货与毛利分析
│   │       ├── store/                   # 门店要货与收货
│   │       ├── supplier/                # 供应商管理
│   │       ├── system/                  # 用户、角色、菜单、通知、日志、AI 模型与调用记录
│   │       └── wms/                     # 门店仓储：门店仓、出入库单、盘点单、调拨单、库存、库存流水与成本报表
│   ├── src/main/resources/              # 配置文件、Mapper XML 与 AI 提示词（ai/prompt/{task_type}.txt）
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
│   │   └── views/                       # 页面视图（看板、要货、询价、采购、销售、供应商、仓储、系统管理与 AI 管理等）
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
│   │   │   ├── stocktake/               # 盘点单：列表、发起抽盘/全盘、全盘清点与详情
│   │   │   ├── transfer/                # 调拨单：列表、发起调拨、详情与确认收货
│   │   │   ├── sale/                    # 销售单：列表、登记销售、详情与作废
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
- MySQL 8.0.13+
- Redis 6.0+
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

> ⚠️ **请修改默认配置**：仓库不保存数据库账号密码，启动前通过环境变量 `SPRING_DATASOURCE_USERNAME`（默认 `root`）与 `SPRING_DATASOURCE_PASSWORD` 提供；`application-dev.yml` 中的文件签名密钥同样只是本地占位值。AI 模型密钥的 AES-GCM 口令走 `AI_CREDENTIAL_KEY`（至少 32 字节），不配也能启动、本地与内网模型不受影响，但保存带密钥的云端模型会被拒；换口令会让已录入的模型密钥全部解不开，只能重新录入。生产环境必须通过环境变量注入数据库与 Redis 连接信息，不要在配置文件中填写真实口令。

> 初始化脚本尚未包含门店仓储（`wms_`）、销售与 AI 的表与菜单，导入后需再依次执行 `supply-chain-backend/sql/2026-11-18-wms-inbound-inventory.sql`（一期：入库单与库存）、`supply-chain-backend/sql/2026-11-19-wms-outbound.sql`（二期：出库单）、`supply-chain-backend/sql/2026-11-21-wms-stocktake.sql`（三期：盘点单）、`supply-chain-backend/sql/2026-11-23-wms-transfer.sql`（四期：调拨单）、`supply-chain-backend/sql/2026-11-27-wms-stocktake-full.sql`（五期：全盘盘点）和 `supply-chain-backend/sql/2026-11-28-wms-cancel-reversal.sql`（六期：单据作废冲销）、`supply-chain-backend/sql/2026-11-29-wms-cost.sql`（七期：库存成本落账与成本报表）和 `supply-chain-backend/sql/2026-11-30-sales.sql`（八期：销售与退货，九期：毛利分析）、`supply-chain-backend/sql/2026-12-04-ai-foundation.sql`（AI 基座：模型表、调用记录表、开关参数与菜单）和 `supply-chain-backend/sql/2026-12-06-ai-task-log-menu.sql`（AI 调用记录菜单）。已有旧库升级时，按需执行 `supply-chain-backend/sql/2026-11-01-quote-purchase-fields.sql` 和 `supply-chain-backend/sql/2026-11-01-menu-restructure.sql`（以上脚本均幂等，可重复执行）。

> 七期脚本须先于后端重启执行：库存流水新增 `unit_cost`、`cost_amount` 两列，未执行前新版本后端的库存变动与成本报表会因缺列报错。八期脚本同样须先于后端重启执行：新增销售四表并把库存流水 `change_type` 注释扩到 `15`/`16`，未执行前销售与退货接口会因缺表报错。AI 两段脚本亦然：`ai_model`、`ai_task_log` 与 `ai_global_enabled` 参数行都由它们插入，未执行时开关判定按「参数行缺失」处理为未启用，不外呼也不影响其他功能，但菜单不会出现，管理端也就看不到 AI 的两个页面。

**2. 启动 Redis**

登录态会话与分布式锁都依赖 Redis，后端启动时会建立连接，Redis 不可用时启动失败。本地默认连接 `localhost:6379`、无密码；会话键统一加 `supply-chain:satoken:` 前缀，本机 Redis 与其他项目共用也不会互相覆盖：

```bash
docker run -d --name supply-chain-redis -p 6379:6379 redis:7-alpine
```

**3. 启动后端**

```bash
cd supply-chain-backend

# 数据库账号密码不写入仓库，启动前通过环境变量提供
export SPRING_DATASOURCE_USERNAME=root
export SPRING_DATASOURCE_PASSWORD=你的数据库密码

mvn clean package -DskipTests
java -jar target/supply-chain-backend.jar
```

Windows 下用 `set` 设置同样的环境变量，或直接在 IDE 运行配置里填写。

- 默认启用 `dev` 配置，数据库为 `gitee_supply_chain`
- 服务端口为 `8081`，API 文档：`http://localhost:8081/doc.html`
- 生产环境启动时追加 `--spring.profiles.active=prod`

**4. 启动管理后台**

```bash
cd supply-chain-admin
pnpm install
pnpm dev
```

访问 `http://localhost:3000`。开发代理已在 `vite.config.ts` 中指向 `http://localhost:8081`，后端端口不同时修改该处即可。

**5. 启动微信小程序**

使用 HBuilderX 打开 `supply-chain-app`，运行到微信小程序模拟器。后端地址由 `VITE_API_BASE_URL` 注入，请求入口在 `supply-chain-app/utils/request.js`；开发环境未配置时回退到源码内的本机联调地址，生产构建必须显式注入。本地调试可在微信开发者工具中勾选「不校验合法域名」，正式发布需在微信公众平台配置 request 合法域名。

### 方式二：Docker Compose（可选）

仓库根目录的 `docker-compose.yml` 是一键启动入口，用 `include` 引入 `supply-chain-backend/docker-compose.yml`，完整编排仍维护在子目录，需要 Docker Compose v2.20+。首次初始化会按顺序执行基线 `sql/supply_chain.sql`、门店仓储与销售迁移脚本、AI 基座与菜单脚本、锁表清理脚本，不需要再手工导入 SQL。

使用前把示例文件复制成 `.env` 并填入实际值，包装文件会读取该文件做变量插值：

```bash
cp supply-chain-backend/.env.example supply-chain-backend/.env
```

示例中的变量含义见 `supply-chain-backend/.env.example`，`.env` 已被 `.gitignore` 忽略。`SPRING_DATASOURCE_URL` 的主机名必须是 `mysql`；数据源账号对接的是 MySQL root 时，`SPRING_DATASOURCE_PASSWORD` 与 `MYSQL_ROOT_PASSWORD` 保持一致。`FILE_ACCESS_SECRET` 不足 32 字节后端会拒绝启动。`AI_CREDENTIAL_KEY` 留空时后端照常启动，只是保存带密钥的云端模型会被拒，本地与内网模型不受影响。Compose 版本过旧不支持 `include` 时，进入 `supply-chain-backend` 目录执行同样的 `cp` 与 `docker compose up` 即可。

```bash
docker compose up -d --build
```

初始化脚本只在 `mysql-data` 卷为空时执行。已有数据卷升级时，比照「方式一」的清单手工执行新增脚本，或在确认数据可丢弃后 `docker compose down -v` 重建。根目录入口的项目名取目录名 `supply-chain`，与在子目录启动生成的卷名不同；如果此前已在子目录跑过，先在那里 `docker compose down` 再切换入口。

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

门店仓储已推进到九期：一期打通“门店收货确认 → 自动生成入库单 → 计入门店仓库存 → 逐笔库存流水”，二期在其上新增出库单——报损、领用、退供、其他出库由门店发起或总部代登记，总部审核通过的同一事务里逐条扣减库存并写流水，任一商品数量不足整笔拦截、单据留在待审核；三期再新增盘点单——门店或总部代登记实盘数量发起抽盘，总部审核通过的同一事务里以审核时点的实时库存重算差异，正向写盘盈入库、负向写盘亏出库流水，零差异行不动库存，盘亏数量不足整笔回滚；四期新增调拨单——门店发起或总部代登记门店间调拨，审核通过的同一事务里调出仓扣减并写调拨出库流水（类型 `9`）、调入仓增加并写调拨入库流水（类型 `4`），同时在调入仓锁在途占用并成对生成已出库出库单与待收货入库单，调入店确认收货只解锁在途占用；五期开放全盘——按门店仓在库商品自动生成清点清单（在途占用按可用量计），门店可分批量保存、补齐后提交，漏盘商品按账面保留不改账，总部审核通过时同样以实时库存重算差异并写盘盈/盘亏流水；六期补齐单据作废冲销——入库单作废按合格入库数量写「入库作废回滚」（类型 `13`）反向冲销，出库单待审核阶段作废只改状态、已出库作废按明细写「出库作废回滚」（类型 `14`）把库存加回，库存已被出库或占用于在途时整笔拦截，调拨生成的成对凭证不提供单据级作废、差异仍按盘点处理，门店端只保留待审核撤回；七期补齐库存成本——入库按本次单价做移动加权平均更新均价，出库按出库前均价记账、均价不变，库存流水逐笔记录成本单价与成本金额，库存页与流水页直接展示成本，新增成本报表按门店与商品汇总期末库存金额、期间出入库成本与报损、盘盈亏金额，报损成本即损耗核算；历史流水不回算成本，升级后新发生的库存变动才带成本；八期新增销售——总部或门店手工补录、总部按外部单号批量导入销售单，折扣先扣行再按净额摊整单，提交即按出库前移动均价快照成本并扣减门店仓库存，任一商品数量不足整单失败，退货挂原销售明细按累计可退量校验并把实收与成本按原价冲减、回补库存，销售与退货作废只限业务时间为当日或次日并按类型 `14`/`13` 回滚库存，门店端接口不下发成本与毛利；九期新增毛利分析——按门店与商品汇总期间销售额、退款、成本快照与退货冲减，算出净销售额、净成本、毛利与毛利率，报表只汇总落账金额、不回算成本。库存粒度仍是门店仓 + 商品，不含批次与库位。后续继续推进：

- **收款对账** — 待收款数据接入后，与销售单核对实收与差异
- **AI 业务环节接入** — 治理基座与采购决策段已落地（评标建议、分店分配、供应商名单建议、报价识别、采购单草稿串联，见上方 [🤖 AI 辅助](#-ai-辅助)），待接入的是门店运营段的补货建议与收货预填、协同分析段的异常草稿与报表问答

各期沿用一期固化的不变量：库存行数量等于该仓库该商品的库存流水之和；入库量 = 实收 − 破损；库存变动只有单一写入口；入库单靠来源唯一索引去重，出库单、盘点单与调拨单靠状态的原子更新防止重复改账；盘点单登记时的账面快照只用于展示，改账一律以审核时刻的实时库存为准；全盘漏盘行（实盘为空）只把账面快照刷新为实时可用量、差异归零，不生成流水。四期引入的 `wms_inventory.locked_qty` 只承载在途占用、不参与流水，可用量 = 数量 − 在途占用；出库扣减、调拨登记与盘点账面基准都按可用量校验，同一调拨单两侧凭证各只生成一次。

---

## 安装包与技术支持

不想自己配 JDK、MySQL、Redis 时，可以使用带完整运行环境的 Windows 安装包，数据留在本机。安装包版本比仓库更重，适合多门店与总部之间的调度，功能更全面，使用前请先评估是否适合自己的门店。

🔗 **[下载 Windows 安装包 / 查看完整功能](https://www.yuntongsoft.cn/?utm_source=gitee&utm_medium=readme&utm_campaign=install)**

技术交流或使用咨询可添加微信 `mtools123`（备注：供应链项目）。

![微信二维码](docs/screenshots/wechat-qr.png)

---

## 参与贡献

- Bug 与需求请提 Issue，附复现步骤、日志或截图；
- 改代码前先开 Issue 对齐方案，PR 保持单一主题，流程与门禁命令见 [CONTRIBUTING.md](CONTRIBUTING.md)；
- CI 在 GitHub 镜像仓的 Actions 中运行，push 与 PR 触发后端单测、管理后台类型检查与构建；推送 `v*` 标签会自动创建 Release，附带后端 jar 与管理后台 `dist` 压缩包，工作流定义在 `.github/workflows/`；
- 安全漏洞不要开公开 Issue，请按 [SECURITY.md](SECURITY.md) 私下报告；
- 文档、截图和演示数据改进同样欢迎。

如果这个项目对你有帮助，欢迎 Star 关注后续更新。

---

## 📄 开源协议

本项目基于 [Apache License 2.0](LICENSE) 开源。
