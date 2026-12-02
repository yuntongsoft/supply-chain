# AI 接入分阶段执行计划

> 状态：待评审  
> 日期：2026-12-02  
> 范围：supply-chain-backend / supply-chain-admin / supply-chain-app  
> 依据：README 功能与链路、AGENTS.md 开发约定、现有表结构与接口

## 1. 目标与硬约束

目标：把 AI 放在每个环节的「起草」位置，人只做审核、调整、提交。上一张单据确认后，AI 可以自动准备下一张草稿，但不自动提交；串联一律在业务事务提交后异步执行（AI-0-16），草稿生成失败不影响已提交的单据。

草稿被人工确认时要把结果写回 `ai_task_log`（AI-0-15），否则 §7 的采纳率、修改率、忽略率三个指标没有数据来源。

硬约束：

- AI 不直接改库。所有写操作走现有 Service、权限注解和 `@OperationLog`，库存变动仍只能经由 `InventoryMovementSupport`。
- 审批、作废、库存落账、对外发送四类动作必须人工触发，AI 只准备内容。
- AI 能力受数据库开关控制：`sys_config` 键 `ai_global_enabled` 为唯一总闸，关闭即完全停用，不发起任何外呼。
- 模型连接信息（地址、密钥、模型标识）由管理端「AI 模型管理」维护，不写在配置文件；密钥加密落库、只写不回显。
- 上送数据先过脱敏层并按数据分级拦截：个人信息永不进入 prompt，价格与成本默认只送本地模型，云端模型默认只拿匿名化后的结构化字段，要送 S2 必须管理员显式提级该模型。
- 接入方式是不带框架的薄客户端：JDK 17 `java.net.http.HttpClient` + 已装配的 Jackson，打 OpenAI 兼容的 `/chat/completions`。不引 Spring AI、向量库、工作流引擎。
- 不新增运维监控组件。`ai_task_log` 是业务审计与效果评估表，不是指标、追踪或告警系统。

## 2. 现状接入点

| 环节 | 现有能力 | 证据 |
| --- | --- | --- |
| 系统参数 | 已有参数表、管理页与增删改查权限，可承载运行级开关 | `SysConfig`（`config_key/config_value/config_group/status`）、`SysConfigController` `/api/admin/system/config`、`views/system/config.vue`、菜单 `system_config` / `system_config_edit` |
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
| 采纳回写落点 | 三个现有提交接口的入参 VO 就是回写参数的挂载点，不新增写接口 | `QuoteSelectVO`（`POST /quote/select`）与 `PurchaseOrderPreEditVO`（`POST /pre-edit-update`）加可空 `aiTaskId`；`StorePurchaseRequestCreateVO` 加可空 `items[].suggestionId`——补货是批量草稿，一张要货单的各行来自不同建议行，单个 `aiTaskId` 表达不了 |
| 收货 | 门店确认收货、异常上报；累计到货/破损只能按明细聚合，`purchase_order_item` 没有累计收货列 | `pages/store/receipt/index.vue`、`pages/store/mine/abnormal-submit.vue`；`receiving_item`（`actual_quantity/damaged_quantity` 为单次行值）、`PurchaseOrderMapper.xml` 的 `SUM(ri3.damaged_quantity)` |
| 库存 | 库存、流水、成本、在途占用 | `wms_inventory`（`quantity/locked_qty/unit_cost`，见 `2026-11-18-wms-inbound-inventory.sql`） |
| 销售导入 | 固定列序 Excel 导入、外部单号幂等 | `SaleOrderServiceImpl.importSales`；`views/sales/order/index.vue` 列序提示 |
| 异常处理 | 总部处理、供应商/门店响应 | `PurchaseOrderAbnormal`、`AdminPurchaseOrderAbnormalController`、异常详情弹窗 |
| 定时任务 | 询价过期、采购异常升级 | `InquiryOrderServiceImpl`、`PurchaseOrderAbnormalServiceImpl` 的 `@Scheduled` |
| AI 依赖 | 当前无 AI/OCR 依赖；`common/util` 只有 `FileAccessSigner` 的 HMAC 签名，没有对称加密工具，AES-GCM 需新写（Hutool crypto 已在依赖里，不新增库） | 根与子模块 `pom.xml`、`common/util` 目录 |

## 3. 全链路能力地图

| 环节 | AI 产出（草稿） | 人做什么 | 引擎 | 阶段 |
| --- | --- | --- | --- | --- |
| 要货 | 建议数量、要货单草稿 | 调数量、提交 | 统计 | AI-2 |
| 审核 | 风险摘要（异常量/重复/超历史） | 通过或驳回 | 规则 + LLM | AI-3 |
| 询价 | 供应商名单、询价单草稿 | 增删供应商、发起 | 规则 | AI-1 |
| 报价 | 图片/Excel → 结构化报价草稿 | 核对、提交 | 多模态 | AI-1 |
| 评标分单 | 推荐中标、各门店分配、理由 | 调整、确认 | 规则/优化 + LLM 解释 | AI-1 |
| 下单 | 采购单草稿（已有预编辑） | 确认 | 规则 | AI-1 |
| 履约异常 | 分类、处理建议、回复草稿 | 发送、处理 | LLM | AI-3 |
| 收货 | 按发货信息预填、差异提示 | 实收确认 | 规则 | AI-2 |
| 库存 | 补货建议、盘点差异提示 | 采纳、调整 | 统计 | AI-2 |
| 销售 | 任意表头导入映射、价格异常提示 | 核对、提交 | 规则 + LLM | AI-2 |
| 报表 | 语义层问答、周报摘要 | 看、追问 | LLM + 固定指标 | AI-3 |

## 4. 阶段划分

| 阶段 | 范围 | 可交付闭环 | 完成定义 |
| --- | --- | --- | --- |
| AI-0 | 治理基座与基础设施 | 数据库开关、模型管理列表、脱敏层、调用网关、审计表、草稿组件、采纳回写、草稿串联 | 关闭开关后系统行为与今天完全一致、两端 AI 入口与草稿标记全部隐藏；开后可选模型、可脱敏、可留痕，三个提交入口都能回写采纳，上游确认后自动产出下游草稿 |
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
| [ ] | AI-0-1 | `common/ai` 目录：`AiClient` 接口 + `JdkAiClient`（`java.net.http.HttpClient` 单例，HTTP/1.1、`Redirect.NEVER`、connect 5s、按模型超时）、`AiGateway`（唯一业务入口：开关判定 → 选模型 → 脱敏 → 调用 → 落日志 → 降级）、`AiModelResolver`、`AiCredentialCipher`、`AiErrorCode`；请求/响应体用 Jackson，提示词放 `resources/ai/prompt/{task_type}.txt` 带版本号 | HTTP + LLM | 业务代码拿不到 `HttpClient` 与密钥明文；超时、4xx/5xx、非法 JSON 一律返回空结果并记日志，不回滚业务；单测注入 stub，`ai.mock=true` 可离线跑通链路，均不访问外网 |
| [ ] | AI-0-2 | 数据库开关：`sys_config` 键 `ai_global_enabled`（管理端运行级，改值走 `SysConfigController` 的 `system:config:edit` 与 `@OperationLog`）；种子插入要先按 `config_key` 复活 `deleted=1` 的同名行再 `INSERT`，`uk_config_key` 不带 `deleted` 表达式，直接插会被唯一键静默吞掉；`GET /api/admin/ai/settings` 返回状态与默认模型摘要，前端据此决定 AI 入口与草稿标记是否渲染 | 规则 | 开关为假：AI 接口返回 `AI_DISABLED`、不发起外呼；两端隐藏全部 AI 入口、AI 徽标与依据抽屉，已生成的草稿与建议数据保留不删也不回写；已回填到表单的内容不清空，用户仍可照常提交；未执行的串联任务置为跳过；其余功能与上线前一致；没有配置模型时返回 `NO_MODEL`；脚本连续执行两次 `ai_global_enabled` 仍只有一行 |
| [ ] | AI-0-3 | `ai_model` 迁移（幂等，头部依赖自检）+ 实体/Mapper/Service/Controller：显示名、`provider`、`endpoint_type`（0 本地/1 国内云/2 海外云）、`base_url`、`api_key_cipher`、`model_id`、`capability`（chat/vision）、`supports_json_mode`、`sensitivity_level`（可上送最高分级）、`max_tokens`、`timeout_ms`、`temperature`、`priority`、`status`、`is_default`、连通测试字段、备注 | 规则 | 脚本连续执行两次无副作用；文本与视觉模型各只有一个默认；新增默认停用；停用模型不被调用 |
| [ ] | AI-0-4 | 密钥安全：`AI_CREDENTIAL_KEY` 环境变量注入 AES-GCM 密钥（沿用 `FileAccessSigner` 的「缺失或 <32 字节即拒绝」写法）；密钥只写不回显，列表返回掩码，更新时空值表示不变更；`base_url` 按 `endpoint_type` 校验协议——云端（1/2）必须 https，本地/内网（0）允许 http，且一律由管理员配置，用户输入不参与 URL 拼接 | 规则 | 数据库里看不到明文密钥；任何接口响应与日志不含密钥；填成 `https://` 之外的云端地址保存被拒、内网 http 地址可用；缺失环境变量时保存模型给出明确提示 |
| [ ] | AI-0-5 | 连通性测试接口 `POST /api/admin/ai/model/{id}/test`（`system:ai:test`）：发一条无业务数据的固定探针，同时探测该模型是否支持 `response_format=json_object` 并回写 `supports_json_mode`，记录耗时与原因；测试失败不允许启用 | LLM | 测试请求不含任何业务数据；结果在列表可见；重复点击不产生多条日志垃圾 |
| [ ] | AI-0-6 | `AiDataSanitizer` + 数据分级字典（S1 内部/S2 商业敏感/S3 个人与凭证）：主体匿名化映射、手机号/身份证/邮箱/银行卡/座机/URL 正则打码、prompt 字段白名单、S2 按模型 `sensitivity_level` 拦截、S3 无条件剔除、出网前正则复扫命中即中止、返回内容同样过滤后再落日志，并按接收端角色再扫一遍 S2 词表；映射只在单次调用内存活，回填真实主体后才给前端 | 规则 | 单测覆盖手机号、姓名、供应商名、价格拦截、超限拒绝；构造越级 payload 时调用被拦并记 `SENSITIVE_BLOCKED`；含「进价/毛利」的模型理由在门店端出参前被丢弃；脱敏前后字段数可对比 |
| [ ] | AI-0-7 | 结构化输出与反幻觉校验：请求带 `response_format`（不支持的模型走提示词约束 + 容错截取首个 JSON 对象）；反序列化到强类型草稿类后逐字段回查数据库（商品必须命中现有 ID、门店必须在该单据范围内、数量/单价必须可转 `BigDecimal` 且 > 0），越界字段丢弃并在前端标红 | 规则 | 模型编造的商品编码、超量数量、越权门店都不会进入草稿；单测覆盖非法 JSON、字段缺失、越界值 |
| [ ] | AI-0-8 | 独立线程池 `aiTaskExecutor`（core 2 / max 4 / 队列有界、满即拒并回「已有生成任务在跑」），与 `taskExecutor`（操作日志）隔离；管理端点击类同步等，定时批量与上游串联走异步并先写 `status=0` | 规则 | 批量补货生成期间操作日志写入不受影响；并发重复点击不产生第二个任务；队列满时串联行留在 `status=0` 等兜底重投而不是丢掉 |
| [ ] | AI-0-9 | `ai_task_log` 迁移（幂等）+ 实体/Mapper/Service：task_type、biz_type、biz_id、store_id、supplier_id、model_id/model、prompt_version、sanitizer_version、trigger_type（0 手动点击/1 定时/2 上游串联）、status、confidence、input_digest、payload_digest、masked_chars、blocked_fields、duration_ms、token 用量、adopted_by/time、error_msg；默认只存摘要不存原文；`(task_type, biz_type, biz_id)` 建索引供串联去重与待执行行扫描；采纳回写按主键 `id` 或建议行落库的 `ai_task_id`，不走这组列反查 | 规则 | 生成/采纳/忽略/失败均落日志；同一业务可多次生成；`ai.log-payload=false` 时任何表字段都不含业务原文与密钥 |
| [ ] | AI-0-10 | 草稿元数据与幂等：管理端 DTO 统一 `aiTaskId/source/confidence/rationale`，门店端与供应商端的出参类不定义 `rationale` 字段；按 `task_type+biz_type+biz_id+input_digest` 去重；重新生成替换未采纳草稿 | 规则 | 重复点击不产生重复草稿；已提交单据不被回写；两端 DTO 里找不到 `rationale`，前端拿不到也就无法展示 |
| [ ] | AI-0-11 | 管理端页面：`views/system/ai.vue`（AI 总开关 + 参数 + 模型列表：新增/编辑/启停/设为默认/连通测试/删除）；菜单 `system_ai` 挂在系统管理下，按钮 `system_ai_edit`，动作码 `system:ai:view/edit/test`；`views/system/config.vue` 里保留 `ai_global_enabled` 的原始终态 | 前端 + SQL | 菜单按 `menu_code` 幂等插入且授权角色 1/2；无权限时按钮隐藏且接口拒绝；密钥输入框不回显历史值 |
| [ ] | AI-0-12 | 展示组件：管理端 `AiDraftBadge`、`AiRationaleDrawer`、差异高亮；小程序同型组件；是否渲染统一由 `ai/settings` 的开关状态驱动，不在各页面各自判断 | 前端 | 两端可复用；开关关闭时入口、徽标与依据抽屉都不渲染，不出现「点了才报已关闭」；提示文案区分「无可用模型」与「调用失败」 |
| [ ] | AI-0-13 | 配置与文档：yml 只留 `ai.credential-key`、`ai.log-payload`、`ai.default-timeout-ms`、`ai.retry`、`ai.mock`、`ai.log-retention-days`（连接信息与开关移出配置）；`supply-chain-backend/.env.example` 增加 `AI_CREDENTIAL_KEY`；AGENTS 生产环境变量清单、README、协议与隐私政策补「调用外部模型前先脱敏」说明 | 文档 | 文档键名与代码一致；`.env.example` 不含真实密钥；隐私说明覆盖供应商端上传报价图片的场景 |
| [ ] | AI-0-14 | 测试与门禁：开关拦截、模型选取、密钥加解密回环、脱敏规则、结构化输出校验、客户端降级与重试、日志写入单测 | 测试 | `mvn test`、`mvn clean package`、`pnpm typecheck`、`pnpm build` 通过；脱敏用例含真实格式手机号与身份证 |
| [ ] | AI-0-15 | 采纳回写：单草稿场景在提交接口入参 VO 增加可空 `aiTaskId`（`QuoteSelectVO`、`PurchaseOrderPreEditVO`）；批量草稿场景（补货建议）由业务行 ID 反查该行落库的 `ai_task_id`。两者最终都执行 `UPDATE ai_task_log SET status=2, adopted_by=?, adopted_time=NOW() WHERE id=? AND status=1` 原子置为已采纳；回写前校验任务存在、`task_type` 在该入口白名单内、`biz_type/biz_id` 与本次提交对象一致；回写放在业务事务之外，复用 AI-0-16 的 `afterCommit` 钩子，异常只记 warn 不影响提交结果；不带回写字段时只算生成不算采纳；禁止用「按 `task_type+biz_id` 反查最近一条待采纳记录」这类隐式匹配，业务行到任务必须是落库的显式引用 | 规则 | 三个提交入口都能回写且幂等（第二次回写影响行数 0，不覆盖首次采纳人）；伪造别的单据或他人的 `aiTaskId` 时不回写、不报错、不影响提交；不带该字段的请求行为与今天完全一致；§7 的单草稿指标只靠 `ai_task_log` 算出，补货指标靠 `replenishment_suggestion.status` |
| [ ] | AI-0-16 | 草稿串联（流水线，不是逐环节按钮）：上游单据确认接口先判开关，开启时在同一业务事务内只插一行 `ai_task_log`（`status=0`、`trigger_type=2`、指向下游单据），不在事务内外呼；`TransactionSynchronization.afterCommit` 把该行投给 `aiTaskExecutor`；进程中断由 `@Scheduled` 兜底扫 `status=0` 且超过阈值的行重投，Redisson 锁保证多实例只跑一次；执行前重读 `ai_global_enabled`，已关闭则置 `status=4` 跳过；同一 `(task_type, biz_type, biz_id)` 只允许一条待执行行 | 规则+LLM | AI 一次 5~30 秒不会挂住审核接口、不会让审核事务陪着超时回滚；AI 失败或超时上游单据状态不变；后端进程在提交后立刻重启，草稿仍能由兜底任务生成或被明确跳过，不会静默丢失；关闭开关后不再产生新的串联行 |

### AI-1 采购决策段

| 完成 | ID | 任务与改动 | 引擎 | 验收标准 |
| --- | --- | --- | --- | --- |
| [ ] | AI-1-1 | 评标评分引擎：价格、可供量、供货周期、配送、质保/售后、`win_rate`、`performance_score` 归一化加权；权重可配置；缺失字段降权标注 | 规则/统计 | 单测覆盖单供应商、缺字段、价格异常、权重变化；输出分项得分与理由 |
| [ ] | AI-1-2 | 分店分配建议：按需求汇总（门店×商品×数量）分配，不超过可供量；供不应求按比例/优先级分摊并标注缺口 | 规则/优化 | 分配总数 ≤ 可供量且 ≤ 需求量；缺口可见；单测覆盖多门店与缺货 |
| [ ] | AI-1-3 | 评标建议接口：`POST /api/admin/inquiry/{id}/ai-evaluation`，`@SaCheckPermission("inquiry:award")`；只读业务表、只写 `ai_task_log`；返回推荐行、得分、分配、理由、置信度与本次 `aiTaskId`。不用 GET：一次调用要等 5~30 秒并落库，GET 会被浏览器预取和代理重试，且 `AdminEndpointPermissionScanTest` 只扫 POST/PUT/DELETE/PATCH，写日志的 GET 会绕过权限门禁 | 规则+LLM | 不写业务表；AI 关闭返回禁用标识；无可用模型时只回规则得分；改成 POST 后被 `AdminEndpointPermissionScanTest` 纳入写接口校验并通过；响应带 `aiTaskId` 供 AI-0-15 回写 |
| [ ] | AI-1-4 | 对比页接入：`QuoteCompareDialog.vue`/`CompareReportPanel.vue` 增加「AI 推荐」，回填中标行、采购价、门店分配；提交沿用 `quote/select`、`update-purchase-price`、`quote-item/update-store-allocation`，其中 `quote/select` 的 `QuoteSelectVO` 带上 `aiTaskId` | 前端+规则 | 人工可推翻；不新增批量写接口；`@OperationLog` 正常；采纳后 `ai_task_log` 对应行变已采纳并记采纳人 |
| [ ] | AI-1-5 | 采购单草稿：`views/purchase-order/components/PreEditDialog.vue` 预填采购价、分配、备注；保存沿用 `/pre-edit-update`（`PurchaseOrderPreEditVO` 带 `aiTaskId`）；中标确认/门店分配完成后按 AI-0-16 投递串联任务，自动准备这张草稿，仍停在草稿态不创建采购单 | 规则 | 校验规则不变；草稿可编辑；不自动创建采购单；串联投递发生在事务提交后，采购单确认接口耗时不受 AI 影响 |
| [ ] | AI-1-6 | 询价供应商名单建议与询价单草稿：主供/备选绑定、中标率、履约分、供货周期、历史响应；规则生成，可增删；上游要货审核通过后按 AI-0-16 投递串联任务自动准备草稿，不自动发起询价 | 规则 | 不自动发起询价；推荐理由可见；审核接口耗时不含 AI 调用；无可用模型时草稿仍按规则预填 |
| [ ] | AI-1-7 | 报价识别：供应商端 `pages/supplier/quote/detail.vue` 上传图片/PDF/Excel → 本地压缩与 EXIF 清理 → 视觉模型解析 → 按编码/名称/规格匹配询价明细 → 预填单价、数量、质保、备注；未匹配行标红；提交沿用 `submitQuote` | 多模态 | 不静默丢行；结果可编辑；原数量/绑定/锁校验不变；只有 `capability` 含 vision 且 `sensitivity_level≥2` 的模型才处理含价附件，否则提示改用本地模型；上传前给供应商一次明确告知 |
| [ ] | AI-1-8 | 门禁与 E2E：询价 → 报价 → 评标 → AI 推荐 → 调整 → 中标/分配 → 采购单草稿自动串联 → 预编辑 → 收货 | 测试 | 全链路跑通；库存、成本、审核状态无异常；AI 日志可追溯；中标确认后无需再点击即可看到采购单草稿；`quote/select` 与 `/pre-edit-update` 都能回写采纳；把模型超时后重跑，中标与采购单结果与 AI 正常时一致；关开关后同链路行为与上线前一致 |

### AI-2 门店运营段

| 完成 | ID | 任务与改动 | 引擎 | 验收标准 |
| --- | --- | --- | --- | --- |
| [ ] | AI-2-1 | 需求计算引擎，取数按 §6.7 的口径表：销售净量 = `Σ sale_order_item.qty − Σ sale_return_item.qty` 且主表按生效状态过滤；可用库存 = `wms_inventory.quantity − locked_qty`（`locked_qty` 只承载调拨在途，不含采购在途）；待到货 = `purchase_order_item.quantity − Σ receiving_item.actual_quantity`；已收合格量 = `Σ (actual_quantity − damaged_quantity)`；供货周期取绑定值或历史发货-收货间隔 | 统计 | 累计量必须按 `order_item_id` 聚合 `receiving_item` 且 `deleted=0`——`purchase_order_item` 上没有累计收货列，只取最近一次会算错（`PurchaseOrderMapper.xml` 里 `SUM(ri3.damaged_quantity)` 的注释就是这个坑）；单测覆盖同一明细分多次收货、破损行、部分收货、无销售、退货、缺供货周期、取整；已收合格量不得与可用库存重复相加（收货确认即生成已入库单据）；历史 <14 天标「数据不足」 |
| [ ] | AI-2-2 | 迁移：`replenishment_policy`（含 `ignore_cooldown_days`，默认 7）、`replenishment_suggestion`；菜单 `replenishment` 与动作码 `replenishment:view/generate/ignore/policy`；授权角色 1/2 | SQL | 脚本可重复执行；按 `menu_code` 定位，不写死菜单 ID；头部含依赖自检；不设 `replenishment:adopt`——采纳动作在门店端的建要货单接口，管理端没有对应写接口，挂上去就是一个无人调用的权限码 |
| [ ] | AI-2-3 | 生成任务：管理端手动生成 + `@Scheduled` 每日生成；Redisson 锁防重；按 `as_of_date+store+product` 幂等；每次运行按门店落一行 `ai_task_log`（`trigger_type=1`）代表本批草稿，生成的建议行统一指向它的 `id`；生成前按 §6.7 的忽略冷却规则跳过冷却期内的 `(store_id, product_id)`；开关关闭时任务直接跳过且不产生新行 | 规则 | 同日重复生成不重复行；多实例只跑一次；关闭后不再产生新建议与外呼；标「已忽略」后 N 天内同门店同商品不再出现新建议行 |
| [ ] | AI-2-4 | 门店智能要货：在 `StorePurchaseRequestController` 增加只读接口 `GET /api/store/purchase-request/suggestion-list`（建议表就近放 `module/purchase`，不另起模块；按 Token 门店过滤，出参 DTO 只有建议行 `id`、商品、`suggested_qty`、`status` 与固定模板文案，类里不定义 `reason`）；`pages/store/inquiry/new.vue` 增加「按建议填充」，可改；提交沿用 `/api/store/purchase-request/create`，`StorePurchaseRequestCreateVO.items` 带可空 `suggestionId`：服务层在创建事务内按 `id + store_id + status=1` 条件更新建议行为 `status=2、request_id=新单ID`，事务提交后再按各行落库的 `ai_task_id` 回写日志（§6.8）。`reason` 是 LLM 自由文本，容易写出「进价上涨」「毛利偏低」这类话，门店端一律不下发，AI 依据仅管理端可见 | 统计 | 一键生成草稿；人工可改；抓包看门店端响应体没有 `reason` 字段、没有成本/进价/毛利字样；提交后建议行状态、`request_id` 与 `ai_task_log` 同步为已采纳，重复提交同一 `suggestionId` 不覆盖首次；带非本门店的 `suggestionId` 直接抛 `BusinessException`，不做静默忽略——那是越权引用他人数据，与伪造 `aiTaskId` 只算无效附加信息不同 |
| [ ] | AI-2-5 | 管理端补货建议：`views/replenishment/index.vue` 查看全部门店建议、AI 依据、忽略操作与冷却期提示、建议行状态与关联要货单、策略维护、导出；不新增管理员代建要货单接口，采纳在门店端完成 | 规则 | 数据范围正确；菜单与权限生效；忽略只影响该 `(store, product)` 的建议生成，不改库存与要货单；管理端可见完整 AI 理由；门店采纳后该行状态与要货单号在这里可核对 |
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
| [ ] | AI-3-5 | 采纳效果与安全审计视图：单草稿场景按 `ai_task_log`、补货场景按 `replenishment_suggestion.status` 统计各 task_type 的生成、采纳、忽略、修改，以及 `SENSITIVE_BLOCKED`/失败原因分布和串联行的执行情况；`ai_task_log` 保留期清理（默认 180 天，已采纳行同规则清理） | 规则 | 口径固定且只依赖 AI-0-15 的回写与 §6.7 的建议行状态；不采集个人敏感信息；清理只删日志行不动业务数据与建议表 |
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
| `AiErrorCode` | 稳定错误码枚举，前端按码给文案 |

地址规范化：`base_url` 去掉尾斜杠后补 `/chat/completions`，兼容 `http://localhost:11434/v1`、`http://vllm:8000/v1`、`https://api.deepseek.com/v1`、`https://dashscope.aliyuncs.com/compatible-mode/v1`；除此之外不做任何路径推断。

错误码与处理：

| 码 | 触发 | 处理 |
| --- | --- | --- |
| `AI_DISABLED` | 数据库开关关闭 | 短路返回，不外呼、不落新日志 |
| `NO_MODEL` | 没有满足能力与分级要求的启用模型 | 回退纯规则结果，提示去模型管理 |
| `SENSITIVE_BLOCKED` | 出网前复扫命中 S3 规则 | 中止调用，不落原始 payload |
| `TIMEOUT` / `UPSTREAM_5XX` / `RATE_LIMITED` / `CONN_ERROR` | 网络与上游 | 仅这几类允许重试 1 次，退避 1s、3s |
| `UPSTREAM_4XX` / `UPSTREAM_AUTH` | 401/403/400 | 不重试，列表标记模型待检修 |
| `BAD_JSON` / `TOKEN_LIMIT` | 响应不可解析、超出 `max_tokens` | 不重试，草稿置空 |

响应解析三级兜底：`response_format={"type":"json_object"}`（模型不支持则不带）→ 容错截取首个 `{` 到末个 `}` → Jackson 反序列化到强类型草稿类；真正的防幻觉关口是 AI-0-7 的字段回查，不是提示词。

多模态：`content` 数组内 `text` + `image_url`。本地模型直接内联 `data:image/jpeg;base64,...`（先压缩到 ≤1.5MB、清 EXIF）；含价附件一律走 base64，不生成免登录的文件签名 URL。

线程模型：AI 调用一次 5~30 秒，与操作日志共用的 `taskExecutor` 会互相拖累，所以单独一个 `aiTaskExecutor`（core 2 / max 4 / 有界队列）。管理端点击类同步等（超时即降级返回规则结果）；每日补货、批量识别和上游单据确认后的串联一律异步，先写 `ai_task_log.status=0` 再投执行。串联行必须与业务事务一起提交、在 `afterCommit` 之后才发起外呼，不能让审核接口等 AI（AI-0-16）。

提示词管理：`resources/ai/prompt/{task_type}.txt` + 代码内版本号，落进 `ai_task_log.prompt_version`，出问题能定位是哪版提示词。

### 6.2 数据库开关

| 载体 | 谁能改 | 关闭后的表现 |
| --- | --- | --- |
| `sys_config` 键 `ai_global_enabled` | 管理员在「AI 管理」页切换 | AI 接口返回 `AI_DISABLED`，`AiGateway` 直接短路，不查模型、不脱敏、不外呼、不落新日志 |

开关切换记录在 `sys_config` 的更新日志里（`@OperationLog`），不额外建审计表。低流量私有化部署，状态读取直接查库，不做跨实例缓存广播。没有配置任何模型时返回 `NO_MODEL`，同样不发起外呼。

关闭后的语义定死为「隐藏入口、保留数据」：两端不再渲染 AI 入口、徽标与依据抽屉，历史草稿和 `replenishment_suggestion` 行保留不删也不回写，已经回填到表单的内容不清空、用户仍可正常提交，`status=0` 的待执行串联行置为跳过。这样关掉开关既不会留下半成品，也不会让管理员一次误操作抹掉历史建议。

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
| `supports_json_mode` | 连通测试探测结果，决定是否下发 `response_format` |
| `sensitivity_level` | 该模型允许上送的最高数据分级（1 或 2），默认 1 |
| `max_tokens`、`timeout_ms`、`temperature` | 调用参数，逐模型可不同 |
| `priority`、`status`、`is_default` | 排序、启停、默认标记；`status` 沿用仓库配置类表的约定 0-启用 1-停用（单据表的 0 另有含义，不要照抄）；文本与视觉各一个默认 |
| `last_test_status/time/msg` | 连通测试结果，失败不允许启用 |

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
4. 分级拦截：目标模型 `sensitivity_level` 不足时，S2 字段整列剔除，只保留相对量（归一化得分、排名、区间），或直接拒绝调用。
5. 附件最小化：只传必要页/区域，图片先本地压缩并清 EXIF，不整包上传。
6. 出网前复扫：再跑一遍 S3 规则，命中即中止，记 `status=4`、`error_msg=SENSITIVE_BLOCKED`、`blocked_fields`。
7. 入站同样过滤：模型返回内容与错误信息写日志前过一遍，避免把敏感原文落到 `ai_task_log` 或前端提示里；再按接收端角色扫一遍 S2 词表（进价、采购价、成本、毛利、毛利率、单价、报价、结算条款），命中即丢弃该字段。理由文本是模型写的中文，「不出成本进价毛利」的字段裁剪挡不住它，所以门店端与供应商端一律不下发模型生成的自由文本，只下发结构化数量与固定模板文案；角色侧的词表过滤是兜底，不构成把 AI 理由开放给门店端的放行条件。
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
| `task_type` | 例如 `quote_ocr`、`bid_evaluation`、`replenishment`、`abnormal_reply` |
| `biz_type`、`biz_id` | 关联单据类型与 ID |
| `trigger_type` | 0-手动点击、1-定时批量、2-上游单据串联；值 2 的行在业务事务内以 `status=0` 写入，串联执行完再更新，等同于轻量 outbox，不另建表 |
| `store_id`、`supplier_id` | 数据边界，可空 |
| `model_id`、`model`、`prompt_version` | 用的是哪条模型记录与提示词版本，便于回滚 |
| `sanitizer_version`、`payload_digest`、`masked_chars`、`blocked_fields` | 脱敏证据：只存摘要与计数，不存原文 |
| `status` | 0-待执行/生成中、1-已生成、2-已采纳、3-已忽略、4-失败（含 `SENSITIVE_BLOCKED`、`AI_DISABLED`、`NO_MODEL`、串联被跳过）；批量任务（补货）的这一行只反映整批生成与「至少一行被采纳」，单行的忽略/采纳记在 `replenishment_suggestion.status`，不把批量行置为 3 |
| `confidence` | 0~1，低置信度前端标红 |
| `input_digest` | 输入摘要，用于幂等 |
| `duration_ms`、`token_input`、`token_output` | 成本观察 |
| `adopted_by`、`adopted_time` | 采纳人与时间，由 AI-0-15 在提交成功后以 `status 1→2` 的条件更新写入，重复回写不覆盖首次 |
| `error_msg` | 失败原因（脱敏后） |

### 6.7 补货策略与建议表

`replenishment_policy`：`scope_type`（0 全局/1 门店/2 分类/3 商品）、`scope_id`、`lookback_days`、`review_days`、`service_level`、`min_order_qty`、`ignore_cooldown_days`（默认 7）、`enabled`。

`replenishment_suggestion`：`as_of_date`、`store_id`、`product_id`、`avg_daily_qty`、`daily_stddev`、`lead_days`、`available_qty`、`pending_recv_qty`、`received_qty`、`damaged_qty`、`safety_qty`、`suggested_qty`、`status`（0 数据不足/1 待处理/2 已采纳/3 已忽略）、`reason`（模型依据，仅管理端下发）、`request_id`（采纳后生成的要货单 ID，由 AI-2-4 回写）、`ai_task_id`（本次批量生成对应的 `ai_task_log` 行，同一批建议共用一行，采纳回写按它反查）。门店端看到的说明由后端按固定模板拼装，不额外存一列文案，避免两列口径漂移。

取数口径五行（AI-2-1 的实现即按此写，单测按此断言）：

| 量 | 取数 |
| --- | --- |
| 期间需求 | `Σ sale_order_item.qty − Σ sale_return_item.qty`，主表过滤 `status='0'`（生效）且 `deleted=0`；销售按 `sale_order.sale_time` 归期、退货按 `sale_return_order.return_time` 归期，回溯 `lookback_days` |
| 可用库存 | `wms_inventory.quantity − locked_qty`；`locked_qty` 只承载调拨在途，采购在途不在这里 |
| 待到货 | `purchase_order_item.quantity − Σ receiving_item.actual_quantity`，`Σ` 按 `order_item_id` 聚合并过滤 `deleted=0`；只算未完结的明细（`purchase_order.status ≠ 5-已完结`，该表没有作废态，退款终态也停在 6-履约异常），结果取 ≥0 |
| 已收合格量 | `Σ (actual_quantity − damaged_quantity)`，等于入库量，已经体现在可用库存里，不能再与待到货相加；`damaged_quantity` 是「实收里不可销售的部分」，只作损耗展示与提示，不参与到货预期 |
| 供货周期 | `lead_days` 取商品-供应商绑定上维护的交付天数；无绑定时取该商品历史「发货 → 收货」间隔均值；两者都没有时标「数据不足」，不硬填默认值 |

`purchase_order_item` 没有累计收货列，任何「取一次收货行」的写法在多轮收货下都会算错，聚合口径以 `PurchaseOrderMapper.xml` 里 `SUM(ri3.damaged_quantity)` 的现有写法为准。

公式里的量都有确定来源，缺一个就写不出可断言的单测：`avg_daily_qty` = 期间净需求 / `lookback_days`，分母按日历天摊而不是「有销售的天数」，否则低频商品的日均会被虚高、建议量成倍偏大；`daily_stddev` 同按 `lookback_days` 个日历天（含零销售日）求标准差；`safety_qty` = `Z × daily_stddev × √(lead_days + review_days)`，`Z` 由 `service_level` 取值（90%→1.28、95%→1.65，未配置按 90%）。

建议量 = `max(0, avg_daily_qty × (lead_days + review_days) + safety_qty − available_qty − pending_recv_qty)`，再按 `min_order_qty` 与商品包装取整；历史不足 14 天、`lead_days` 取不到时不出建议行数值，只落 `status=0` 数据不足。

唯一键 `(as_of_date, store_id, product_id)` 加仓库惯例的 `IF(deleted = 0, 0, NULL)` 表达式，只保证同一天同一门店同一商品一行，不含状态。因此「已忽略」必须靠冷却判断而不是唯一键生效：生成前先查该 `(store_id, product_id)` 是否存在 `status=3` 且 `update_time` 在 `ignore_cooldown_days` 内的行，命中则本轮直接跳过，否则店长忽略一次、第二天又会长出一行，一年三百多次重复提示，是最容易被整体关掉这个功能的体验问题。

### 6.8 草稿、采纳回写与串联

1. AI 生成结果 → 前端回填现有表单/弹窗，展示「AI 草稿」标记、依据、置信度，并把本次 `aiTaskId` 带在表单状态里。
2. 人修改 → 沿用现有接口提交，入参带可空 `aiTaskId` → 提交成功后按 AI-0-15 原子置为已采纳，改了多少记 `confidence`/差异即可。不传就只算生成不算采纳；禁止用「按 `task_type+biz_type+biz_id` 反查最近一条待采纳记录」代替——同一张单据点过两次「生成建议」之后这种反查必然错配。批量草稿（补货建议）的回写单位是业务行而不是任务行：一次生成对一家门店只落一行 `ai_task_log`，建议行各自存 `ai_task_id`，提交时上送 `items[].suggestionId`，服务端据此取 `ai_task_id` 去重回写；这仍是落库的显式引用，不是隐式反查。
3. 上一张单据确认后触发下一张草稿（要货审核通过 → 询价草稿；报价截止 → 评标与采购单草稿），一律走 AI-0-16 的 `afterCommit → ai_task_log(status=0) → aiTaskExecutor`，产出仍停在草稿态。审核事务内不得外呼：后端事务方法统一是 `@Transactional(rollbackFor = Exception.class)`，AI 一次 5~30 秒，超时异常会把事务标成 rollback-only，即便上层捕获也让整笔审核一起回滚。
4. 现有状态机不动：给提交接口加一个可空的 `aiTaskId`（补货场景是 `items[].suggestionId`）只是入参扩展，不新增单据状态、不新增审核流、不改任何数量校验与权限注解；评标与采购单场景的采纳状态只落 `ai_task_log`，不回写业务表，补货场景额外回写 `replenishment_suggestion` 自身的 `status/request_id`，因为那张表本来就是建议状态的载体。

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
| 采纳率 | 未修改直接采纳的 AI 草稿 / 已生成的草稿 | 首月观察，稳定后作为继续投入门槛 |
| 修改率 | 采纳但被修改的草稿 / 已生成的草稿 | 修改率过高说明建议不可用 |
| 忽略率 | 人工忽略的草稿 / 已生成的草稿 | 结合忽略原因排查场景 |
| 重复提示 | 同一 `(store, product)` 在忽略冷却期内再次生成的行数 | 期望恒为 0，不为 0 说明冷却判断没生效 |
| 评标耗时 | 进入评标到采购单创建的平均时长 | 与上线前对比 |
| 分单缺口 | 供不应求时未满足的需求量 | 越低越好，允许合理缺口 |
| 要货误差 | 建议量与实际销量的偏差（按品类观察） | 首月只观察，不收窄参数 |
| 导入未匹配率 | 未匹配商品行 / 导入总行数 | 直接决定识别可用性 |
| 脱敏拦截数 | `SENSITIVE_BLOCKED` 次数与命中字段类型 | 不为 0 时先修规则，不放宽上限 |
| 模型失败率 | 超时/非 2xx/非法 JSON / 总调用 | 持续偏高则换模型或关掉对应能力 |

采纳率/修改率/忽略率的分子全部来自 AI-0-15 的采纳回写，分母只算 `status=1/2/3` 的生成行。没有回写这三项就是空指标，所以 AI-0-15 必须与第一个业务场景同期落地，不能留到最后补。统计单位按场景定：评标、采购单草稿、报价识别一次调用就是一张草稿，分子分母都在 `ai_task_log` 上；补货一次调用出一批建议行，`ai_task_log` 只有批量行，三项指标一律按 `replenishment_suggestion.status` 算，批量日志只用于看串联与失败原因。首月只观察、不设硬指标；稳定后再决定是否把「采纳率 ≥ 60%、修改率 ≤ 30%」作为继续投入的条件。

## 8. 不做清单

- 无人确认的自动提交、自动审批、自动作废。
- 模型直接生成裸 SQL 的报表问答。
- AI 代填实收数量、实盘数量，或绕过 `InventoryMovementSupport` 改库存。
- 默认把供应商价格、客户信息、个人信息发到云端。
- 把模型密钥回显给前端、写进仓库、打进日志或错误提示。
- 面向门店端/供应商端开放模型配置或开关，配置只在管理端。
- 把模型生成的自由文本理由下发到门店端或供应商端；两端只出结构化数量与固定模板文案。
- 提供「一键关闭脱敏」的开关；本机模型可放宽分级上限，但剔除规则不整体关闭。
- 引入 Spring AI、向量库、工作流引擎、Agent 编排框架。
- 多智能体跨企业自动编排（供应商、门店、总部全自动协商）。
- 微调、RAG 知识库：当前场景不需要，先不加。

## 9. 风险与应对

| 风险 | 表现 | 应对 |
| --- | --- | --- |
| 数据外泄 | 报价、价格、个人信息进入云端模型 | 数据库开关默认关；数据分级拦截；主体匿名化；出网前复扫命中即中止；云端模型默认上限 S1，要上送 S2 必须管理员把该模型 `sensitivity_level` 提到 2 |
| 密钥泄露 | 数据库或备份文件带明文密钥 | `AI_CREDENTIAL_KEY` 环境变量加密落库；只写不回显；日志与错误信息过滤密钥 |
| 越权配置 | 非管理员改开关或把模型指向自己的地址 | `system:ai:edit` 动作码 + `@OperationLog`；`base_url` 协议白名单，不接受任何非管理员输入 |
| SSRF | 模型地址指向内网敏感服务 | 只允许管理员配置，云端必须 https；请求目标固定为配置值，不接受任何运行时传入的 URL；探针接口不接受 URL 参数；`Redirect.NEVER` |
| 复名风险 | 匿名化后模型仍能从上下文认出供应商 | 单次调用只带该任务必要行，不带全量清单；匿名映射不落盘；理由文本回填真实主体后再展示 |
| 模型幻觉 | 编造商品、数量、价格 | 强类型反序列化 + 字段回查数据库，越界即丢弃标红 |
| 盲签 | 用户不看理由直接确认 | 确认界面显示差异与依据；低置信度标红；抽样复核 |
| 冷启动 | 新装无销售历史，要货建议不可用 | 标注「数据不足」；按品类/同业态均值仅作参考；不硬算 |
| 线程占用 | 批量生成把日志与业务线程拖慢 | 独立 `aiTaskExecutor`、有界队列、重复点击直接拒绝 |
| 串联中断 | 事务提交后进程重启或投递失败，下游草稿没生成 | `status=0` 的串联行与业务单据同事务落库，`@Scheduled` 兜底扫超时行重投，Redisson 锁防多实例重复，重投前重读开关 |
| 审核被拖垮 | AI 调用放进审核事务，超时导致整笔审核回滚 | 串联一律 `afterCommit` 异步；同步调用只在管理端点击类接口，且超时即降级返回规则结果 |
| 指标空转 | 草稿生成了但采纳动作没回写，采纳率永远算不出 | AI-0-15 与首个业务场景同期交付；门禁要求三个提交入口逐一验证回写 |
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
- 菜单通过 `menu_code` 幂等插入，不写死 `sys_menu` 主键。
- 三个提交入口（`quote/select`、`/pre-edit-update`、`/api/store/purchase-request/create`）逐一验证采纳回写：前两个正常回写一次、重复提交不覆盖首次、伪造或跨单据的 `aiTaskId` 不影响提交结果；门店端入口按 `suggestionId` 验证建议行状态、`request_id` 与 `ai_task_log` 同步，非本门店的 ID 被明确拒绝。
- 串联链路验证：审核接口耗时不含 AI 调用；让模型超时或断网后重跑上游确认，单据状态与不带 AI 时一致；提交后立刻重启后端，`status=0` 的串联行被兜底任务补跑或明确跳过，不静默丢失。
- 门店端与供应商端接口按抓包核对响应体：不出现模型生成的自由文本理由，不出现成本、进价、毛利与相关中文词；两端不出现模型配置入口。
- 脱敏用例逐条验证（手机号、身份证、姓名、供应商名、价格），并确认 `ai_task_log` 与响应体中查不到原文与密钥。
- 数据库开关关闭后，跑一遍受影响链路，行为与 AI 上线前一致，且两端 AI 入口、徽标与依据抽屉全部隐藏、历史草稿保留。
- E2E 覆盖正常、异常、作废等状态，收货必须包含同一采购明细分多次收货且带破损的场景，不只跑主路径。
- 不提交 `target/`、`dist/`、`node_modules/`、密钥与真实个人信息。

## 11. 待确认

- 第一段是否按「采购决策段」优先，还是先做「门店运营段」。
- 模型密钥加密口令：新增 `AI_CREDENTIAL_KEY` 环境变量（推荐），还是复用 `FILE_ACCESS_SECRET` 派生。
- 报价识别是否允许把含价附件发到云端；不允许则只在配了本地视觉模型时开放该入口。
- S2（价格/成本）默认仅本地模型这一条，是否需要在管理端做成可见的独立确认勾选。
- `ai_task_log` 的采纳效果与安全审计视图是否放进「系统管理」，还是并入「数据报表」。
- 报表问答是否需要逐字流式输出（要则 AI-3-3 需引入 SSE）；不则统一非流式。
- 忽略冷却默认 7 天是否合适，还是要按品类分开配置。
