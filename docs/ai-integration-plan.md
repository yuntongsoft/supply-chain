# AI 接入分阶段执行计划

> 状态：AI-0 治理基座与 AI-1 采购决策段已落地（AI-1-8 的两项对照回归待补），AI-2 门店运营段与 AI-3 协同分析段待开发  
> 日期：2026-12-03（2026-12-07 按已落地代码更新台账）  
> 范围：supply-chain-backend / supply-chain-admin / supply-chain-app  
> 依据：README 功能与链路、AGENTS.md 开发约定、现有表结构与接口

## 1. 目标与硬约束

目标：把 AI 放在每个环节的「起草」位置，人只做审核、调整、提交。上一张单据确认后，AI 可以自动准备下一张草稿，但不自动提交；串联一律在业务事务提交后异步执行（AI-0-16），草稿生成失败不影响已提交的单据。

草稿被人工确认时要把结果写回 `ai_task_log`（AI-0-15），否则 §7 的采纳率、修改率、忽略率三个指标没有数据来源。

硬约束：

- AI 不直接改库。所有写操作走现有 Service、权限注解和 `@OperationLog`，库存变动仍只能经由 `InventoryMovementSupport`。
- 审批、作废、库存落账、对外发送四类动作必须人工触发，AI 只准备内容。
- AI 能力受数据库开关控制：`sys_config` 键 `ai_global_enabled` 为唯一总闸，关闭即完全停用，不发起任何外呼；§6.2 的环节级键 `ai_llm_disabled_tasks` 只能在这道闸之上再收紧，不能反向放开（总闸关着时环节开关无效）。
- 开关管的是**是否外呼**，不是**业务功能是否存在**：规则与统计类产出（补货量、门店分配、名单建议）在开关关闭时照常可用，`AI_DISABLED` 只允许出现在真正需要模型完成的那一次调用上。禁止把「请先在 AI 管理中开启」做成提交、审核或定标的前置条件，也禁止做成阻断性弹窗。
- 模型连接信息（地址、密钥、模型标识）由管理端「AI 模型管理」维护，不写在配置文件；密钥加密落库、只写不回显。
- 上送数据先过脱敏层并按数据分级拦截：个人信息永不进入 prompt，价格与成本默认只送本地模型，云端模型默认只拿匿名化后的结构化字段，要送 S2 必须管理员显式提级该模型。
- 接入方式是不带框架的薄客户端：JDK 17 `java.net.http.HttpClient` + 已装配的 Jackson，打 OpenAI 兼容的 `/chat/completions`。不引 Spring AI、向量库、工作流引擎。
- 不新增运维监控组件。`ai_task_log` 是业务审计与效果评估表，不是指标、追踪或告警系统。
- 本计划新增的每一个 `sys_config` 键都必须同时交付读取方与断言它被读到的用例。出厂种子里那 5 个键到今天没有任何消费点（`supply_chain.sql:925-929` 的 `SYSTEM_NAME`/`SYSTEM_VERSION`/`INQUIRY_EXPIRE_DAYS`/`DELIVERY_DAYS`/`AUTO_CLOSE_ORDER_DAYS`，全仓检索只在种子脚本里出现，业务代码一处不读），管理员在参数页改它们什么都不变——AI 的闸不能长成第 6 个这样的键。

## 2. 现状接入点

下表是计划制定时（2026-12-03）的基线快照，用来说明每个环节的落点建在哪块既有能力上，因此「当前无 X」描述的是当时而不是今天；已落地后的实际状态以 §5 的勾选项与 README 为准。

| 环节 | 现有能力 | 证据 |
| --- | --- | --- |
| 系统参数 | 已有参数表、管理页与增删改查权限，可承载运行级开关；`status` 是 0-启用 1-禁用，与 `config_value` 的开关值是两件事 | `SysConfig`（`config_key/config_value/config_group/status`）、`SysConfigController` `/api/admin/system/config`、`views/system/config.vue`、菜单 `system_config` / `system_config_edit` |
| 参数读取方 | 有 `getByCode` 但**零业务调用方**，且它在行缺失时抛 `BusinessException`——AI 开关不能直接复用它，否则老库没跑迁移会让每一次 AI 判定都抛异常，把业务链路一起带倒 | `SysConfigServiceImpl.getByCode`（`selectOne` + `config == null` 抛「参数不存在」）、`BaseEntity` 的 `@TableLogic deleted`；出厂 5 个键全仓只在 `supply_chain.sql:925-929` 出现 |
| 中标的既成事实 | 定标结果落在报价明细上且带门店分配与核定单价，可以直接回查「人最后选的是哪条、分了怎么分、价改成多少」，不需要为采纳率再加一列「人改过」标记 | `quote_item`（`status` 按 `StatusEnum.QuoteStatus` 置 3-已中标 / 4-未中标、`purchase_quantity`、`store_allocations` JSON、`purchase_price`）、`InquiryAwardSupport.selectQuote` 的整批置位；已生成采购单后不得再调整中标 |
| 询价的供应商范围 | 询价可见供应商由商品-供应商绑定决定、发起时可显式指定，实际参与名单落在那张「一单一供应商一行」的报价单表上，所以名单建议是可回查的而不是即用即失 | `quote`（`uk_quote_inquiry_supplier(inquiry_id, supplier_id, …)`）、`InquiryQuoteInitializer` 按 `product_supplier_binding`（`status='0'`）解析与校验；库里没有单独的邀请表 |
| 报价响应时长 | 历史「发出 → 供应商提交」的间隔可算，询价截止日建议有数据来源 | `inquiry_order.create_time`、`inquiry_order.deadline`、`quote.quote_submit_time` |
| 菜单与权限 | 动态菜单 + 动作码 + 构建期权限扫描；扫描只覆盖 POST/PUT/DELETE/PATCH，GET 接口不在门禁范围内 | `sys_menu.menu_code`（`uk_menu_code`）、`system:config:view/edit`、`AdminEndpointPermissionScanTest.WRITE_METHODS` |
| 密钥使用先例 | 已有「环境变量注入 + 长度不足拒绝启动」的写法可沿用 | `FileAccessSigner` 读 `file.access-secret`，<32 字节抛异常 |
| 加解密能力 | Hutool（含 crypto）已在依赖中，无需新增库 | 根 `pom.xml` `cn.hutool:hutool-all` |
| 出网 HTTP | 当前无任何出网客户端，JDK 自带 HttpClient 可直接用，零新增依赖 | 后端源码无 `RestTemplate` / `WebClient` / `OkHttp` / `HttpUtil` 引用 |
| 线程池 | 已有 `taskExecutor`（core 5 / max 10 / queue 100），供操作日志使用，AI 不复用 | `common/config/AsyncConfig.java` |
| 询价/评标 | 报价对比、进入评标、选中/取消中标、门店分配、自动分店、比价报告 | `InquiryController`（前缀 `/api/admin/inquiry`）：`GET /{id}/quote-comparison`、`POST /{id}/evaluate`、`POST /quote/select`、`POST /quote-item/auto-allocate-stores`、`GET /{id}/comparison-report` |
| 评标页面 | 对比弹窗、比价报告、门店分配、确认下单 | `views/inquiry/components/QuoteCompareDialog.vue`、`CompareReportPanel.vue`、`StoreAllocationDialog.vue`、`ConfirmOrderDialog.vue` |
| 采购单预编辑 | 已有预编辑接口与弹窗 | `PurchaseOrderController` `POST /pre-edit-update`（权限 `purchaseOrder:edit`）；`views/purchase-order/components/PreEditDialog.vue` |
| 供应商评分 | 中标率、履约评分已落库并重算 | `Supplier.winRate/performanceScore`；`SupplierManagementServiceImpl` |
| 门店要货 | 门店可新建要货单 | `StorePurchaseRequestController` `/api/store/purchase-request/create`；`pages/store/inquiry/new.vue` |
| 采纳回写落点 | 四个现有提交接口的入参 VO 就是回写参数的挂载点，不新增写接口 | `QuoteSelectVO`（`POST /quote/select`）、`PurchaseOrderPreEditVO`（`POST /pre-edit-update`）、`SupplierQuoteSubmitVO`（`POST /api/supplier/quote/submit`，`SupplierQuoteController:73`）各加可空 `aiTaskId`；`StorePurchaseRequestCreateVO` 加可空 `items[].suggestionId`——补货是批量草稿，一张要货单的各行来自不同建议行，单个 `aiTaskId` 表达不了 |
| 收货 | 门店确认收货、异常上报；累计到货/破损只能按明细聚合，`purchase_order_item` 没有累计收货列 | `pages/store/receipt/index.vue`、`pages/store/mine/abnormal-submit.vue`；`receiving_item`（`actual_quantity/damaged_quantity` 为单次行值）、`PurchaseOrderMapper.xml` 的 `SUM(ri3.damaged_quantity)` |
| 库存 | 库存、流水、成本、在途占用 | `wms_inventory`（`quantity/locked_qty/unit_cost`，见 `2026-11-18-wms-inbound-inventory.sql`） |
| 销售导入 | 固定列序 Excel 导入、外部单号幂等；表格解析已在库里 | `SaleOrderServiceImpl.importSales`；`views/sales/order/index.vue` 列序提示；根 `pom.xml` 的 `poi.version`（poi-ooxml 5.2.5） |
| 异常处理 | 总部处理、供应商/门店响应 | `PurchaseOrderAbnormal`、`AdminPurchaseOrderAbnormalController`、异常详情弹窗 |
| 定时任务 | 询价过期、采购异常升级 | `InquiryOrderServiceImpl`、`PurchaseOrderAbnormalServiceImpl` 的 `@Scheduled` |
| AI 依赖 | 当前无 AI/OCR 依赖；`common/util` 的 8 个工具类里唯一做签名的是 `FileAccessSigner`（HMAC，只签不解），没有对称加密工具，AES-GCM 需新写（Hutool crypto 已在依赖里，不新增库） | 根与子模块 `pom.xml`、`common/util` 目录清单 |

## 3. 全链路能力地图

| 环节 | AI 产出（草稿） | 人做什么 | 引擎 | 采纳与修改怎么回查 | 阶段 |
| --- | --- | --- | --- | --- | --- |
| 要货 | 建议数量、要货单草稿 | 调数量、提交 | 统计 | `replenishment_suggestion.status/request_id`，改量按要货明细数量 vs `suggested_qty` | AI-2 |
| 审核 | 风险摘要（异常量/重复/超历史） | 通过或驳回 | 规则 + LLM | 即用即失：摘要不落草稿行，只记生成，不计采纳率 | AI-3 |
| 询价 | 供应商名单、询价单草稿 | 增删供应商、发起 | 规则 | `quote` 里本单实际参与报价的供应商 vs 推荐名单 | AI-1 |
| 报价 | 图片/Excel → 结构化报价草稿 | 核对、提交 | 多模态 | 按 `inquiry_item_id` 对齐：识别草稿存「明细键 + 数量」，提交后回查同键 `quote_item` 行的单价与数量 | AI-1 |
| 评标分单 | 推荐中标、各门店分配、理由 | 调整、确认 | 规则/优化 + LLM 解释 | `quote_item.status=3` 的那条报价是否即推荐行；分配比 `store_allocations`，核定价比 `purchase_price` | AI-1 |
| 下单 | 采购单草稿（已有预编辑） | 确认 | 规则 | `purchase_order_item` 的 `quote_item_id/unit_price/quantity` vs 草稿值 | AI-1 |
| 履约异常 | 分类、处理建议、回复草稿 | 发送、处理 | LLM | 只统计是否发送与处理时长，不给内容采纳率 | AI-3 |
| 收货 | 按发货信息预填、差异提示 | 实收确认 | 规则 | `receiving_item` 实收行 vs 预填量 | AI-2 |
| 库存 | 补货建议、盘点差异提示 | 采纳、调整 | 统计 | 补货同「要货」行；盘点差异提示即用即失 | AI-2 |
| 销售 | 任意表头导入映射、价格异常提示 | 核对、提交 | 规则 + LLM | 按导入结果的未匹配行数计，不设采纳率 | AI-2 |
| 报表 | 语义层问答、周报摘要 | 看、追问 | LLM + 固定指标 | 没有采纳动作，只统计调用次数与失败原因 | AI-3 |

「即用即失」指结果当场用于填单、系统里不留可对齐的草稿行。这类环节在 §7 的报表里报「采纳率不适用」，**不给一个看着像「没人用」的 0%**——一个 0% 会让管理员关掉一个其实每天都在用的能力。

### 3.1 不照抄闭源版的判断之一：不建 `ai_capability` 能力注册表

闭源版用 `ai_capability` 登记 64 个起草位，按 5 类业态加一条全业态行展开成 91 行种子，端可见性再按 `visible_ends` 的组合码判定。本项目是 11 个环节、单组织、无业态维度、两个前端，同一张表要付的代价（91 行种子、快照装载、按业态逐条判定、页面出口与代码出口不一致的风险）换不到对应的收益。本计划只保留那张表里**真正在做事的三件语义**，用零建表的方式落地：

| 能力表里的语义 | 本计划的落点 |
| --- | --- |
| `output_fields` 超范围即拒 | 写死在每个任务的强类型草稿类里，AI-0-7 逐字段回查 + 契约测试钉住 |
| `sensitivity_level` 任务侧上限 | 写死在任务枚举（`task_type → 分级`），AI-0-6 与 `ai_model.sensitivity_level` 取交集，代码声明高于登记即拒发 |
| `rule_enabled / llm_enabled` 两段开关 | 总闸之外加一个 `sys_config` 键 `ai_llm_disabled_tasks`（逗号分隔 `task_type`），供 §7 按环节关 LLM 留规则基准；环节清单固定在代码枚举里，关掉一个不存在的环节直接报错 |

### 3.2 另一处不照抄：起草接口按环节各写一个，不合流通用路由

闭源版把文本类草稿位收成一条通用路由（`AiNoteDraftController.java:52` 的 `POST /api/admin/ai/note/{taskType}/{hostId}/generate` 与同型的读取、忽略端点），新增一位只要一个 `NoteDraftPosition` bean 加一处面板挂载；它的权限不在注解上，而是方法体里 `guard(taskType)` 拿该位声明的权限码调 `StpUtil.checkPermission`（`AiNoteDraftController.java:77`）。那位确实到了「一位三条路由、加一位改四个文件」的规模，合并是有收益的。

本计划按环节各写窄接口（AI-1-3、AI-1-5、AI-2-4），不合流，理由只有一条但足够硬：本仓的门禁 `AdminEndpointPermissionScanTest` 认的是 `@SaCheckPermission` 注解，通用路径可以靠类上一个注解过关，于是扫描结论从「这个写接口挂了环节权限」退化成「这个控制器上有个注解」，而真正做事的那句 `checkPermission(该位的码)` 是运行期才执行的，注解与位声明不一致时构建全绿、线上越权。把门禁最不想开的口子为一个还没到的规模先开掉，不划算。

重复的代价也写明白，别到时候当惊喜：环节从 11 涨到 30 时，`abstain` 判定、记账与降级那几段会在每个 Controller 方法里各出现一次。收敛的方向是把这三段沉进 `AiGateway`/一个 `support` 模板方法（AI-0-1 已经在这层），接口照样按环节分开。是否真要合流，等 AI-3 的异常草稿、审批摘要、周报三个环节落地后再判——那一期的出参形状差异最大，最能看出「合流」省的是样板还是省了权限边界。

## 4. 阶段划分

| 阶段 | 范围 | 可交付闭环 | 完成定义 |
| --- | --- | --- | --- |
| AI-0 | 治理基座与基础设施 | 数据库开关、模型管理列表、脱敏层、调用网关、审计表、草稿组件、采纳回写、草稿串联 | 关闭开关后系统行为与今天完全一致、两端 AI 入口与草稿标记全部隐藏；开后可选模型、可脱敏、可留痕，四个提交入口都能回写采纳，上游确认后自动产出下游草稿 |
| AI-1 | 采购决策段 | 评标建议 → 人确认中标 → 自动串联采购单草稿 → 人确认下单 | 询价 → 评标 → 下单 E2E 跑通，草稿无需人工再点一次「生成」 |
| AI-2 | 门店运营段 | 销售历史 → 要货建议 → 门店采纳 → 审核通过串联询价草稿 | 销售 → 建议 → 要货 → 收货 E2E 跑通，含多次收货与忽略冷却 |
| AI-3 | 协同分析段 | 异常草稿、审批摘要、报表问答 | 只读/起草能力上线，发送与决策仍由人完成 |

```mermaid
flowchart LR
    A0["AI-0 治理基座"] --> A1["AI-1 采购决策段"]
    A1 --> A2["AI-2 门店运营段"]
    A2 --> A3["AI-3 协同分析段"]
```

调用链固定为一个入口，业务代码不直接持有 HTTP 客户端：

```mermaid
flowchart LR
    biz["业务 Service\n（评标/补货/识别）"] --> gw["AiGateway"]
    sw["数据库开关\nsys_config"] --> gw
    reg["ai_model 模型注册表\n（默认/能力/数据上限）"] --> gw
    gw --> san["AiDataSanitizer\n分级拦截 + 匿名化 + 打码"]
    san --> cli["AiClient\nOpenAI 兼容"]
    cli --> log["ai_task_log"]
    san --> log
```

流水线不是「每个环节加一个按钮」：上游单据确认即串联触发点，事务提交后异步产出下游草稿；人确认草稿时把采纳结果回写进同一张 `ai_task_log`（单草稿上送 `aiTaskId`，批量建议按业务行的 `ai_task_id`），采纳结果才有数据来源。

```mermaid
flowchart LR
    pr["要货审核通过"] -. afterCommit .-> q1["询价单草稿"]
    q1 --> q2["发起询价 → 报价"]
    q2 -. 报价截止 .-> q3["评标建议草稿"]
    q3 --> q4["中标确认 → 采购单草稿"]
    q4 --> q5["采购单确认 → 发货 → 收货入库"]
    q5 -. 每日定时 .-> q6["补货建议 → 门店要货"]
    q6 --> pr
    q3 -- "采纳回写" --> log["ai_task_log\nstatus 1→2"]
    q4 -- "采纳回写" --> log
    q6 -- "采纳回写" --> log
```

虚线是 AI-0-16 的串联投递，全部发生在业务事务提交之后；实线是人工动作。

## 5. 任务清单

任务编号规则：`AI-{阶段}-{序号}`。完成后把表内 `[ ]` 改为 `[x]`。

### AI-0 治理基座与基础设施

| 完成 | ID | 任务与改动 | 引擎 | 验收标准 |
| --- | --- | --- | --- | --- |
| [x] | AI-0-1 | `common/ai` 目录：`AiClient` 接口 + `JdkAiClient`（`java.net.http.HttpClient` 单例，HTTP/1.1、`Redirect.NEVER`、connect 5s、按模型超时）、`AiGateway`（唯一业务入口：开关判定 → 选模型 → 脱敏 → 调用 → 落日志 → 降级）、`AiModelResolver`、`AiCredentialCipher`、`AiErrorCode`；请求/响应体用 Jackson，提示词放 `resources/ai/prompt/{task_type}.txt` 带版本号 | HTTP + LLM | 业务代码拿不到 `HttpClient` 与密钥明文；超时、4xx/5xx、非法 JSON 一律返回空结果并记日志，不回滚业务；单测注入 stub，`ai.mock=true` 可离线跑通链路，均不访问外网 |
| [x] | AI-0-2 | 数据库开关：`sys_config` 键 `ai_global_enabled`（管理端运行级，改值走 `SysConfigController` 的 `system:config:edit` 与 `@OperationLog`）；种子插入要先按 `config_key` 复活 `deleted=1` 的同名行再 `INSERT`，`uk_config_key` 不带 `deleted` 表达式，直接插会被唯一键静默吞掉；读取不复用 `getByCode`（它在行缺失时抛 `BusinessException`），另写一个只读判定，把「行缺失 / `status=1` 被禁用 / `config_value` 非 `'1'`」三种都判成未启用并在日志里分清是哪一种，`sys_config` 表读不到时同样判未启用而不外抛；出参加一个窄接口 `GET /api/admin/ai/settings`（挂 `system:ai:view`，回状态与默认模型摘要，供管理页）与 `GET /api/admin/ai/entrances`（**只要登录、不挂配置权限**，只回 `enabled/ready`、各环节开关与环节风险位（AI-0-7 的高风险强制差异确认要读这一位，只放在 `/ai/settings` 里没配权限的采购员就拿不到），不含模型名、密钥、分级上限与指标），前端据此决定 AI 入口与草稿标记是否渲染；门店端与供应商端的 Token 调不动 `/api/admin/**`（路由前缀约定），所以同型窄接口按端各挂一份（`/api/store/ai/entrances`、`/api/supplier/ai/entrances`），三处共用同一个判定方法、只回本端可见环节，出参同样不含模型名、密钥、分级与指标 | 规则 | 开关为假：AI 接口返回 `AI_DISABLED`、不发起外呼；两端隐藏全部 AI 入口与徽标、管理端另隐藏依据抽屉，已生成的草稿与建议数据保留不删也不回写；已回填到表单的内容不清空，用户仍可照常提交；未执行的串联任务置为跳过；其余功能与上线前一致；没有配置模型时返回 `NO_MODEL`；脚本连续执行两次 `ai_global_enabled` 仍只有一行；**只有 `inquiry:award`、没有 `system:ai:view` 的账号调 `entrances` 返回 200 而不是 403**（否则表现是「开关明明开着，业务页的 AI 入口就是不出现」，而日志里只有一条无权限）；删掉 `ai_global_enabled` 行或改名模拟老库未跑迁移，判定为未启用、其它页面与接口不报错 |
| [x] | AI-0-3 | `ai_model` 迁移（幂等，头部依赖自检）+ 实体/Mapper/Service/Controller：显示名、`provider`、`endpoint_type`（0 本地/1 国内云/2 海外云）、`base_url`、`api_key_cipher`、`model_id`、`capability`（chat/vision）、`supports_json_mode`、`sensitivity_level`（可上送最高分级）、`max_tokens`、`timeout_ms`、`temperature`、`priority`、`status`、`is_default`、连通测试字段、备注 | 规则 | 脚本连续执行两次无副作用；文本与视觉模型各只有一个默认；新增默认停用；停用模型不被调用 |
| [x] | AI-0-4 | 密钥安全：`AI_CREDENTIAL_KEY` 环境变量注入 AES-GCM 密钥（沿用 `FileAccessSigner` 的「缺失或 <32 字节即拒绝」写法）；密钥只写不回显，列表返回掩码，更新时空值表示不变更；`base_url` 按 `endpoint_type` 校验协议——云端（1/2）必须 https，本地/内网（0）允许 http，且一律由管理员配置，用户输入不参与 URL 拼接 | 规则 | 数据库里看不到明文密钥；任何接口响应与日志不含密钥；填成 `https://` 之外的云端地址保存被拒、内网 http 地址可用；缺失环境变量时保存模型给出明确提示 |
| [x] | AI-0-5 | 连通性测试接口 `POST /api/admin/ai/model/{id}/test`（`system:ai:test`）：发一条无业务数据的固定探针，同时探测该模型是否支持 `response_format=json_object` 并回写 `supports_json_mode`，记录耗时与原因；测试失败不允许启用。同一次测试顺带拉一遍 `GET {base_url}/models`，把该密钥可用的型号标识回给页面挑——管理员把型号名抄错是连通失败里占比最高的一类，只回一句「404 型号不存在」他并不知道该填什么。这一遍的边界要写死：用刚解密的明文密钥当场发请求，清单只在内存里过一遍，**不落库、不回显密钥、不作为模型预设**（§8 已排除内置厂商清单，这里的清单来自管理员自己配的那一条端点）；按命名剔掉 embedding/rerank/tts/whisper/audio/image/moderation 一类非对话型号，**全部被剔光时退回完整清单**——兼容实现的命名并不统一，宁可多列几条也不能把用户自己填的那个型号筛没；条数超过 80 截断并附一句「清单较长已截断，可直接输入型号名」；端点不支持 `/models`（404、空清单、返回 HTML 登录页）时降级成「该端点不提供模型清单」，与探针结果分开显示，不能把探针成功的模型判成不可用 | LLM | 测试请求不含任何业务数据；结果在列表可见；重复点击不产生多条日志垃圾；`/models` 返回 404 或一段 HTML 时连通结论不受影响；清单里不出现 embedding 一类型号，而只有一个对话型号且命名特殊时它仍在清单里；任何响应、日志与库字段都不含密钥明文 |
| [x] | AI-0-6 | `AiDataSanitizer` + 数据分级字典（S1 内部/S2 商业敏感/S3 个人与凭证）：主体匿名化映射、手机号/身份证/邮箱/银行卡/座机/URL 正则打码、prompt 字段白名单、S2 按模型 `sensitivity_level` 拦截、S3 无条件剔除、出网前正则复扫命中即中止、返回内容同样过滤后再落日志，并按**发起端**再扫一遍商业词表（词表与处置以 §6.4 第 7 步为唯一来源）；映射只在单次调用内存活，回填真实主体后才给前端。三处口径定死：模型分级不足时 S2 字段整列剔除、只保留派生相对量（归一化得分、排名、区间），剔除后仍能出结论就照常调用，不做「降一档照样送」（把 S2 当 S1 送出去就是静默放宽）；任务侧声明的分级高于代码里登记的分级即拒发，写错按缺陷报错而不是降级放行；本次判定拿不到必需输入（门店归属、询价单、供应商范围）时一律不外呼，不回落成「按最宽范围放行」 | 规则 | 单测覆盖手机号、姓名、供应商名、价格拦截、超限拒绝；构造越级 payload 时调用被拦并记 `SENSITIVE_BLOCKED`；含「进价/毛利」的模型理由在门店端出参前被丢弃；脱敏前后字段数可对比；白名单由契约测试钉住而不是靠人工 review——断言载荷键名集合恰好等于该任务登记的白名单（多一个键即红），夹具里给供应商 ID、含税小计、历史采购价、供应商等级这些白名单外的字段填上好认的值，断言它们一个都不出现在最终 prompt 文本里，并保留正对照（先断夹具真有这些值、白名单内的 ID 确实出现在文本里），否则「不含 bait」可能只是因为载荷压根没拼出来；出网前那道正则管的是手机号与身份证，**管不住「多发了一个库里本来就有的成本字段」**，所以字段白名单是 S2 出境的唯一守点 |
| [x] | AI-0-7 | 结构化输出与反幻觉校验：需要结构化草稿的任务（评标推荐、门店分配、报价识别、补货建议）声明 `requireJson=true`，选模型时硬性要求 `supports_json_mode=1`，选不到就按「无可用模型」降级回规则基准，**不退化成「发自由文本再抽 JSON」**——容错截取 `{...}` 的失败模式是抽到半截结构或把说明文字里的花括号当成载荷，字段错位是静默的，逐字段回查挡得住越界值却挡不住语义错位；只产出文字的任务（风险摘要、回复草稿）不声明该位，才允许截取兜底。反序列化到强类型草稿类后逐字段回查数据库（商品必须命中现有 ID、门店必须在该单据范围内、数量/单价必须可转 `BigDecimal` 且 > 0），类里没有的字段一律丢弃（等价于能力表的「超出允许字段即拒」）。**LLM 那一路的 `rationale` 为空即整条 AI 值不交付**，只保留规则基准并在出参里带一句「本次模型未给出依据」——只给数不给理由的草稿人只能猜，交付出去只会拉低采纳率，不如不交付；规则基准那一列照常产出，不受这一条影响。**`rationale` 与各环节说明位另有三条「能不能交付」的判据**，收在一处实现、所有环节共用，不要在五六个 Service 里各抄一份：① 超过该位的展示位宽即整条丢弃，不截半句交付——截断的结论比没有结论更容易被读成完整判断；② 完成态语义按模式匹配而不是枚举词组：「已/已经」后面接「自动、代为、帮您、系统」这类副词时，无论跟什么动作都拦；没有副词时只拦「一句话说出口就意味着单据或资金已经变了」的动作（提交、下单、改价、定标、中标、扣款、付款、作废、冲销、驳回…），以及「生成、创建、发起、通知、确认」后面紧跟单据名或角色名的组合；把「报价」「盘点」「签收」「分配」也拉进黑名单会把「近 7 日已盘点的品规缺货率 12.5%」这种对既有状态的正常描述成批拦掉，界面上只剩一排看不出缘由的空草稿；纯枚举还有一个实测过的漏判——「已生成要货单」拦得住，写成「已经自动生成了要货单」就匹不上，而后者恰恰是最该拦的那句（人会以为单子已经提了）。领域专属短语由该环节自己追加参数，不塞进通用层；③ 文本里出现的每一个数字都要能在本次上送的结构化事实里指认出来，指认不到就丢弃——凭空数字是唯一一种比规则结果更容易被轻信的幻觉。命中任一判据时结构化值照常交付，只把该位说明换成一句「本次依据未通过复核」并把原因落进审计，不给空抽屉也不给原样文本。任务枚举上再带一个风险位（低/中/高），高风险环节（定标、采购价、建议量直入要货单）前端必须走差异确认，不给「一键全部采纳」；这一位要随 AI-0-2 的 `entrances` 出参下发——只在挂 `system:ai:view` 的 `/ai/settings` 里给，没有配置权限的采购员拿不到，前端就只能把风险等级硬编码成第二份真相（已落地：`AiTaskStateDTO.riskLevel` 随三端 `entrances` 下发，风险位仍以任务枚举为唯一出处，前端不再写死等级） | 规则 | 模型编造的商品编码、超量数量、越权门店都不会进入草稿；单测覆盖非法 JSON、字段缺失、越界值；`requireJson` 的任务在模型 `supports_json_mode=0` 时不发起外呼、只回规则结果；模型多返回的字段被丢弃并在 `blocked_fields` 留下痕迹；`rationale` 为空的响应里 AI 值为空而规则值仍在；给模型文本塞一句「已经自动生成了要货单」和一个事实串里不存在的数字，断言说明位被替换、结构化值仍在（按词组枚举实现的判据过不了前一条） |
| [x] | AI-0-8 | 独立线程池 `aiTaskExecutor`（core 2 / max 4 / 队列有界、满即拒并回「已有生成任务在跑」），与 `taskExecutor`（操作日志）隔离；管理端点击类同步等，定时批量与上游串联走异步并先写 `status=0` | 规则 | 批量补货生成期间操作日志写入不受影响；并发重复点击不产生第二个任务；队列满时串联行留在 `status=0` 等兜底重投而不是丢掉 |
| [x] | AI-0-9 | `ai_task_log` 迁移（幂等）+ 实体/Mapper/Service：task_type、biz_type、biz_id、store_id、supplier_id、`end_code`（发起端）、`need_level`（本次声明分级）、model_id/model（后者是当时的显示名快照）、prompt_version、sanitizer_version、trigger_type（0 手动点击/1 定时/2 上游串联）、status、confidence、input_digest、payload_digest、masked_chars、blocked_fields、`prompt_chars`/`reply_chars`（只记长度）、duration_ms、token 用量、adopted_by/time、error_msg、error_detail、draft_values、`rationale`（模型依据文本，落库前过 §6.4 第 7 步，口径见 §6.6）；写入用 `Propagation.REQUIRES_NEW` 的独立方法并在调用侧吞异常（业务回滚不能带走拦截记录，记账失败也不能带崩业务）；默认只存摘要不存原文，`draft_values` 是 §7 修改率的唯一数据来源，只允许装结构化引用（推荐的 `quote_id`、询价明细键、门店 ID 与数量、建议量），金额与自由文本一律不复制进来——要比价就顺着 ID 回查业务行，不在审计表里存第二份真相；`error_msg` 存 `AiErrorCode` 枚举名（固定值域，指标按它分组），给人看的那句结论进 `error_detail`，且必须按列宽截断：库侧 `sql_mode` 含 `STRICT_TRANS_TABLES` 时超长是 1406 报错而不是静默截断，而报错一旦被「失败不影响业务」的 try/catch 吞掉，本该记下的那次拦截就永远消失了，所以落日志自身失败要单独 warn 并保留原因；`(task_type, biz_type, biz_id)` 建索引供串联去重与待执行行扫描；采纳回写按主键 `id` 或建议行落库的 `ai_task_id`，不走这组列反查 | 规则 | 生成/采纳/忽略/失败均落日志；同一业务可多次生成；`ai.log-payload=false` 时任何表字段都不含业务原文与密钥；`error_msg` 的取值集合等于 `AiErrorCode` 枚举名，不出现自由文本；把 `error_detail` 撑到超过列宽时那一行仍然落库且原因可读 |
| [x] | AI-0-10 | 草稿元数据与幂等：管理端 DTO 统一 `aiTaskId/source/confidence/rationale`，门店端与供应商端的出参类不定义 `rationale` 字段；按 `task_type+biz_type+biz_id+input_digest` 去重；重新生成替换未采纳草稿——这条实现上有个框架级陷阱：MyBatis-Plus 的 `updateById` 默认跳过 null 字段，「先把 AI 列置空再填新值」的重算会让旧值纹丝不动，行长成「新的说明文案 + 上一轮的推荐」，等于把刚被证伪的结论继续当决策依据。重算那几列一律 `updateStrategy = FieldStrategy.ALWAYS`（或改走 `UpdateWrapper.set(col, null)`），并加一条直接读框架生成 SET 片段的用例，mock 掉 mapper 的单测永远测不出这一层；上游单据被撤回时草稿要有失效态：取消中标（`cancelQuoteSelection`，`POST /api/admin/inquiry/quote/cancel-selection`）、询价单关闭（`POST /api/admin/inquiry/{id}/close` 置 `InquiryStatus.CLOSED`）、要货单撤回、供应商撤回报价都要把对应 `ai_task_log` 行的采纳态从已采纳退回待采纳并记一句失效原因，否则采纳率会停在「已采纳」而实际定标已经撤了。采购单自己**没有作废接口也没有作废态**（`PurchaseOrderStatus` 只有 0-待配送…8-部分异常，见 §6.7），链路上能触发失效的就这四个动作，不要去找一个不存在的「采购单作废」 | 规则 | 重复点击不产生重复草稿；已提交单据不被回写；两端 DTO 里找不到 `rationale`，前端拿不到也就无法展示；构造「本次生成被拦截、上一轮有值」的场景重算后库里的 AI 列确实为空（断言读的是 SET 片段而不是 mock 返回值）；取消中标后采纳率不再把这张单算作已采纳 |
| [x] | AI-0-11 | 管理端页面：`views/system/ai.vue`（AI 总开关 + 按环节的 LLM 开关 + 模型列表：新增/编辑/启停/设为默认/连通测试/删除）；连通测试带回的可用型号清单做成可点选填入 `model_id`（AI-0-5），端点不提供清单时这一栏整个不出现而不是给一个空下拉；环节清单来自后端枚举接口而不是前端硬编码，纯规则环节的那一列置灰并说明「本环节不调模型」；总开关与环节勾选写的就是 §6.2 那两个 `sys_config` 键，同页显示「未启用 / 未就绪 / 已开启」三态（未启用是没开闸，未就绪是闸开了但没有可用模型，两者处置动作不同）；菜单 `system_ai` 挂在系统管理下，按钮 `system_ai_edit`，动作码 `system:ai:view/edit/test`；`views/system/config.vue` 里保留 `ai_global_enabled` 与 `ai_llm_disabled_tasks` 的原始终态 | 前端 + SQL | 菜单按 `menu_code` 幂等插入且授权角色 1/2；无权限时按钮隐藏且接口拒绝；密钥输入框不回显历史值；给纯规则环节打开 LLM 开关时保存被拒并给出原因；两个键在参数页改了确实影响判定（有读取方的断言见 AI-0-14）；保存失败时开关要退回原位（失败原因由拦截器统一提示），不能留一个界面上开着、库里没写的假状态；模型列表不回显密钥，只显示「是否已配置」 |
| [x] | AI-0-12 | 展示组件：管理端 `AiDraftBadge`、`AiRationaleDrawer`、差异高亮；小程序只做同型的徽标与差异高亮（对应 AI-1-7 报价识别、AI-2-4 按建议填充），**依据抽屉不在小程序落地**——门店端与供应商端不下发 `rationale`（§6.10），放一个空抽屉比不做更糟。显隐判定只在**一处**实现：管理端一个 composable 调 `GET /api/admin/ai/entrances`、小程序按端各调本端前缀下的同型接口（AI-0-2），业务页只消费它们的结果，不在各页面各自判开关、也不复用挂 `system:ai:view` 的配置接口——采购员拿不到配置权限时接口 403 会让入口恒为「不显示」，现场表现是「AI 开着却看不到按钮」而日志只有一句无权限。差异对比只挑 2~3 个判断字段呈现「规则基准 / AI 值」，其余字段用规则填且不标 AI。落地形态：管理端是评标面板的「规则基准」行 +「AI 推荐」行加依据抽屉的结构化引用行，小程序是字段级的「原填 X → 已改为 Y」，没有另建三列差表组件；把每个字段都做成可对比会让审核人逐字段重读，认知负荷高于不用 AI；AI 预填进表单后要把表单标记为「已按建议填充」而不是「内容将丢失」，建议是我们填的，不该一打开就提示丢弃。三条硬边界：依据抽屉**不提供任何写库动作**，连「采纳此建议」的按钮都不放——采纳必须回到业务表单里点原有保存，否则抽屉就成了第二个提交入口，绕开 AI-0-15 的回写与 `@OperationLog`；composable 的入参只用后端环节清单里的标识，不接受接口路径或权限码当 key，且**传进来一个清单里没有的标识时开发环境要显式告警**，写错 key 的现场表现和「开关没开」完全一样，是最难查的假阴性；规则基准与 AI 值并排呈现，两者一致时不高亮，别把没改过的地方也标成待确认 | 前端 | 显隐判定与徽标两端可复用（依据抽屉仅管理端）；开关关闭时入口、徽标与依据抽屉都不渲染，不出现「点了才报已关闭」；提示文案区分「无可用模型」与「调用失败」；没有任何业务页自己写判定（全仓检索 `ai/entrances` 的调用方只有那个 composable，业务页里不应出现 `ai/settings`，那是 AI 管理页专用的）；`rationale` 为空的环节不接入页面——只给数不给理由，人只能猜，采纳率上不去；抽屉组件内检索不到任何写库请求；传一个清单外的环节标识时开发构建会显式告警而不是静默隐藏，清单还没取到时不告警——否则每一次挂载的首帧噪声都会淹掉真正的编码错误 |
| [x] | AI-0-13 | 配置与文档：yml 只留 `ai.credential-key`、`ai.log-payload`、`ai.default-timeout-ms`、`ai.retry`、`ai.mock`、`ai.log-retention-days`（连接信息与开关移出配置）；`supply-chain-backend/.env.example` 增加 `AI_CREDENTIAL_KEY`；AGENTS 生产环境变量清单、README、协议与隐私政策补「调用外部模型前先脱敏」说明；模型管理页的填写帮助处给一组**已验证的**端点示例（含 `provider` 文档链接与验证日期，不做成内置预设清单，见 §8） | 文档 | 文档键名与代码一致；`.env.example` 不含真实密钥；隐私说明覆盖供应商端上传报价图片的场景；示例端点每一条都标了验证日期，过期示例宁可删掉不要留 |
| [x] | AI-0-14 | 测试与门禁，除常规单测外要把「配置真有读取方」和「脱敏白名单真的生效」做成可失败的断言：① 开关拦截（总闸关 / 环节关 / 无模型 / 密钥失效四条路径各自的可观测结果）、模型选取、密钥加解密回环、结构化输出校验、客户端降级与重试、日志写入；② 本计划新增的每个 `sys_config` 键都要有一条断言它被判定链读到的用例（改值 → 行为变），而不是只测 Mapper 能查出这行——出厂那 5 个键就是种进库之后一直没人为它写过判定分支，测试全绿却是个假开关；③ 脱敏用**契约测试**而不是单条规则用例：给定一份宽字段输入，断言出口 payload 的键集合**恰好等于**白名单（多一个键即失败），并在输入里塞一个必须消失的 bait 值（真实格式手机号、身份证号、成本单价），再配一个正对照（同一个 bait 过 `AiDataSanitizer` 前确实存在，否则正则写错也一样「通过」）；④ fail-closed：`ai_task_log`/`ai_model` 表缺失、`sys_config` 行缺失、`config_value` 被改成非 '1' 三种情况都断言「不外呼、不抛给前端、业务动作照常完成」 | 测试 | `mvn test`、`mvn clean package`、`pnpm typecheck`、`pnpm build` 通过；脱敏用例含真实格式手机号与身份证；把白名单里任意一行注释掉，契约测试必须变红（测不出来的门禁不算门禁）；把 `ai_global_enabled` 改成 `'0'`、改成 `'1'`、删掉整行，三种状态下入口显隐与外呼次数都能被同一组用例区分开 |
| [x] | AI-0-15 | 采纳回写：单草稿场景在提交接口入参 VO 增加可空 `aiTaskId`（`QuoteSelectVO`、`PurchaseOrderPreEditVO`、`SupplierQuoteSubmitVO`）；批量草稿场景（补货建议）由业务行 ID 反查该行落库的 `ai_task_id`。两者最终都执行 `UPDATE ai_task_log SET status=2, adopted_by=?, adopted_time=NOW() WHERE id=? AND status=1` 原子置为已采纳；回写前校验任务存在、`task_type` 在该入口白名单内、`biz_type/biz_id` 与本次提交对象一致；回写放在业务事务之外，复用 AI-0-16 的 `afterCommit` 钩子，异常只记 warn 不影响提交结果；不带回写字段时只算生成不算采纳；禁止用「按 `task_type+biz_id` 反查最近一条待采纳记录」这类隐式匹配，业务行到任务必须是落库的显式引用。**修改率不靠「人改过」标记列**：那种列要么没人写、要么把「什么都没改」也算成改过，正确做法是拿 `draft_values` 里的结构化引用与既成事实回查比对——定标是否换了供应商看 `quote_item.status`（3 中标 / 4 未中标）、采购数量看 `quote_item.purchase_quantity`、门店分配看 `purchase_order_item` 的行拆分、采购单价看 `purchase_order_item.unit_price`，都是提交接口已经写下的列，不额外要求前端上送「我改了」；比对一律**按语义值归一后再比**：数值用 `compareTo` 不用 `equals`（`200` 与 `200.00` 是同一个数，直接字符串比会把每一行都算成「改过」）、日期只比到秒（`2026-12-03` 与 `2026-12-03 00:00:00` 相同）、JSON 键排序并去尾零、文本折叠空白后忽略大小写；任一侧为空时既不算「原样采纳」也不算「改后采纳」，单独归一档、不并进分母也不从分母里减——把它塞进任一档都会让修改率随空值行数漂移。`draft_values` 为空的行（纯规则、没落草稿）修改率报「不适用」，不给一个看着像「没人用」的 0%。作废侧同步处理：取消中标、询价单关闭、供应商撤回报价（`POST /api/supplier/quote/{inquiryId}/withdraw`）要把这一行从 `status=2` 退回并记失效原因（见 AI-0-10），否则采纳率分子里留着一条已经被撤销的定标或已经撤掉的报价 | 规则 | 四个提交入口都能回写且幂等（第二次回写影响行数 0，不覆盖首次采纳人）；伪造别的单据或他人的 `aiTaskId` 时不回写、不报错、不影响提交；不带该字段的请求行为与今天完全一致；§7 的单草稿指标只靠 `ai_task_log` 算出，补货指标靠 `replenishment_suggestion.status`；构造「AI 推荐 A 供应商、人工定标 B」与「完全按推荐提交」两条数据，修改率分别算出 1/1 与 0/1，不需要任何前端上送的改动标记；对已采纳行执行取消中标后，该单不再计入已采纳分子 |
| [x] | AI-0-16 | 草稿串联（流水线，不是逐环节按钮）：上游单据确认接口先判开关，开启时在同一业务事务内只插一行 `ai_task_log`（`status=0`、`trigger_type=2`、指向下游单据），不在事务内外呼；`TransactionSynchronization.afterCommit` 把该行投给 `aiTaskExecutor`；进程中断由 `@Scheduled` 兜底扫 `status=0` 且超过阈值的行重投，Redisson 锁保证多实例只跑一次；**兜底任务只做扫描与投递，不在调度线程里执行外呼**——Spring 默认的 `TaskScheduler` 是单线程，且这条链路和过期询价、逾期检查同池，一轮最多 50 行 × 每行 5~30 秒会把那几个定时任务一起拖住，队列满时行仍留 `status=0` 交下一轮；执行前重读 `ai_global_enabled`，已关闭则置 `status=4` 跳过；同一 `(task_type, biz_type, biz_id)` 只允许一条待执行行；兜底任务跳过时要写清跳过原因（关闸 / 本环节关了 LLM / 无可用模型 / 上游单据已关闭或撤回）到 `error_msg`，不能只把行留在 `status=0` 或静默置成跳过——没有原因就没法区分「按设计没做」和「漏做了」；投递目标只认注册过的 `task_type`，上游单据确认时若下游环节未登记，直接不插行，禁止为未知环节发起一次外呼 | 规则+LLM | AI 一次 5~30 秒不会挂住审核接口、不会让审核事务陪着超时回滚；AI 失败或超时上游单据状态不变；后端进程在提交后立刻重启，草稿仍能由兜底任务生成或被明确跳过，不会静默丢失；关闭开关后不再产生新的串联行；被兜底跳过的每一行都能在 `error_msg` 里读到一个 `AiErrorCode` 枚举名；测试里给一个未登记的 `task_type` 触发上游确认，断言既没有新 `ai_task_log` 行也没有 HTTP 外呼；给兜底扫描两条滞留行，断言它只投递两次任务而不在扫描线程内发起任何外呼，队列拒收时该行仍是 `status=0` 且没有 adopt/skip 写入 |

### AI-1 采购决策段

| 完成 | ID | 任务与改动 | 引擎 | 验收标准 |
| --- | --- | --- | --- | --- |
| [x] | AI-1-1 | 评标评分引擎：价格、可供量、供货周期、配送、质保/售后、`win_rate`、`performance_score` 归一化加权；权重可配置；缺失字段降权标注 | 规则/统计 | 单测覆盖单供应商、缺字段、价格异常、权重变化；输出分项得分与理由 |
| [x] | AI-1-2 | 分店分配建议：**必须复用现有自动分配的同一套算法与同一套数据口径**（`InquiryStoreAllocationSupport.autoAllocateStores`，`InquiryStoreAllocationSupport.java:210`），不要另写一份「AI 版分配」。要点有三个同口径：① 目标量 = `min(maxSupplyQuantity, 总剩余需求)`；② 分母是**剩余需求**不是原始需求——门店剩余量 = `demand_aggregate_item.total_quantity - 同询价同明细其他中标行已分配量`（`getAlreadyAllocatedQuantity`，`InquiryStoreAllocationSupport.java:171`），用原始需求当分母会把上一家供应商已经占掉的量再分一遍，两个中标行相加直接超出门店真实需求；③ 尾差归到最后一个门店且以该店剩余量为上限，`scale=2 HALF_UP`。AI 侧只允许在这套结果上做「优先级/权重」的调整（把某店剩余量抬前或压后），不得改总量、不得改分母；AI 不可用时退回完全相同的结果，用户看不出差别 | 规则/优化 | 同一 `(quoteItemId, 已分配状态)` 下「AI 分配」与点「自动分配」的合计量相等；构造「两家供应商各中一部分」的数据，断言第二个建议的分配基数是扣减后的剩余量；分配总数 ≤ 可供量且 ≤ 剩余需求；缺口按门店可见且带「已被其他供应商分配 X」的说明；单测覆盖多门店、缺货与已部分中标三种情形 |
| [x] | AI-1-3 | 评标建议接口：`POST /api/admin/inquiry/{id}/ai-evaluation`，`@SaCheckPermission("inquiry:award")`；只读业务表、只写 `ai_task_log`；返回推荐行、得分、分配、理由、置信度与本次 `aiTaskId`。不用 GET：一次调用要等 5~30 秒并落库，GET 会被浏览器预取和代理重试，且 `AdminEndpointPermissionScanTest` 只扫 POST/PUT/DELETE/PATCH，写日志的 GET 会绕过权限门禁。判据只有一条：**落 `ai_task_log` 的接口一律 POST**；确实即算即显、不落日志也不产生草稿的预览接口才可以用 GET（此类接口要显式声明不落日志，否则将来有人加了一行落库就悄悄绕开门禁）。另外本接口要接受 `abstain` 语义：开关关闭、本环节关了 LLM、无可用模型三种情况都返回 200 + 结构化标识与纯规则结果，不能返回 4xx——前端要能区分「AI 没开」和「AI 挂了」 | 规则+LLM | 不写业务表；AI 关闭返回禁用标识；无可用模型时只回规则得分；改成 POST 后被 `AdminEndpointPermissionScanTest` 纳入写接口校验并通过；响应带 `aiTaskId` 供 AI-0-15 回写；关闸与开闸两种情况下的规则得分完全一致（模型不参与的那部分计算不受开关影响） |
| [x] | AI-1-4 | 对比页接入：`QuoteCompareDialog.vue`/`CompareReportPanel.vue` 增加「AI 推荐」，回填中标行、采购价、门店分配；提交沿用 `quote/select`、`update-purchase-price`、`quote-item/update-store-allocation`，其中 `quote/select` 的 `QuoteSelectVO` 带上 `aiTaskId`。**不为评标另建草稿表**：闭源版落了 `bid_suggestion` 是因为它要在总部移动端待办里聚合计数，本仓没有那个消费点，建议的可恢复性靠 `ai_task_log` 回查——数字来自 `draft_values` 的结构化引用、依据文字来自 §6.6 的 `rationale` 列；重新打开对比弹窗时调 `GET /api/admin/inquiry/{id}/ai-evaluation` 取最近一条 `status=1` 的行回填（这条只读、不落 `ai_task_log`，才符合 AI-1-3 的 GET 例外），「不再提示本次建议」走 POST 置 `status=3`。要货单/采购单一旦离开可编辑阶段，这个回查看不到旧建议属于预期，不要为此加缓存 | 前端+规则 | 人工可推翻；不新增批量写接口；`@OperationLog` 正常；采纳后 `ai_task_log` 对应行变已采纳并记采纳人；关掉弹窗再打开能看到上次建议（不重复外呼、不重复插日志行）；生成接口与回查接口在权限扫描测试里分别落在 POST 与 GET 的正确一侧 |
| [x] | AI-1-5 | 采购单草稿：`views/purchase-order/components/PreEditDialog.vue` 预填采购价、分配、备注；保存沿用 `/pre-edit-update`（`PurchaseOrderPreEditVO` 带 `aiTaskId`）；中标确认/门店分配完成后按 AI-0-16 投递串联任务，自动准备这张草稿，仍停在草稿态不创建采购单 | 规则 | 校验规则不变；草稿可编辑；不自动创建采购单；串联投递发生在事务提交后，采购单确认接口耗时不受 AI 影响 |
| [x] | AI-1-6 | 询价供应商名单建议与询价单草稿：主供/备选绑定（`product_supplier_binding.supplier_type`、`status='0'`）、中标率、履约分、供货周期（`product_supplier_binding.supply_cycle`，:302）、历史响应；规则生成，可增删；上游要货审核通过后按 AI-0-16 投递串联任务自动准备草稿，不自动发起询价。**报价截止日的建议必须给确定性算法而不是让模型「估一个」**：取该供应商历史响应时长的 P90，历史样本 = 同一 `(supplier_id, inquiry_id)` 的 `quote.quote_submit_time - inquiry_order.create_time`（`quote_submit_time` 可空，空值不计入），按本次明细商品 `inquiry_order_item.product_id → product.category_id`（:227）归类，跨类目取**最慢**那个类目；样本 < 3 条时不出 P90，退回 `inquiry_order.valid_days` 的默认 7 天并标注「历史样本不足」；过滤掉 ≤0 与 >30 天的脏样本；结果向上取整到整点。求 P90 用排序后取 `ceil(0.9*n)` 位的**最近秩法**，不要写插值——两个人用两种方式算同一个数会打架。**跨询价单取样本时用 `EXISTS` 而不是 `JOIN`**：一张询价单可含多个同类目明细行，JOIN 会把同一次响应重复计入样本，P90 会被拉长。**落地口径**：本环节是纯规则结论，不做串联、不写 `ai_task_log`——给一条算法结论造「调用记录」会把没有外呼的行混进外呼审计页；改为进建单页实时计算的 `GET /api/admin/inquiry/supplier-shortlist`，与 `ai_global_enabled` 无关，任何模型状态下都出同一份名单与截止日 | 规则 | 不自动发起询价；推荐理由可见；审核接口耗时不含 AI 调用；无可用模型时草稿仍按规则预填；截止日建议单测覆盖「1 条样本（退回 7 天）」「4 条样本取第 4 位」「含负数与 40 天脏值」「一张询价单 3 个同类目明细只算 1 个样本」四种输入 |
| [x] | AI-1-7 | 报价识别：供应商端 `pages/supplier/quote/index.vue`（上传与提交都在这页，`detail.vue` 只有详情与撤回报价）→ 附件走本轮新增的 `POST /api/supplier/quote/recognize`（multipart，不进素材库）→ 客户端传原图（微信侧压缩会把表格里的数字糊掉），服务端按 §6.4 第 5 步重编码去掉 EXIF/GPS 并卡像素与字节上限 → 按通道解析（图片/PDF 走视觉模型；Excel/CSV 先用已在依赖里的 POI 读出表格，只有表头对不齐时才把表头行送模型） → 按编码/名称/规格匹配询价明细 → 预填单价、数量、质保、备注；没对上的行逐条列出原文与原因；提交沿用 `POST /api/supplier/quote/submit`，`SupplierQuoteSubmitVO` 带上识别那次的 `aiTaskId`（AI-0-15）；表格走模型认表头时那一行记的是 `quote_sheet_mapping`，所以提交侧的采纳与撤回都按 {`quote_ocr`, `quote_sheet_mapping`} 两个码放行，只认一个会让映射行长期停在已采纳 | 多模态 | 不静默丢行；结果可编辑；原数量/绑定/锁校验不变；模型门禁按实际通道判：视觉路径要求 `capability` 含 vision，两条路径发到云端都要求 `sensitivity_level≥2`（含价），否则提示改用本地模型；表格能被 POI 完整读出时不送模型也算识别成功；上传前给供应商一次明确告知；带 EXIF/GPS 的样本经服务端重编码后元数据为空，超像素或超字节的图片被拒收且不发起外呼；识别范围只含该供应商自己上传的附件与本次询价的明细，响应里不出现其他供应商的名称与单价；提交后那条 `ai_task_log` 变已采纳、撤回报价后退回待采纳 |
| [ ] | AI-1-8 | 门禁与 E2E：询价 → 报价 → 评标 → AI 推荐 → 调整 → 中标/分配 → 采购单草稿自动串联 → 预编辑 → 收货 | 测试 | 全链路跑通；库存、成本、审核状态无异常；AI 日志可追溯；中标确认后无需再点击即可看到采购单草稿；`quote/select` 与 `/pre-edit-update` 都能回写采纳；把模型超时后重跑，中标与采购单结果与 AI 正常时一致；关开关后同链路行为与上线前一致。2026-12-07 回验：主链路（询价 → 报价 → 识别 → 评标 → 定标 → 采购单草稿 → 预编辑）、四个切入点的显隐与采纳回写已人工跑通；「超时重跑结果一致」与「关闸后与上线前逐字一致」要各造一轮对照样本，尚未逐条回验，所以本行不勾 |

### AI-2 门店运营段

| 完成 | ID | 任务与改动 | 引擎 | 验收标准 |
| --- | --- | --- | --- | --- |
| [ ] | AI-2-1 | 需求计算引擎，取数按 §6.7 的口径表：销售净量 = `Σ sale_order_item.qty − Σ sale_return_item.qty` 且主表按生效状态过滤；可用库存 = `wms_inventory.quantity − locked_qty`（`locked_qty` 只承载调拨在途，不含采购在途）；待到货 = `purchase_order_item.quantity − Σ receiving_item.actual_quantity`；已收合格量 = `Σ (actual_quantity − damaged_quantity)`；供货周期取绑定值或历史发货-收货间隔 | 统计 | 累计量必须按 `order_item_id` 聚合 `receiving_item` 且 `deleted=0`——`purchase_order_item` 上没有累计收货列，只取最近一次会算错（`PurchaseOrderMapper.xml` 里 `SUM(ri3.damaged_quantity)` 的注释就是这个坑）；单测覆盖同一明细分多次收货、破损行、部分收货、无销售、退货、缺供货周期、取整；已收合格量不得与可用库存重复相加（收货确认即生成已入库单据）；历史 <14 天标「数据不足」 |
| [ ] | AI-2-2 | 迁移：`replenishment_policy`（含 `ignore_cooldown_days`，默认 7）、`replenishment_suggestion`；菜单 `replenishment` 与动作码 `replenishment:view/generate/ignore/policy`；授权角色 1/2 | SQL | 脚本可重复执行；按 `menu_code` 定位，不写死菜单 ID；头部含依赖自检；不设 `replenishment:adopt`——采纳动作在门店端的建要货单接口，管理端没有对应写接口，挂上去就是一个无人调用的权限码 |
| [ ] | AI-2-3 | 生成任务：管理端手动生成 + `@Scheduled` 每日生成；Redisson 锁防重；按 `as_of_date+store+product` 幂等；每次运行按门店落一行 `ai_task_log`（`trigger_type=1`）代表本批草稿，生成的建议行统一指向它的 `id`；生成前按 §6.7 的忽略冷却规则跳过冷却期内的 `(store_id, product_id)`；开关关闭时任务直接跳过且不产生新行 | 规则 | 同日重复生成不重复行；多实例只跑一次；关闭后不再产生新建议与外呼；标「已忽略」后 N 天内同门店同商品不再出现新建议行 |
| [ ] | AI-2-4 | 门店智能要货：在 `StorePurchaseRequestController` 增加只读接口 `GET /api/store/purchase-request/suggestion-list`（建议表就近放 `module/purchase`，不另起模块；按 Token 门店过滤，出参 DTO 只有建议行 `id`、商品、`suggested_qty`、`status` 与固定模板文案，类里不定义 `reason`）；`pages/store/inquiry/new.vue` 增加「按建议填充」，可改；提交沿用 `/api/store/purchase-request/create`，`StorePurchaseRequestCreateVO.items` 带可空 `suggestionId`：服务层在创建事务内按 `id + store_id + status=1` 条件更新建议行为 `status=2、request_id=新单ID`，事务提交后再按各行落库的 `ai_task_id` 回写日志（§6.8）。`reason` 是 LLM 自由文本，容易写出「进价上涨」「毛利偏低」这类话，门店端一律不下发，AI 依据仅管理端可见。**采纳不是终点，还要跟随要货单失效回退**：门店撤回要货单（`StorePurchaseRequestServiceImpl.java:417` 置 `AuditStatus.WITHDRAWN`）与管理端驳回（`/api/admin/purchase-request/review`、`/batch-review`）时，把 `status=2 AND request_id=该单` 的建议行退回 `status=1` 并清空 `request_id`（清列要用 `FieldStrategy.ALWAYS` 或 `UpdateWrapper.set(col, null)`，见 AI-0-10），同时把对应 `ai_task_log` 的采纳态退回（AI-0-10）；不回退的话，门店会看到一条「已采纳」的建议挂在一张已经不存在的要货单上，而忽略冷却又把同商品挡在门外，等于把这次失效藏起来。门店端列表默认只回 `status=1` 的行，`status=2/3` 不参与「按建议填充」，但接口要返回状态供页面显示「已处理」，不要让前端靠「列表里没有」猜 | 统计 | 一键生成草稿；人工可改；抓包看门店端响应体没有 `reason` 字段、没有成本/进价/毛利字样；提交后建议行状态、`request_id` 与 `ai_task_log` 同步为已采纳，重复提交同一 `suggestionId` 不覆盖首次；带非本门店的 `suggestionId` 直接抛 `BusinessException`，不做静默忽略——那是越权引用他人数据，与伪造 `aiTaskId` 只算无效附加信息不同；撤回与驳回后建议行回到待处理且 `request_id` 确实为空（断言读的是生成的 SET 片段，不是 mock 返回值） |
| [ ] | AI-2-5 | 管理端补货建议：`views/replenishment/index.vue` 查看全部门店建议、AI 依据、忽略操作与冷却期提示、建议行状态与关联要货单、策略维护、导出；不新增管理员代建要货单接口，采纳在门店端完成。状态列的文案要能回答「我为什么看不到这条」和「它还会提醒我吗」：已忽略显示「忽略至 `ignored_until` 的日期」而不是光一个「已忽略」，否则店长第二天看到它消失会以为系统坏了；已采纳显示关联要货单号**与该单当前状态**（撤回/驳回后这里要跟着变成「已失效」），只显单号不显状态就是把一个已经撤销的采纳继续当采纳展示。忽略按钮走 `replenishment:ignore` 动作码，一次点击只改一行，不做批量忽略——批量忽略会让 §7 的忽略率在一次点击里跳变，看不出真实反馈 | 规则 | 数据范围正确；菜单与权限生效；忽略只影响该 `(store, product)` 的建议生成，不改库存与要货单，且写入的是 `ignored_until` 而不是靠 `update_time`；管理端可见完整 AI 理由；门店采纳后该行状态与要货单号在这里可核对，要货单撤回后这一行回到待处理并给出失效说明；同日重复生成不把 `status=2/3` 的行改回待处理 |
| [ ] | AI-2-6 | 收货预填与差异：`pages/store/receipt/index.vue` 按采购/发货信息预填预计数量，实收与预计差异高亮，异常上报草稿沿用现有提交 | 规则 | 实收仍由门店填写；不自动入库；异常链不变 |
| [ ] | AI-2-7 | 盘点提示：`pages/store/stocktake/count.vue` 与盘点详情对差异大、负可用、长期零动销做提示 | 规则 | 提示可关闭；不自动改账；审核仍按实时库存重算差异 |
| [ ] | AI-2-8 | 销售导入映射：`views/sales/order/index.vue` 支持任意表头映射到固定列序，商品按编码/名称/规格匹配，预览未匹配行；表头样本送模型前剔除顾客与会员列；提交沿用 `importSales` | 规则+LLM | 不静默丢行；整批事务语义不变；未匹配可手工修正；含个人信息列时先脱敏 |
| [ ] | AI-2-9 | 门禁与 E2E：录入/导入销售 → 生成建议 → 门店采纳 → 审核 → 汇总 → 询价 → 发货 → 分两次收货（其中一次含破损）→ 重跑建议 → 库存/流水核对 | 测试 | 库存不变式成立；成本快照正确；两次收货后待到货按累计值算准、破损不被计为到货；门店端响应无 AI 理由文本；忽略后次日不再出现同品项建议；日志无个人信息原文 |

### AI-3 协同分析段

| 完成 | ID | 任务与改动 | 引擎 | 验收标准 |
| --- | --- | --- | --- | --- |
| [ ] | AI-3-1 | 异常处理草稿：异常详情生成分类、处理建议、回复草稿；发送沿用现有响应接口；收件人姓名与手机号不上送 | LLM | 不自动发送；草稿可编辑；操作留痕 |
| [ ] | AI-3-2 | 审批风险摘要：要货审核弹窗、采购单详情显示超历史、重复、紧急、库存覆盖不足等提示 | 规则+LLM | 摘要不替代人工审核；不新增自动审批 |
| [ ] | AI-3-3 | 报表语义层问答：先定义指标与维度，自然语言 → 受控查询描述 → 现有 Mapper；禁止模型生成裸 SQL；按角色与门店限制；问答内容不落业务原文；如需逐字输出再评估 SSE | LLM+固定指标 | 越权查询被拒；指标与现有报表一致 |
| [ ] | AI-3-4 | 周报摘要：按周汇总采购、库存、销售毛利，生成文字摘要，只读可导出；云端模型场景下金额先做区间化 | LLM | 数字与报表口径一致；不落业务表 |
| [ ] | AI-3-5 | 采纳效果与安全审计视图：单草稿场景按 `ai_task_log`、补货场景按 `replenishment_suggestion.status` 统计各 task_type 的生成、采纳、忽略、修改，以及 `SENSITIVE_BLOCKED`/失败原因分布和串联行的执行情况；`ai_task_log` 保留期清理（默认 180 天，已采纳行同规则清理）。修改率这类要回查业务既成事实的指标，走**一个窄接口 + 每环节一个实现**（如 `AdoptionEvidenceProbe.supports(taskType)` / `loadDraftVsActual(taskLogId)`），指标 Service 只注入这个接口，**不得直接 import 各业务 Mapper**——否则报表层和询价/采购/销售三个模块耦死，后面任何一个明细表改名都要动指标 SQL，而指标 SQL 恰恰是最没人回头验的一类代码。实现类用 `@Component` 装配，并加一条断言：枚举里的每个 `task_type` 要么有对应探针，要么被显式登记为「即用即失，无既成事实可比」，两者都没有就让测试变红，别等页面上出现一个永远空的 0%。展示口径只有三句话，且**不得出现表名、列名、枚举名这类开发者标识**：「已按建议执行 / 与建议不同（差多少）/ 无可比对的实际单据（不计入分母）」 | 规则 | 口径固定且只依赖 AI-0-15 的回写与 §6.7 的建议行状态；不采集个人敏感信息；清理只删日志行不动业务数据与建议表；`mvn test` 里有一条用例遍历 `AiTaskType` 断言探针覆盖或显式豁免；把某个探针实现注释掉，构建即失败；页面文案在人工通读里读不出任何字段名 |
| [ ] | AI-3-6 | 门禁与 E2E：异常处理、审批摘要、报表问答、周报各跑一条真实链路 | 测试 | 无越权、无自动写、无敏感外发；拦截用例可见证据 |

## 6. 公共设计

### 6.1 客户端实现契约

不用 Spring AI：本项目只需要一个「发结构化 JSON、收结构化 JSON」的出网调用，Spring AI 会带进各家 provider SDK、retry 与 `micrometer-observation`，而 AGENTS.md 明确不引运维监控组件。薄客户端约 250~300 行，换来的是零新增依赖与可控的降级路径。

分层与职责：

| 类 | 职责 |
| --- | --- |
| `AiClient` / `JdkAiClient` | 唯一 HTTP 出口：`HttpClient` 单例复用（线程安全、自带连接池）、HTTP/1.1、`Redirect.NEVER`（防 302 把密钥带到别的 host）、connect 5s、请求超时按模型配置 |
| `AiGateway` | 唯一业务入口：判开关 → 选模型 → 调用脱敏 → 发请求 → 校验响应 → 写 `ai_task_log` → 任何失败都返回空结果，不抛给业务 |
| `AiModelResolver` | 按能力与数据分级从 `ai_model` 选记录，返回带解密后密钥的临时对象，不缓存 |
| `AiCredentialCipher` | AES-GCM 加解密 `api_key_cipher`，口令来自 `AI_CREDENTIAL_KEY` |
| `AiDataSanitizer` | 见 §6.4 |
| `AiTaskLedger` | `ai_task_log` 的唯一写入点，`REQUIRES_NEW` 独立事务 + 先脱敏后截断，见 §6.6 |
| `AiFailureText` | 失败结论归一（cause 链辨根因 → 状态码翻人话 → 替换密钥 → 脱敏 → 截断），网关与连通测试共用，规则见本节末段 |
| `AiErrorCode` | 稳定错误码枚举，前端按码给文案 |

地址规范化不能只「去尾斜杠补一段路径」，管理员粘贴的是控制台里的整串，常见形态有四种，拼错时上游回的是 404 `not_found_error`（密钥校验通过之后才找路由），现场看不出是自己拼错还是对方没这个型号，闭源版就误判过一次。规则定死三条：① 保存时先剥掉误粘的端点后缀（`/chat/completions`、`/completions`、`/embeddings`、`/models`）与尾斜杠，落库只存基址；② 基址已带版本段（`/v1`、`/v2`、`/v4` 这类 `/v数字` 结尾）时只补 `/chat/completions`，不带版本段时补 `/v1/chat/completions`；③ 拼接结果禁止出现 `/v1/v1`、禁止以 `/completions/` 这类斜杠收尾。这三条要配一张「输入基址 → 期望完整 URL」的表驱动用例（覆盖 `https://api.deepseek.com/v1`、`https://dashscope.aliyuncs.com/compatible-mode/v1`、`https://open.bigmodel.cn/api/paas/v4`、`http://localhost:11434/v1`、裸 `https://api.openai.com`、`http://192.168.1.20:3000`），别靠"看起来对"。协议侧同样在保存时按 `endpoint_type` 判，不留到运行时才发现连不上：云端（1/2）只允许 https，本地/内网（0）允许 http——上面那列 `http://localhost:11434/v1` 与 `http://192.168.1.20:3000` 就是靠这条才接得进来，把它们一并禁掉等于把 Ollama/vLLM 挡在门外（AI-0-4、SECURITY.md 与本节用例都以 `endpoint_type` 为准，不是「http 一律拒」）。

错误码与处理：

| 码 | 触发 | 处理 |
| --- | --- | --- |
| `AI_DISABLED` | 数据库总开关关闭，或本环节在 `ai_llm_disabled_tasks` 里 | 短路返回，不外呼、不新建日志行；已存在的串联行按 AI-0-16 置 `status=4` 并记这一句原因 |
| `NO_MODEL` | 没有满足能力与分级要求的启用模型；`requireJson` 的任务找不到 `supports_json_mode=1` 的模型也算 | 回退纯规则结果，提示去模型管理；与上一行同样不新建日志行 |
| `SENSITIVE_BLOCKED` | 出网前复扫命中 S3 规则，或任务声明的分级高于登记分级 | 中止调用，落一行 `status=4` 与 `blocked_fields`（§6.4 第 6 步），不落原始 payload |
| `TIMEOUT` / `UPSTREAM_5XX` / `RATE_LIMITED` / `CONN_ERROR` | 网络与上游 | 只有这几类允许重试，次数上限由 `ai.retry` 决定（默认 1 次），退避按次递增（第 1 次 1s、第 2 次 3s）；重试仍失败即降级返回规则结果 |
| `UPSTREAM_4XX` / `UPSTREAM_AUTH` | 401/403/400 | 不重试，列表标记模型待检修 |
| `BAD_JSON` / `TOKEN_LIMIT` | 响应不可解析、响应 `finish_reason=length` 导致 JSON 被截断（`max_tokens` 配小了）。HTTP 200 却空正文也算这一类，但结论串要按 `finish_reason` 分开说：`length` 是「上限全部耗在思维链上」，其余把原因值带出来（超长的脏值不带），否则管理员只能看见「内容为空」而往网络上查 | 不重试，草稿置空 |

响应解析分两条路径，不按「兜底顺序」写：`requireJson` 的任务必须带 `response_format={"type":"json_object"}` 且只接受可完整反序列化的对象，解析失败就是 `BAD_JSON`，不去截花括号；不要求结构化的一次文字（摘要、回复草稿）才允许截取首个 `{` 到末个 `}` 兜底。两条路径都要过 AI-0-7 的字段回查——真正的防幻觉关口是回查，不是提示词。

出网要扫，**入站同样要扫**，两次的处置不同：出网前命中 S3（手机号、证件号、卡号、邮箱、凭据字段）直接中止、记 `SENSITIVE_BLOCKED`；模型回复里再出现这类串时**整条结果丢弃**（不落值、按失败降级），不是「打码后照样交付」——模型能把上送时已剔除的内容从上下文或训练数据里编回来，替换成 `****` 之后那条理由照样能被人拼出原意，而它已经进了审计表。商业口径词（词表见 §6.4 第 7 步，本文不再列第二份）按发起端处理：管理端原样保留，门店端与供应商端隐去后再交付，且这一层只作为第二道兜底，不替代「门店端与供应商端出参类不定义 `rationale` 字段」这条硬约束——出参类里没有的字段，前端拿不到，隐词只是在防「同一个词出现在备注或模板文案里」。要做隐词就必须知道发起端，所以 `ai_task_log` 要落一列调用来源端，不能只在日志文本里带一句。隐词的对象是模型生成的说明性文字，不是业务数值，也不是发端自己上传内容的解析回显：报价识别出的单价、数量、备注本来就是这家供应商自己的数据，回显给他不属于下发，按词删掉只会把功能做坏；供应商之间看不到彼此报价靠取数范围（只解析本次询价该供应商自己的明细与附件）保证，不靠删词。

失败结论只在一处生成（`common/ai` 里一个归一方法，连通测试与网关共用）：先沿异常 cause 链辨出网络根因（**深度上限 8 层**，防止自引用链死循环），再按 HTTP 状态码翻成给人看的短句，上游给了原因句就一并带上。JDK `HttpClient` 的超时是 `HttpTimeoutException` 套在请求方法里，直接 `e.getMessage()` 会得到一句框架术语（形如 `request timed out after 15000 ms`），管理员看不出是密钥错、模型名错还是地址不通，这一句在闭源版就出现过（401 只剩「401 -」）。状态码到处置动作的映射固定成一张表，别让每个调用点自己猜：401 = 密钥无效或未开通服务（重新复制密钥）、403 = 密钥无权调用该型号（未开通/已停用/额度用尽）、404 = 端点路径或型号名不存在（核对基址与型号名）、400 = 请求被拒（多为型号不被接受）、429 = 频率或配额耗尽（稍后重试）、5xx = 上游异常、其余 = 端点返回错误；响应体是 HTML 时要说明「返回的是网页而不是模型应答，通常是被网关重定向到登录页」，并把整段 HTML 收起来只留一句结论。上游 JSON 里的原因句按 `error.message → message → errmsg → error_msg → error_description` 的顺序取第一个非空，取不到就不编。同一句结论同时进 `ai_task_log.error_detail` 与连通测试结果列，两处不许各写一份。**加工顺序定死为「先替换明文密钥 → 再脱敏 → 再按列宽截断」**：把这三步写反的后果是静默的——先截断会把手机号、卡号切成正则认不出的形态（脱敏形同没做），漏掉替换会把 `api_key` 原样留在给前端看的错误提示里，而这两处都不会报错。

多模态：`content` 数组内 `text` + `image_url`。本地模型直接内联 `data:image/jpeg;base64,...`（先按 §6.4 第 5 步在服务端重编码并压到 ≤1.5MB；客户端压缩只省流量，不构成元数据清理）；含价附件一律走 base64，不生成免登录的文件签名 URL。

线程模型：AI 调用一次 5~30 秒，与操作日志共用的 `taskExecutor` 会互相拖累，所以单独一个 `aiTaskExecutor`（core 2 / max 4 / 有界队列）。管理端点击类同步等（超时即降级返回规则结果）；每日补货、批量识别和上游单据确认后的串联一律异步，先写 `ai_task_log.status=0` 再投执行。串联行必须与业务事务一起提交、在 `afterCommit` 之后才发起外呼，不能让审核接口等 AI（AI-0-16）。

提示词管理：`resources/ai/prompt/{task_type}.txt` + 代码内版本号，落进 `ai_task_log.prompt_version`，出问题能定位是哪版提示词。

### 6.2 数据库开关

| 载体 | 谁能改 | 关闭后的表现 |
| --- | --- | --- |
| `sys_config` 键 `ai_global_enabled` | 管理员在「AI 管理」页切换 | AI 接口返回 `AI_DISABLED`，`AiGateway` 直接短路，不查模型、不脱敏、不外呼、不落新日志 |
| `sys_config` 键 `ai_llm_disabled_tasks` | 同一页按环节勾选，值是逗号分隔的 `task_type` | 该环节的大模型不再调用，规则与统计产出照常；纯规则环节（名单建议、门店分配、盘点提示）出现在这个串里时保存被拒——允许打开一个永远不生效的开关，比直接报错更坏 |

开关的读取只有三种结论，且都不抛异常：行缺失、`status=1`（参数行被禁用）、`config_value` 非 `'1'`。前两种在页面上都是「未启用」，但排障时必须分清——管理员删过参数行和关过参数值是两件事，日志里要能看出是哪一种。`sys_config` 整张表读不到（老库没跑迁移）同样判未启用，此时现场表现应当是「AI 起草处处不可用」，不是把参数页或别的模块一起拖成 500。

开关切换记录在 `sys_config` 的更新日志里（`@OperationLog`），不额外建审计表。低流量私有化部署，状态读取直接查库，不做跨实例缓存广播，因此改完开关对下一次判定立即生效，不存在陈旧窗口。**这是一条有代价的取舍**：AI 判定在业务链路上，每次判定一次 `SELECT` 是当前的成本上限，本项目流量下可以接受。将来若为性能改成进程内快照，必须同时补三件事，否则就是「页面显示没关、某台机器一直在外呼」这种没有异常信号的静默失效——`snapshotLoadedAt` 之类的新鲜度字段要进出参、要有每实例的定时对齐（不能用共享调度池）、读不到库时沿用上一次快照并 WARN，不把「读不到」当成「关」。

关闭后的语义定死为「隐藏入口、保留数据、业务照常」，四层各自说清：

1. **外呼停**：不建立连接、不产生新的 AI 值；`status=0` 的待执行串联行置为跳过。
2. **业务不停**：规则与统计类产出照常（补货建议、门店分配、名单与截止日建议），提交、审核、定标、作废都不加前置判断，也不弹「请先开启 AI」。
3. **读侧同样过闸**：库里已存的 AI 值（`replenishment_suggestion.reason`、`ai_task_log.draft_values` 回填的推荐行）在总闸关闭时**只在服务端出参屏蔽**并给一个显式 `aiDisabled=true`，库里字节不动。三条子口径：不返回空列表（规则基准不经总闸，那一屏仍要有可看的行，清空整屏等于拿 AI 开关去关业务功能）；屏蔽不落在前端 `v-if`（接口能被直接调）；从没生成过 AI 值的行不许改写入库的说明文案——给不存在的历史造一句「上次的建议不再展示」是往回写假账。
4. **例外要说清**：`POST /api/admin/ai/model/{id}/test` 是管理员的配置动作，载荷不含业务数据，关闸时照旧外呼——总闸管的是「起草」，不是「配模型」。若关闸后连连通测试都不能用，等于把配置页锁死，管理员再也开不回来。

没有配置任何模型时返回 `NO_MODEL`，同样不发起外呼。开闸时不校验「是否已有可用模型」：**闭源版是反过来的**——它在保存总闸时要求快照已就绪，否则拒绝开启。我们不照抄，因为现场常常是先开总闸再配模型，拒绝保存只会让管理员去翻日志找原因；未就绪与已关闭在出参里是两个字段（`enabled` / `ready`），不能合并成一个布尔，且 `ready=false` 要带一句成因（没有启用模型 / 默认模型连不通 / 没有模型放开到本次所需分级），否则页面上「未就绪」和「已开启」看起来是同一个状态，处置动作却完全不同。

### 6.3 模型注册表 `ai_model`

| 字段 | 说明 |
| --- | --- |
| `model_name` | 展示名，如「本地 Qwen2.5-14B」 |
| `provider` | `openaiCompatible` / `ollama` / 其他 OpenAI 兼容实现 |
| `endpoint_type` | 0-本地/内网、1-国内云、2-海外云；决定脱敏与数据分级默认策略 |
| `base_url` | 云端（`endpoint_type` 1/2）只允许 https，本地/内网（0）允许 http 明文，否则本机 Ollama/vLLM 接不进来；由管理员填写，请求目标即该值 |
| `api_key_cipher` | AES-GCM 密文；接口只返回掩码，空值提交表示不变更 |
| `model_id` | 传给接口的实际模型标识 |
| `capability` | 能力位：chat、vision；报价识别只选含 vision 的模型 |
| `supports_json_mode` | 连通测试探测结果，决定是否下发 `response_format`；探测未探明（超时或回复不是完整对象）时由管理员按厂商文档显式声明，改过连接信息仍一律清零重测——表单带过来的旧值不算对新端点的确认 |
| `sensitivity_level` | 该模型允许上送的最高数据分级（1 或 2），默认 1 |
| `max_tokens`、`timeout_ms`、`temperature` | 调用参数，逐模型可不同。`timeout_ms` 填 0 表示沿用系统默认，本地大模型首字慢要能单独放宽；**连通测试用一条固定短超时（20s，本地模型首次加载权重就要十几秒）的最小请求，不受 `timeout_ms` 影响**，否则有人把本地模型调成 600s 之后，「测试连通」按钮会转十分钟才给结论。探针的回复上限同样固定且不跟着 `max_tokens` 走下限——它取 128 而不是几个 token，因为思考模型会先把这段预算花在思维链上，预算太小会把能用的端点报成「正文为空」 |
| `priority`、`status`、`is_default` | 排序、启停、默认标记；`status` 沿用仓库配置类表的约定 0-启用 1-停用（单据表的 0 另有含义，不要照抄）；文本与视觉各一个默认 |
| `last_test_status/time/msg` | 连通测试结果，失败不允许启用；结果句按 §6.1 的归一方法生成，且必须先替换明文密钥再入库，这一列会被列表页直接渲染 |

`sensitivity_level` 的新增表单一律从最保守一档起（默认 1），不给「默认放开价格与成本」的余地：以后表结构升级、代码支持更多分级，都不能替管理员放开成本数据的出境范围，必须他在这一行上显式改。`supports_json_mode` 同理按厂商文档如实勾选，不默认打开——勾选位一旦默认放宽，AI-0-7 的「不支持就拒发」就形同虚设。

选择顺序：调用方声明所需能力（chat/vision）+ 本次任务的数据分级上限 → 过滤 `status=0` 且 `capability` 命中且 `sensitivity_level` 足够的模型 → 取 `is_default`，否则按 `priority`。选不到模型时返回「无可用模型」，业务侧走纯规则结果，不降级绕过脱敏。

### 6.4 数据分级与脱敏

| 级别 | 内容 | 上云策略 |
| --- | --- | --- |
| S1 内部 | 商品编码/名称/规格/分类、数量、日期、单据号（散列后）、门店与供应商的匿名代号 | 允许，默认 |
| S2 商业敏感 | 供应商报价单价、采购价、成本、毛利、结算条款 | 默认只允许 `endpoint_type=0`；云端需管理员把该模型 `sensitivity_level` 提到 2 |
| S3 个人与凭证 | 手机号、姓名、邮箱、地址、身份证、微信 openid、密钥、附件里的聊天与截图 | 永不进入 prompt；只能以「存在某类信息」的中性描述参与 |

`AiDataSanitizer` 处理顺序（每一步都可单测）：

1. 字段白名单构造 payload，禁止序列化整个 entity/DTO，未登记字段不出境。
2. 主体匿名化：供应商 → `供应商#{n}`、门店 → `门店#{n}`、操作员 → `操作员#{n}`；映射表仅在本次调用内存活，结果回填真实主体后才返回前端。
3. 正则打码：手机号、身份证、邮箱、银行卡、固话、带 token 的 URL。
4. 分级拦截：目标模型 `sensitivity_level` 不足时，S2 字段整列剔除，只允许保留派生的相对量（归一化得分、排名、区间）；剔除后仍能出结论就照常调用，剔除后拿不到必需输入就整次拒发并回「无可用模型/数据不足」（与 AI-0-6 第 3 条、AI-1-3 的 abstain 同一口径），绝不「降一档照样送」。
5. 附件最小化：只传必要页/区域，不整包上传。**EXIF 与 GPS 的清理必须落在服务端重编码那一步**（解码 → 限长边 → 重打 JPEG/PNG，元数据随之丢弃），客户端「已清理」不算数：上传接口是公开的，压缩参数由调用方控制，微信侧的临时文件本身就可能带定位信息，只在提示词里写「请勿包含位置」挡不住任何字节。重编码前先卡上限：长边 ≤2048、总像素 ≤4000 万、单文件 ≤8MB，超限直接拒收并提示重新拍照，不发起外呼。像素上限管的是解码时的内存放大——几百 KB 的图解开可以是几十亿像素，一张就能把 `aiTaskExecutor` 那 2~4 个线程连队列一起拖死，而这条链路没有任何监控会告诉我们。PDF 只做「按页渲染成位图再交给同一次视觉调用」，不抽文本层：报价单 PDF 的文本流顺序不等于表格的行列顺序，抽出来的字比图像更容易被模型接错列；渲染用 PDFBox 3.0.1（根 `pom.xml` 的 `pdfbox.version`），这是 AI 链路唯一新增的第三方依赖，最多取前 3 页、DPI 夹在 60~150，单图字节预算按页数分摊。
6. 出网前复扫：再跑一遍 S3 规则，命中即中止，记 `status=4`、`error_msg=SENSITIVE_BLOCKED`、`blocked_fields`。
7. 入站过滤与按端隐词（词表以本条为准，§6.1 只讲处置分级）：模型返回内容与错误信息写日志前先过一遍 S3 规则——命中即整条丢弃、按失败降级，不做打码后交付（详见 §6.1）；未命中 S3 时再按**发起端**扫一遍商业词表（进价、采购价、成本、毛利、毛利率、单价、报价、结算条款、供货价），管理端原样保留，门店端与供应商端把命中词句隐去后再交付。理由文本是模型写的中文，「不出成本进价毛利」的字段裁剪挡不住它，所以门店端与供应商端一律不下发模型生成的自由文本，只下发结构化数量与固定模板文案；词表过滤是兜底，不构成把 AI 理由开放给门店端的放行条件，也不作用于业务数值与该端自己上传内容的解析回显（见 §6.1 末段）。
8. 版本化：`sanitizer_version` 随日志落库，规则调整后能区分是哪一版脱敏结果。

### 6.5 配置项（yml，开关与连接信息不在此）

| 配置 | 默认 | 说明 |
| --- | --- | --- |
| `ai.credential-key` | `${AI_CREDENTIAL_KEY:}` | 模型密钥加密口令，缺失或 <32 字节时无法保存模型 |
| `ai.log-payload` | `false` | 排障用；开启也只允许记脱敏后摘要 |
| `ai.default-timeout-ms` | `15000` | 模型未单独配置时的超时 |
| `ai.retry` | `1` | 仅网络与 5xx 类错误重试，超限即降级 |
| `ai.mock` | `false` | 本地开发用，返回固定 JSON，不产生任何外呼 |
| `ai.log-retention-days` | `180` | `ai_task_log` 保留期 |

### 6.6 ai_task_log

| 字段 | 说明 |
| --- | --- |
| `task_type` | 例如 `quote_ocr`、`quote_sheet_mapping`、`bid_evaluation`、`replenishment`、`abnormal_reply` |
| `biz_type`、`biz_id` | 关联单据类型与 ID |
| `trigger_type` | 0-手动点击、1-定时批量、2-上游单据串联；值 2 的行在业务事务内以 `status=0` 写入，串联执行完再更新，等同于轻量 outbox，不另建表 |
| `store_id`、`supplier_id` | 数据边界，可空 |
| `end_code` | 发起端（管理后台 / 门店端 / 供应商端）。§6.1 的入站商业词按端处理要用它，审计也要能看出是哪一端触发的外呼，所以必须落库，不能只在日志文本里带一句 |
| `need_level` | 本次请求声明的数据分级（1/2）。拦截类记录离开这一列就没法复核「当时为什么放行了 S2」，模型表里的 `sensitivity_level` 后来被改过也查不回来 |
| `model_id`、`model`、`prompt_version` | 用的是哪条模型记录与提示词版本，便于回滚。`model` 存**当时的显示名快照**：模型改名或被删除后，历史行仍要能看出当时用的是哪个，只留 `model_id` 在删行之后就变成孤儿引用；需要区分厂商时把厂商一并写进这一串显示名（如「深度求索 · deepseek-chat」），不为它另设列——多一列就多一个「这列会不会变成第二真相」要回答的问题 |
| `sanitizer_version`、`payload_digest`、`masked_chars`、`blocked_fields` | 脱敏证据：只存摘要与计数，不存原文 |
| `prompt_chars`、`reply_chars` | 出入长度，只记字符数不记内容。新增任何一列前都要能回答一句「这列会不会变成业务数据的第二落地点」，`ai_task_log` 一旦存过原文，§6.4 的整套脱敏就只是给备份文件添乱 |
| `rationale` | 模型给出的依据文本，过完 §6.4 第 7 步入站过滤才写，仅管理端下发（门店端与供应商端的出参类不定义这一字段，见 AI-0-10）。这一列不是可选项：AI-1-4 要支持「关掉弹窗再打开还能看到上次建议与理由」，而 `draft_values` 按 AI-0-9 只装结构化引用、明确不存自由文本，没有这列依据就只能现调一次模型，串联与回查都失去意义。它只做人读的解释，不参与任何指标计算，随 §6.5 的保留期一起清理。与 `ai.log-payload=false` 不冲突：那一档管的是业务表原文，模型文本里出现我们上送过的数值不算原文，出现 S3 串则整条丢弃、这一列也不落（§6.4 第 7 步） |
| `status` | 0-待执行/生成中、1-已生成、2-已采纳、3-已忽略、4-失败或跳过（出网前拦截 `SENSITIVE_BLOCKED`、外呼失败、串联跳过都在这一档，具体原因看 `error_msg` 的枚举名；`AI_DISABLED`/`NO_MODEL` 只出现在串联行 `0→4` 的更新上，手动点击被短路时不新建行，见 §6.1）。**不设「已失效」状态值**：取消中标、要货单撤回、询价单关闭、供应商撤回报价都是把 `status=2` 退回 `status=1` 并在 `error_msg` 记一句失效原因（AI-0-10、AI-2-4），这样这一行重新回到「待处置」而不是被统计吃掉。批量任务（补货）的这一行只反映整批生成与「至少一行被采纳」，单行的忽略/采纳记在 `replenishment_suggestion.status`，不把批量行置为 3 |
| `confidence` | 0~1，低置信度前端标红；只做界面标红与抽样复核，不参与任何放行判定 |
| `input_digest` | 输入摘要，用于幂等 |
| `duration_ms`、`token_input`、`token_output` | 成本观察。**拦截类与未外呼的行 `duration_ms` 记 0**，不能把「本地判断花了几毫秒」算成调用延迟，否则平均延迟被大量拦截行稀释，真正变慢的模型看不出来 |
| `adopted_by`、`adopted_time` | 采纳人与时间，由 AI-0-15 在提交成功后以 `status 1→2` 的条件更新写入，重复回写不覆盖首次 |
| `error_msg` | 失败原因（脱敏后） |

写入走独立事务（`Propagation.REQUIRES_NEW`）并由调用方吞异常：业务动作失败回滚时，那次拦截或失败的记录必须留下来——和 `sys_log` 同理，「审计随业务一起消失」是最坏的一种安静失效；反过来记账失败也绝不能把业务带崩，只 warn。

### 6.7 补货策略与建议表

`replenishment_policy`：`scope_type`（0 全局/1 门店/2 分类/3 商品）、`scope_id`、`lookback_days`、`review_days`、`service_level`、`min_order_qty`、`ignore_cooldown_days`（默认 7）、`enabled`。

`replenishment_suggestion`：`as_of_date`、`store_id`、`product_id`、`avg_daily_qty`、`daily_stddev`、`lead_days`、`available_qty`、`pending_recv_qty`、`received_qty`、`damaged_qty`、`safety_qty`、`suggested_qty`、`status`（0 数据不足/1 待处理/2 已采纳/3 已忽略）、`ignore_time`（忽略动作发生时间，忽略时写、其他状态恒空）、`ignored_until`（= `ignore_time + 当时的 ignore_cooldown_days`，冷却到期比较列）、`reason`（模型依据，仅管理端下发）、`request_id`（采纳后生成的要货单 ID，由 AI-2-4 回写）、`ai_task_id`（本次批量生成对应的 `ai_task_log` 行，同一批建议共用一行，采纳回写按它反查）。门店端看到的说明由后端按固定模板拼装，不额外存一列文案，避免两列口径漂移。列名与出参名的对应关系只此一套：`reason` 是建议表与 `ai_task_log` 侧的库列名，进管理端 DTO 时映射为 AI-0-10 统一的 `rationale`，不再起第三个名字。

取数口径五行（AI-2-1 的实现即按此写，单测按此断言）：

| 量 | 取数 |
| --- | --- |
| 期间需求 | `Σ sale_order_item.qty − Σ sale_return_item.qty`，主表过滤 `status='0'`（生效）且 `deleted=0`；销售按 `sale_order.sale_time` 归期、退货按 `sale_return_order.return_time` 归期，回溯 `lookback_days` |
| 可用库存 | `wms_inventory.quantity − locked_qty`；`locked_qty` 只承载调拨在途，采购在途不在这里 |
| 待到货 | `purchase_order_item.quantity − Σ receiving_item.actual_quantity`，`Σ` 按 `order_item_id` 聚合并过滤 `deleted=0`；只算未完结的明细（`purchase_order.status ≠ 5-已完结`，该表没有作废态，退款终态也停在 6-履约异常），结果取 ≥0 |
| 已收合格量 | `Σ (actual_quantity − damaged_quantity)`，等于入库量，已经体现在可用库存里，不能再与待到货相加；`damaged_quantity` 是「实收里不可销售的部分」，只作损耗展示与提示，不参与到货预期 |
| 供货周期 | `lead_days` 两条来源，顺序固定：**先看绑定**——`product_supplier_binding.supply_cycle`（`supply_chain.sql:302`，int 天）过滤 `status='0' AND deleted=0`（`status` 列本身是 `varchar(32)`，现有 Java 代码传的是整数 0、靠 MySQL 隐式转换匹配，新写 SQL 一律带引号），该商品有多个供应商时取主供（`supplier_type=0`）那一行，无主供取全部启用绑定的最大值（保守），不做均值；**绑定缺失才回查历史**——按 `(purchase_order_fulfillment.order_id, store_id)` 取 `MIN(delivery_time)`（:423）到 `receiving_record.receiving_time`（:741）的天数，样本剔除 `abnormal_placeholder=1`、`receiving_time IS NULL`、间隔 ≤0 与 >30 天的行，与 AI-1-6 用同一个最近秩法取 P90（一个环节只允许一个口径，别一处均值一处百分位），样本 <3 条即视为取不到；两者都没有时标 `status=0` 数据不足，不硬填默认值 |

`purchase_order_item` 没有累计收货列，任何「取一次收货行」的写法在多轮收货下都会算错，聚合口径以 `PurchaseOrderMapper.xml` 里 `SUM(ri3.damaged_quantity)` 的现有写法为准。

公式里的量都有确定来源，缺一个就写不出可断言的单测：`avg_daily_qty` = 期间净需求 / `lookback_days`，分母按日历天摊而不是「有销售的天数」，否则低频商品的日均会被虚高、建议量成倍偏大；`daily_stddev` 同按 `lookback_days` 个日历天（含零销售日）求标准差；`safety_qty` = `Z × daily_stddev × √(lead_days + review_days)`，`Z` 由 `service_level` 取值（90%→1.28、95%→1.65，未配置按 90%）。

建议量 = `max(0, avg_daily_qty × (lead_days + review_days) + safety_qty − available_qty − pending_recv_qty)`，再按 `min_order_qty` 与商品包装取整；历史不足 14 天、`lead_days` 取不到时不出建议行数值，只落 `status=0` 数据不足。

唯一键 `(as_of_date, store_id, product_id)` 加仓库惯例的 `IF(deleted = 0, 0, NULL)` 表达式，只保证同一天同一门店同一商品一行，不含状态。因此「已忽略」必须靠冷却判断而不是唯一键生效：店长今天忽略的是 12-03 那一行，12-04 会照常长出新一行，唯一键挡不住跨日期重复。生成前先查该 `(store_id, product_id)` 是否存在 `ignored_until > CURDATE()` 的行，命中则本轮直接跳过；否则店长忽略一次、第二天又会长出一行，一年三百多次重复提示，是最容易被整体关掉这个功能的体验问题。

**冷却判断不能拿 `update_time` 当忽略时间**：`update_time` 是 `ON UPDATE CURRENT_TIMESTAMP`，同一行只要被任何一次重算或字段编辑碰过就被刷新，冷却期会随「当天有没有再跑一次」无限延长；跨行判断还要额外区分「这行是被忽略更新的」还是「被改数量更新的」。所以显式存 `ignore_time` 与算好的 `ignored_until`，判定只看 `ignored_until` 一个比较，`ignore_cooldown_days` 后续被管理员改了也只影响下一次忽略、不追溯已生效的到期日。

配套两条纪律：① 每日重算只 INSERT 新日期的行，绝不 UPDATE 已处于 `status=2 已采纳` / `status=3 已忽略` 的历史行——把已采纳的行改回待处理会让门店看到「刚提完要货又冒出来一条建议」，也会让 §7 的采纳率分子分母同时错位；② 同 `(as_of_date, store_id, product_id)` 命中唯一键时（同日重复点生成）走 `status=1` 才覆盖、`status IN (2,3)` 保留原行并回一句「该建议已处理」，覆盖写同样要带上 AI-0-10 说的 `FieldStrategy.ALWAYS`，否则旧 `suggested_qty` 残留。

### 6.8 草稿、采纳回写与串联

1. AI 生成结果 → 前端回填现有表单/弹窗，展示「AI 草稿」标记、依据、置信度，并把本次 `aiTaskId` 带在表单状态里。
2. 人修改 → 沿用现有接口提交，入参带可空 `aiTaskId` → 提交成功后按 AI-0-15 原子置为已采纳，改了多少记 `confidence`/差异即可。不传就只算生成不算采纳；禁止用「按 `task_type+biz_type+biz_id` 反查最近一条待采纳记录」代替——同一张单据点过两次「生成建议」之后这种反查必然错配。批量草稿（补货建议）的回写单位是业务行而不是任务行：一次生成对一家门店只落一行 `ai_task_log`，建议行各自存 `ai_task_id`，提交时上送 `items[].suggestionId`，服务端据此取 `ai_task_id` 去重回写；这仍是落库的显式引用，不是隐式反查。
3. 上一张单据确认后触发下一张草稿（要货审核通过 → 询价草稿；报价截止 → 评标与采购单草稿），一律走 AI-0-16 的 `afterCommit → ai_task_log(status=0) → aiTaskExecutor`，产出仍停在草稿态。审核事务内不得外呼：后端事务方法统一是 `@Transactional(rollbackFor = Exception.class)`，AI 一次 5~30 秒，超时异常会把事务标成 rollback-only，即便上层捕获也让整笔审核一起回滚。
4. 现有状态机不动：给提交接口加一个可空的 `aiTaskId`（补货场景是 `items[].suggestionId`）只是入参扩展，不新增单据状态、不新增审核流、不改任何数量校验与权限注解；评标与采购单场景的采纳状态只落 `ai_task_log`，不回写业务表，补货场景额外回写 `replenishment_suggestion` 自身的 `status/request_id`，因为那张表本来就是建议状态的载体。
5. 连接键只用主键，不用文本。`aiTaskId`、`suggestionId`、`draft_values` 里的引用一律是落库 ID；**禁止拿脱敏摘要、`input_digest`、模型生成的说明文案当匹配键**——同一张单据两次生成的 `input_digest` 会因为字段顺序与时间戳不同而不相等，文案更会漂，用它匹配的结果是「今天看起来对上了，某天开始整批错配」，而这类错误在指标上只显示为一个安静的数字，没有任何报错。`input_digest` 的用途仅限 AI-0-10 的重复点击去重，不参与任何跨表关联。
6. 依据必须与用户当时看到的那一屏绑定：只有本次提交确实把 AI 结果预填进了表单、用户是在这一版草稿上改的，才允许带 `aiTaskId`。两种情形不算采纳——AI 生成失败或开关关闭后用户手工填完再提交（此时前端拿不到 `aiTaskId`，也不许事后补传一个把它追认为采纳），以及生成成功后用户把预填值全部清空重填（这按 §7 口径算「已生成、修改幅度 100%」仍算采纳，但依据面板要显示「与建议不同」而不是不留痕迹）。事后补传会让采纳率变成可以被凑数的指标。
7. 重新生成按**整行**处理，不是只换数字：一次重算要同时覆盖 `draft_values`、`confidence`、`rationale` 与说明位，漏掉任何一位都是「新数字配旧结论」——那一行看起来是被复核过的，依据其实来自上一轮已经作废的计算。三条边界固定：① 处于忽略冷却的 `(store, product)` 本轮整行跳过，不重写也不改状态（判定见 §6.7），把刚被忽略的行刷成新建议等于让忽略失效；② `status=2 已采纳` 的行不参与重算，`adopted_by/adopted_time` 保留不动，重算把一次已完成的采纳刷回待处置会让 §7 的分子分母同时错位；③ 其余行整行重算，要置空的列一律走 AI-0-10 的 `FieldStrategy.ALWAYS` 或 `UpdateWrapper.set(col, null)`。**失效退回那一步要连着清 `adopted_by`、`adopted_time`**：取消中标、撤回要货单、关闭询价、供应商撤回报价（AI-0-10、AI-2-4）只把 `status` 从 2 改回 1 而留着采纳人与时间，页面就出现一条「待处置却显示某人已于某时采纳」的行，回查时它带着分子的时间戳站在分母的另一侧。

### 6.9 降级与置信度

- 开关关闭、无可用模型、LLM 超时/限流/非法 JSON：记录原因，返回规则结果或空草稿，不影响主流程，绝不绕过脱敏重试。
- 置信度低于阈值：不建议或标红，必须人工处理。
- 规则/统计引擎不依赖 LLM，AI 关闭时同等能力仍可用（只是没有解释与识别）。

### 6.10 权限与数据边界

| 端 | 能力 | 权限 |
| --- | --- | --- |
| 管理端 | AI 开关与模型管理、连通测试 | `system:ai:view` / `system:ai:edit` / `system:ai:test`，密钥字段只写不回显 |
| 管理端 | 评标建议、采购单预填、补货建议、异常草稿 | 沿用 `inquiry:award`、`purchaseOrder:edit`、`replenishment:*` 等动作码 |
| 门店端 | 智能要货、收货预填、盘点提示 | 仅本门店；只出数量与固定模板说明，不下发模型生成的自由文本理由（`reason` 只给管理端），不出成本、进价、毛利；无模型配置入口 |
| 供应商端 | 报价识别、异常回复草稿 | 仅本供应商；不跨供应商读取；上传含价附件前需一次性告知；无模型配置入口 |

## 7. 验收指标

| 指标 | 定义 | 使用方式 |
| --- | --- | --- |
| 采纳率 | 未修改直接采纳的 AI 草稿 / **已处置**的草稿（`status IN (2,3)`），不含还在待处理队列里的 `status=1`，也不含被撤销后退回 `status=1` 的行 | 首月观察，稳定后作为继续投入门槛；待处理行单独报「待处置占比」，别混进分母——刚生成还没人看的行计入分母时，采纳率只反映我们上线了多久，不反映建议好不好 |
| 修改率 | 采纳但被修改的草稿 / 已采纳的草稿，差异按 AI-0-15 的 `draft_values` 与既成事实回查比对得出 | 修改率过高说明建议不可用；`draft_values` 为空的纯规则行报「不适用」，不进分母 |
| 忽略率 | 人工忽略的草稿 / 已处置的草稿 | 结合忽略原因排查场景 |
| 重复提示 | 同一 `(store, product)` 在 `ignored_until` 到期前再次生成的行数 | 期望恒为 0，不为 0 说明冷却判断没生效 |
| 分单缺口 | 供不应求时未满足的需求量（分母是**剩余需求**，口径同 AI-1-2） | 越低越好，允许合理缺口 |
| 要货误差 | 建议量与实际销量的偏差（按品类观察） | 首月只观察，不收窄参数 |
| 导入未匹配率 | 未匹配商品行 / 导入总行数 | 直接决定识别可用性 |
| 脱敏拦截数 | `SENSITIVE_BLOCKED` 次数与命中字段类型 | 不为 0 时先修规则，不放宽上限 |
| 模型失败率 | 外呼失败行（超时 / 非 2xx / 非法 JSON / 连接错误）/ **实际发出 HTTP 请求**的行。分母要剔掉 `status=4` 里根本没外呼的那几类——`AI_DISABLED`、`NO_MODEL`、`SENSITIVE_BLOCKED` 与串联跳过（`duration_ms=0` 可作辅助判据），否则总闸一关或模型全部停用会让失败率瞬间变成 100%，看着像模型坏了，其实是没发出去 | 持续偏高则换模型或关掉对应环节 |
| 草稿处置时长 | 已采纳行的 `adopted_time − create_time`，按 `task_type` 与 `trigger_type` 分别报 P50、P90 与样本数，不用均值（一两条挂了几周的行就把平均数拖得看不出形状）。**忽略侧不进这一项**：`ai_task_log` 没有忽略动作的时间列，而 `update_time` 是 `ON UPDATE CURRENT_TIMESTAMP`，任何一次后续更新都会把它推后，拿它当动作时间正是 §6.7 论证过的错法；将来要含忽略档就得补一个显式时间列，不要用现成列凑。`status=0→1` 的完成时刻同样没有埋点，串联行的这一段含排队与生成耗时，读数时要在页面上写明「从串联投递算起」 | 看串联时机对不对：评标草稿总在定标前三天才被点开，说明建议来得比人的工作节奏早；手动点击类时长很短是正常，不与串联类比。串联行与手动行永远分开报，混在一个数里得到的只是「平均 2 天」这种没法处置的结论 |

采纳率/修改率/忽略率的分子全部来自 AI-0-15 的采纳回写，分母只算**已处置**的生成行（`status IN (2,3)`，即已采纳与已忽略；`status=0/1/4` 都不进分母，取消中标与撤回后回到 `status=1` 的行同样退出分子分母，见 §6.6 的 `status` 口径）。没有回写这三项就是空指标，所以 AI-0-15 必须与第一个业务场景同期落地，不能留到最后补。统计单位按场景定：评标、采购单草稿、报价识别一次调用就是一张草稿，分子分母都在 `ai_task_log` 上；补货一次调用出一批建议行，`ai_task_log` 只有批量行，三项指标一律按 `replenishment_suggestion.status` 算，批量日志只用于看串联与失败原因。

三条口径纪律：

1. **分母为 0 时返回 null 并在页面显示「暂无数据」，绝不返回 0%**。上线首周「评标采纳率 0%」会被读成「建议没人用」，实际是还没有一张单据走完流程；这两种情况在数字上必须长得不一样。即用即失、本来就没有既成事实可比对的环节报「不适用」，同样不给 0%。
2. **一个环节只允许一个口径**。「供货周期」在建议计算里取 P90、在报表里用均值，或者采纳率一处按 `ai_task_log` 一处按建议行，都会出现同一个功能两个页面两个数，之后每次对数都要人肉解释一次。上表的每一项在实现里对应唯一一个 SQL 或唯一一个 Service 方法，两处需要同一数字时调同一个入口。
3. 原计划里的「评标耗时与上线前对比」已删除：我们没有上线前的埋点（`sys_log` 只记操作动作，不记进入评标到定标的过程时间），且这个时长主要由询价单的明细数与供应商数量决定，横向对比不同单据没有意义。要做只能做成「上线后自身趋势」，不能承诺对比结论——写一个测不出来的指标，等于给后面的人留一个假的验收标准。

首月只观察、不设硬指标；稳定后再决定是否把「采纳率 ≥ 60%、修改率 ≤ 30%」作为继续投入的条件。触发门槛后的处置动作是固定五步，不是一句「优化模型」：① 在 `ai_task_log` 按 `task_type` 拉出该环节被修改的行，看差异集中在哪几个字段；② 差异集中在数量类字段 → 先查规则口径（分母、取整、窗口）而不是换模型，模型在数量上几乎不是主因；③ 差异集中在是否推荐/名单类 → 调该环节的评分权重或收紧出数条件，让不确定的行直接不出；④ 仍无改善就在管理端关掉**这一个环节**的 LLM 开关（§6.2 的 `ai_llm_disabled_tasks`），保留规则结果，不动总闸；⑤ 一周后复看同一口径，确认关的是这一环节而不是把整个 AI 关掉。只有连续两个观察期都无改善才考虑停掉该环节的建议功能。

## 8. 不做清单

- 无人确认的自动提交、自动审批、自动作废。连带一条给未来的约束：本系统将来若加免审直通或批量自动通过的规则（例如按金额阈值放行要货单），必须显式排除 AI 起草的单据——AI 单一律进人审队列，不能让「模型填的金额低于阈值」成为绕过人工审核的通道。
- 模型直接生成裸 SQL 的报表问答。
- AI 代填实收数量、实盘数量，或绕过 `InventoryMovementSupport` 改库存。
- 默认把供应商价格、客户信息、个人信息发到云端。
- 把模型密钥回显给前端、写进仓库、打进日志或错误提示。
- 面向门店端/供应商端开放模型配置或开关，配置只在管理端。
- 把模型生成的自由文本理由下发到门店端或供应商端；两端只出结构化数量与固定模板文案。
- 提供「一键关闭脱敏」的开关；本机模型可放宽分级上限，但剔除规则不整体关闭。
- 引入 Spring AI、向量库、工作流引擎、Agent 编排框架。
- 建 `ai_capability` 能力注册表。本系统是单组织、11 个环节、无业态区分，能力清单的三项有效语义已经由强类型出参、任务枚举分级和 `ai_llm_disabled_tasks` 一个键承载（见 §3.1）；建一张要按业态展开成 91 行种子的表只会多出一个「表里有、代码没读」的地方。
- 建通用草稿表（闭源版的 `content_draft`：一张草稿拆成「一个字段一行」）。它存在的前提是要在一个待办中心里跨环节聚合草稿并逐字段勾选采纳，本仓没有那个消费点——所有确认都发生在原业务表单里，`draft_values` 装结构化引用、业务列装既成事实，两处就够。多一张通用表等于多一处「和单据不同步的真相」，而字段行模型让每一次「读这张草稿」都要自己拼回对象，写错一行的 `field_key` 就是静默丢字段。
- 为串联另建待执行表（闭源版的 `ai_draft_pending`）。`ai_task_log` 的 `status=0 + trigger_type=2` 已经是同一个队列（§6.6），另建一张会把串联去重拆到两张表上查、兜底任务跑两遍，而这两处恰恰是唯一能保证「同一业务只有一条待执行」的地方。
- 给模型配置与开关加常驻快照刷新线程（闭源版每 30 秒重读一次并比对指纹）。我们的判定按次读库：`AiSwitchGuard.snapshot()` 一次请求读一遍 `sys_config`，`AiModelResolver` 选模型时读 `ai_model`，私有化低流量下这点查询远便宜过「管理员改了开关却要等 30 秒才生效」带来的解释成本；多一个刷新线程还多一种「快照与库不一致」的失败模式要排查。
- 在管理端内置模型厂商的端点预设清单（十几家 baseUrl + 推荐型号名）。这类常量表是持续维护负担：厂商改域名、下线型号编码都得跟着改，不改就是「页面给了却填不通」；本计划只让管理员自己填 `base_url` 与模型标识（`ai_model.provider` 仅作页面提示，不驱动任何预设），可用端点的示例只在 AI-0-13 的填写帮助里给一次并标注验证日期。
- 为 AI 新建限流器或计数器。`aiTaskExecutor` 的有界队列 + 重复点击拒绝已经是背压，私有化低流量部署再加一层内存滑动窗口只是多一处状态。
- 把「请先开启 AI」做成提交、审核、定标的前置条件或阻断性弹窗。开关管的是外呼，不是业务功能是否存在；关闸时业务必须和上线前一模一样。
- 为指标新增 Actuator、埋点、告警或监控面板（仓库既有约束：私有化低流量部署不做运维监控）。指标只做按需查询的报表。
- 多智能体跨企业自动编排（供应商、门店、总部全自动协商）。
- 微调、RAG 知识库：当前场景不需要，先不加。

## 9. 风险与应对

| 风险 | 表现 | 应对 |
| --- | --- | --- |
| 数据外泄 | 报价、价格、个人信息进入云端模型 | 数据库开关默认关；数据分级拦截；主体匿名化；出网前复扫命中即中止；云端模型默认上限 S1，要上送 S2 必须管理员把该模型 `sensitivity_level` 提到 2 |
| 密钥泄露 | 数据库或备份文件带明文密钥 | `AI_CREDENTIAL_KEY` 环境变量加密落库；只写不回显；日志与错误信息过滤密钥 |
| 越权配置 | 非管理员改开关或把模型指向自己的地址 | `system:ai:edit` 动作码 + `@OperationLog`；`base_url` 协议白名单，不接受任何非管理员输入 |
| SSRF | 模型地址指向内网敏感服务 | 协议按 `endpoint_type` 判：云端（1/2）强制 https，本地/内网（0）允许 http——这一档本来就是给 Ollama/vLLM 留的口子，所以防线不在协议而在「谁能改 + 改过留痕 + 响应不回显」：只有 `system:ai:edit` 能改地址且写 `@OperationLog`；请求目标固定为配置值，不接受任何运行时传入的 URL；探针接口不接受 URL 参数；`Redirect.NEVER`；非 OpenAI 兼容响应（内网服务回的 HTML/纯文本）只按 §6.1 归成一句结论、不把响应体回显给前端 |
| 复名风险 | 匿名化后模型仍能从上下文认出供应商 | 单次调用只带该任务必要行，不带全量清单；匿名映射不落盘；理由文本回填真实主体后再展示 |
| 模型幻觉 | 编造商品、数量、价格 | 强类型反序列化 + 字段回查数据库，越界即丢弃标红 |
| 盲签 | 用户不看理由直接确认 | 确认界面显示差异与依据；低置信度标红；抽样复核 |
| 审核更慢 | 把每个字段都做成可对比行，审核人逐字段重读一遍，比不用 AI 时更花时间 | 差异面板只挑 2~3 个判断字段（AI-0-12），其余按规则填且不标 AI |
| 依据面板缺失 | 只给一个推荐数字、给不出理由，人不敢信，只能自己重算一遍，采纳率永远上不去 | 有 `rationale` 的环节才接入依据抽屉；`rationale` 为空的环节只出数并注明「按规则计算」 |
| 入口看不见 | 采购员没有配置权限，显隐判定复用挂 `system:ai:view` 的接口，403 让入口恒为不显示，表现为「AI 开着却没有按钮」 | 显隐走 AI-0-2 的 `entrances` 窄接口（只要登录态），判定收在唯一 composable（AI-0-12） |
| 假开关（死键） | 键种进库、界面能改，但判定链从没读过它，关闸后照样外呼——出厂那 5 个 `sys_config` 键就是这个状态 | 每个新键必须同时交付读取方与「改值即变行为」的断言用例（AI-0-14） |
| 门禁假阴性 | 单测 mock 掉 mapper 测不出 `updateById` 跳过 null；正则写错时「字段消失了」和「字段本来就没进去」长得一样，用例照样绿 | 断言读框架生成的 SET 片段而不是 mock 返回值；脱敏契约测试必须配正对照与变异检查（AI-0-10、AI-0-14） |
| 冷启动 | 新装无销售历史，要货建议不可用 | 标注「数据不足」；同品类其他商品的历史均值只作参考展示、不直接进建议量；不硬算 |
| 线程占用 | 批量生成把日志与业务线程拖慢 | 独立 `aiTaskExecutor`、有界队列、重复点击直接拒绝 |
| 串联中断 | 事务提交后进程重启或投递失败，下游草稿没生成 | `status=0` 的串联行与业务单据同事务落库，`@Scheduled` 兜底扫超时行重投，Redisson 锁防多实例重复，重投前重读开关 |
| 审核被拖垮 | AI 调用放进审核事务，超时导致整笔审核回滚 | 串联一律 `afterCommit` 异步；同步调用只在管理端点击类接口，且超时即降级返回规则结果 |
| 指标空转 | 草稿生成了但采纳动作没回写，采纳率永远算不出 | AI-0-15 与首个业务场景同期交付；门禁要求四个提交入口逐一验证回写 |
| 口径分裂 | 同一个数在补货页和审计页不一样，之后每次对数都要人解释一次 | §7 纪律 2：一项指标对应唯一一段 SQL 或唯一入口；分母为 0 报「暂无数据」不报 0% |
| 成本 | 调用次数或 token 超预期 | 逐模型 `max_tokens`；低价值场景用规则；按 `ai_task_log` 观察 |
| 模型变更 | 供应商停服或改接口 | OpenAI 兼容层 + 多模型列表可随时切换默认；提示词版本落库 |
| 云端留存 | 云服务商留存输入用于训练 | 选择可关闭训练留存的服务商；在文档与隐私说明中提示；对数据敏感客户推荐本地模型 |

## 10. 每期门禁

```bash
# 后端单测与构建
cd supply-chain-backend
mvn test
mvn clean package

# 管理后台
cd supply-chain-admin
pnpm typecheck
pnpm build
```

每个阶段还必须完成：

- 迁移脚本连续执行两次无副作用，缺前置数据时有明确提示。
- 新增管理端写接口声明 `@SaCheckPermission`，需要审计的加 `@OperationLog`；会写 `ai_task_log` 的接口一律用 POST，不用 GET（`AdminEndpointPermissionScanTest` 只扫 POST/PUT/DELETE/PATCH，GET 会静默绕过这道门禁）。
- **出网唯一出口要有一条静态扫描门禁**：扫 `src/main/java` 全部文件，剥掉注释后，除白名单（`common/ai` 下唯一持有 `HttpClient` 的客户端类，连通测试复用同一个）之外，出现 `java.net.http.HttpClient`、`HttpRequest.newBuilder`、`chat/completions` 任一特征即失败——AGENTS.md 写的「业务 Service 不直接持有 `HttpClient`」只有变成会红的测试才算约束，否则第一个赶进度的人就会自己拼一个请求。这条测试自身要满足三点才可信：扫描文件数必须超过一个下限（目录改名导致扫了个空目录时不能报绿）、白名单不得为空且白名单文件必须真实存在（防止有人把违规文件加进白名单再加回来）、剥注释的逻辑要有一个自证用例（注释里出现特征串必须被剥掉，字符串字面量里的 `https://…/v1` 与同行代码必须保留）。新增外呼通道只能连同白名单一起改，并在 PR 里说明这条通道由谁做拦截与记账。
- **依赖方向红线**：`common/ai` 不得 import `com.supplychain.module.*`，唯一放行的是 `module.system`（读 `sys_config` 总闸与环节开关只经 `SysConfigService` / `SysConfigMapper`）——AI 层一旦开始认识业务实体，就会顺着加第二个、第三个 import，最后变成「AI 模块知道全系统」；业务模块需要的字段回查留在各自的 support 里做（AI-0-7），AI 层只收结构化 payload。同理，AI 指标 Service 不得 import 任何业务 Mapper，只允许问探针接口（AI-3-5）；每个探针实现必须带 `@Component`/`@Service` 且住在自己领域表所在的模块里，全仓探针实现数少于下限即判定为定位失败。
- 菜单通过 `menu_code` 幂等插入，不写死 `sys_menu` 主键；`sys_role_menu` 授权同样按 `menu_code` 定位，连续执行两次不产生重复行。
- **权限码三向核对**：AI 相关 Controller 注解上的动作码集合，必须与迁移种子 `sys_menu.permission` 抽出来的集合**双向相等**（多一个少一个都算失败），且与前端 `v-permission` 用到的码一致；`entrances` 那个入口必须断言**没有** `@SaCheckPermission`（挂了配置权限就会出现 AI-0-12 说的 403 恒不显示）。菜单种子里的 `component` 值必须有对应的 `src/views/{component}.vue` 文件存在——本仓路由是 `import.meta.glob` 动态解析，缺文件时页面渲染成「菜单页面未配置」，接口全对、构建全绿，只有人工点进去才发现。
- 四个提交入口（`quote/select`、`/pre-edit-update`、`/api/supplier/quote/submit`、`/api/store/purchase-request/create`）逐一验证采纳回写：前三个正常回写一次、重复提交不覆盖首次、伪造或跨单据的 `aiTaskId` 不影响提交结果；门店端入口按 `suggestionId` 验证建议行状态、`request_id` 与 `ai_task_log` 同步，非本门店的 ID 被明确拒绝。
- **回写要连同回退一起验**，否则采纳率只会单向涨：取消中标后那条评标建议要从已采纳退回待采纳、不再计入分子；要货单撤回（`AuditStatus.WITHDRAWN`）、询价单关闭与供应商撤回报价后，对应建议行与串联行的状态要一并回到未处置；建议标「已忽略」后冷却期内不再生成新行，改小 `ignore_cooldown_days` 或把 `ignored_until` 推到过去后又能生成。每步都要在看板上复读一次采纳率，数字不动说明回退没接上。
- 串联链路验证：审核接口耗时不含 AI 调用；让模型超时或断网后重跑上游确认，单据状态与不带 AI 时一致；提交后立刻重启后端，`status=0` 的串联行被兜底任务补跑或明确跳过，不静默丢失。
- 门店端与供应商端接口按抓包核对响应体：不出现模型生成的自由文本理由，不出现成本、进价、毛利与相关中文词；两端不出现模型配置入口。**读侧屏蔽也要单独验一次**：构造一条已落库的含理由记录，用门店端 Token 取回，断言响应体里根本没有那个键（库里字节不动），不是断言「文案被替换」。
- 脱敏用例逐条验证（手机号、身份证、姓名、供应商名、价格），并确认 `ai_task_log` 与响应体中查不到原文与密钥。
- §7 的指标 SQL 必须在真库上跑一次取证，不能只用 mock：拿种子数据手工数出分子分母，和接口返回逐个对上；再把某一档的行数改一个值（删一行建议或置一个 `status`），断言指标随之变化——数字纹丝不动说明取数链根本没接上，而页面上看起来只是「没人用」。
- 回归脚本自带前置重置与清场（把建议行状态、`ai_task_log` 的串联行、测试单据状态先归位），否则第二次跑的结果受第一次残留影响，绿灯只在干净库上成立一次。
- 上述契约测试与单测变绿只是门禁，不等于功能已交付：每一项仍要在跑库、真实模型（或明确标注的 mock 开关）与两端页面上各走一遍，并把菜单种子的授权在**下一次请求**即刻验证——本仓 `StpInterfaceImpl` 的权限缓存是请求级（`SaHolder.getStorage()`），不像会话级缓存那样需要重新登录才生效，跑出「改完菜单要重登」的结论说明实现已经偏离本仓约定。
- 数据库开关关闭后，跑一遍受影响链路，行为与 AI 上线前一致，且两端 AI 入口、徽标与依据抽屉全部隐藏、历史草稿保留。
- E2E 覆盖正常、异常、作废等状态，收货必须包含同一采购明细分多次收货且带破损的场景，不只跑主路径。
- 不提交 `target/`、`dist/`、`node_modules/`、密钥与真实个人信息。

## 11. 待确认

- 第一段是按编号排的（AI-1 采购决策段先于 AI-2 门店运营段），§4 的流程图与任务编号都建立在这个顺序上。若现场要改成门店段先做，要连阶段编号一起换，不要只换执行顺序让编号倒挂。
- 模型密钥加密口令已定为独立环境变量 `AI_CREDENTIAL_KEY`（§6.5、AI-0-4、AI-0-13 与 AGENTS/SECURITY 均按此写），不再讨论复用 `FILE_ACCESS_SECRET` 派生。理由不是轮换节奏，而是爆炸半径：同一把口令既签文件 URL 又加模型密钥，泄露一次就同时丢掉下载越权防护与全部模型密钥，轮换时还必须两处一起改。
- 报价识别是否允许把含价附件发到云端；不允许则只在配了本地视觉模型时开放该入口。
- S2（价格/成本）默认仅本地模型这一条，是否需要在管理端做成可见的独立确认勾选。
- `ai_task_log` 的查看入口已定在「系统管理 → AI 调用记录」（菜单 `system_ai_log`，权限复用 `system:ai:view`）：这一页只做状态计数与筛选、明细查看与跳原单据，不做采纳率与失败率——那两项按 §7 纪律 2 归后续唯一的指标入口，此处再算一份就是口径分裂。时间窗由服务层收敛（未选开始时间取最近 7 天、跨度上限 90 天），实际生效的窗随计数出参回一句说明给页面显示，不静默改用户选定的区间；账本按 `ai.log-retention-days` 只增不删，无界区间会让那三张单据表的 LEFT JOIN 跟着保留期一起变慢。安全审计视图（谁在什么时候放开过哪个环节）仍属操作日志，不并入这一页。
- 报表问答是否需要逐字流式输出（要则 AI-3-3 需引入 SSE）；不则统一非流式。
- 忽略冷却默认 7 天是否合适，还是要按品类分开配置。
- 环节级 LLM 键已按 §6.2 实现（配套读取方与断言见 AI-0-11/AI-0-14），这里记的是一条退路：若一个观察期内没人按环节关过模型，就删掉这个键只留总闸，别让它长成第 6 个「界面能改、判定链不读」的假开关（§1 硬约束最后一条）。
- `draft_values` 的边界：目前只有评标（AI-1-4 回查）和补货（修改率）两个消费点，其余环节是否也要落，还是继续让建议类结果即用即失。落一列就要回答「它会不会变成业务数据的第二落地点」。
- 入站商业词隐去词表放在哪：写死在 `common/ai` 常量里（改词要发版）还是并入 `sys_dict`（现场可改，但多一个没人维护的字典）。倾向常量 + 单测钉住，私有化交付不指望现场改词表。
- 任务枚举上的风险位（AI-0-7）走哪个接口已经定了：随 `entrances` 下发，不放进挂 `system:ai:view` 的 `/ai/settings`，否则没配置权限的采购员读不到，前端只能硬编码一份风险等级当第二真相。剩下的是界面形态：只有高风险环节做强制差异确认，其余一律不做，避免每个环节都弹确认导致审核人闭眼点下一步。已落地的 `AiTaskStateDTO` 还没带这一位——等第一个要强制确认的环节接入时再补，提前发一个没人读的字段和留一个没人调的开关是同一类债。
