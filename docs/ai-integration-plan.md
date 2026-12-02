# AI 接入分阶段执行计划

> 状态：待评审  
> 日期：2026-12-02  
> 范围：supply-chain-backend / supply-chain-admin / supply-chain-app  
> 依据：README 功能与链路、AGENTS.md 开发约定、现有表结构与接口

## 1. 目标与硬约束

目标：把 AI 放在每个环节的「起草」位置，人只做审核、调整、提交。上一张单据确认后，AI 可以自动准备下一张草稿，但不自动提交。

硬约束：

- AI 不直接改库。所有写操作走现有 Service、权限注解和 `@OperationLog`，库存变动仍只能经由 `InventoryMovementSupport`。
- 审批、作废、库存落账、对外发送四类动作必须人工触发，AI 只准备内容。
- AI 能力受数据库开关控制：`sys_config` 键 `ai_global_enabled` 为唯一总闸，关闭即完全停用，不发起任何外呼。
- 模型连接信息（地址、密钥、模型标识）由管理端「AI 模型管理」维护，不写在配置文件；密钥加密落库、只写不回显。
- 上送数据先过脱敏层并按数据分级拦截：个人信息永不进入 prompt，价格与成本默认只送本地模型，云端模型只能拿到匿名化后的结构化字段。
- 接入方式是不带框架的薄客户端：JDK 17 `java.net.http.HttpClient` + 已装配的 Jackson，打 OpenAI 兼容的 `/chat/completions`。不引 Spring AI、向量库、工作流引擎。
- 不新增运维监控组件。`ai_task_log` 是业务审计与效果评估表，不是指标、追踪或告警系统。

## 2. 现状接入点

| 环节 | 现有能力 | 证据 |
| --- | --- | --- |
| 系统参数 | 已有参数表、管理页与增删改查权限，可承载运行级开关 | `SysConfig`（`config_key/config_value/config_group/status`）、`SysConfigController` `/api/admin/system/config`、`views/system/config.vue`、菜单 `system_config` / `system_config_edit` |
| 菜单与权限 | 动态菜单 + 动作码 + 构建期权限扫描 | `sys_menu.menu_code`（`uk_menu_code`）、`system:config:view/edit`、`AdminEndpointPermissionScanTest` |
| 密钥使用先例 | 已有「环境变量注入 + 长度不足拒绝启动」的写法可沿用 | `FileAccessSigner` 读 `file.access-secret`，<32 字节抛异常 |
| 加解密能力 | Hutool（含 crypto）已在依赖中，无需新增库 | 根 `pom.xml` `cn.hutool:hutool-all` |
| 出网 HTTP | 当前无任何出网客户端，JDK 自带 HttpClient 可直接用，零新增依赖 | 后端源码无 `RestTemplate` / `WebClient` / `OkHttp` / `HttpUtil` 引用 |
| 线程池 | 已有 `taskExecutor`（core 5 / max 10 / queue 100），供操作日志使用，AI 不复用 | `common/config/AsyncConfig.java` |
| 询价/评标 | 报价对比、进入评标、选中/取消中标、门店分配、自动分店、比价报告 | `InquiryController`：`/quote-comparison`、`/evaluate`、`/quote/select`、`/quote-item/auto-allocate-stores`、`/comparison-report` |
| 评标页面 | 对比弹窗、比价报告、门店分配、确认下单 | `views/inquiry/components/QuoteCompareDialog.vue`、`CompareReportPanel.vue`、`StoreAllocationDialog.vue`、`ConfirmOrderDialog.vue` |
| 采购单预编辑 | 已有预编辑接口与弹窗 | `PurchaseOrderController` `/pre-edit-update`；`PreEditDialog.vue` |
| 供应商评分 | 中标率、履约评分已落库并重算 | `Supplier.winRate/performanceScore`；`SupplierManagementServiceImpl` |
| 门店要货 | 门店可新建要货单 | `StorePurchaseRequestController` `/api/store/purchase-request/create`；`pages/store/inquiry/new.vue` |
| 收货 | 门店确认收货、异常上报 | `pages/store/receipt/index.vue`、`pages/store/mine/abnormal-submit.vue` |
| 库存 | 库存、流水、成本、在途占用 | `wms_inventory`（`quantity/locked_qty/unit_cost`，见 `2026-11-18-wms-inbound-inventory.sql`） |
| 销售导入 | 固定列序 Excel 导入、外部单号幂等 | `SaleOrderServiceImpl.importSales`；`views/sales/order/index.vue` 列序提示 |
| 异常处理 | 总部处理、供应商/门店响应 | `PurchaseOrderAbnormal`、`AdminPurchaseOrderAbnormalController`、异常详情弹窗 |
| 定时任务 | 询价过期、采购异常升级 | `InquiryOrderServiceImpl`、`PurchaseOrderAbnormalServiceImpl` 的 `@Scheduled` |
| AI 依赖 | 当前无 AI/OCR 依赖，也无加密工具类 | 根与子模块 `pom.xml`、`common/util` 目录 |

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
| AI-0 | 治理基座与基础设施 | 全局开关、模型管理列表、脱敏层、调用网关、审计表、草稿组件 | 关任一开关后系统行为与今天完全一致；开后可选模型、可脱敏、可留痕 |
| AI-1 | 采购决策段 | 评标建议 → 人确认 → 采购单草稿 | 询价 → 评标 → 下单 E2E 跑通 |
| AI-2 | 门店运营段 | 销售历史 → 要货建议 → 要货单 | 销售 → 建议 → 要货 → 收货 E2E 跑通 |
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

## 5. 任务清单

任务编号规则：`AI-{阶段}-{序号}`。完成后把表内 `[ ]` 改为 `[x]`。

### AI-0 治理基座与基础设施

| 完成 | ID | 任务与改动 | 引擎 | 验收标准 |
| --- | --- | --- | --- | --- |
| [ ] | AI-0-1 | `common/ai` 目录：`AiClient` 接口 + `JdkAiClient`（`java.net.http.HttpClient` 单例，HTTP/1.1、`Redirect.NEVER`、connect 5s、按模型超时）、`AiGateway`（唯一业务入口：开关判定 → 选模型 → 脱敏 → 调用 → 落日志 → 降级）、`AiModelResolver`、`AiCredentialCipher`、`AiErrorCode`；请求/响应体用 Jackson，提示词放 `resources/ai/prompt/{task_type}.txt` 带版本号 | HTTP + LLM | 业务代码拿不到 `HttpClient` 与密钥明文；超时、4xx/5xx、非法 JSON 一律返回空结果并记日志，不回滚业务；单测注入 stub，`ai.mock=true` 可离线跑通链路，均不访问外网 |
| [ ] | AI-0-2 | 数据库开关：`sys_config` 键 `ai_global_enabled`（管理端运行级，改值走 `SysConfigController` 的 `system:config:edit` 与 `@OperationLog`）；`GET /api/admin/ai/settings` 返回状态与默认模型摘要 | 规则 | 开关为假：AI 接口返回 `AI_DISABLED` 业务码、不发起外呼、前端入口隐藏；已生成的草稿不回写；关掉后其余功能无变化；没有配置模型时返回 `NO_MODEL` |
| [ ] | AI-0-3 | `ai_model` 迁移（幂等，头部依赖自检）+ 实体/Mapper/Service/Controller：显示名、`provider`、`endpoint_type`（0 本地/1 国内云/2 海外云）、`base_url`、`api_key_cipher`、`model_id`、`capability`（chat/vision）、`supports_json_mode`、`sensitivity_level`（可上送最高分级）、`max_tokens`、`timeout_ms`、`temperature`、`priority`、`status`、`is_default`、连通测试字段、备注 | 规则 | 脚本连续执行两次无副作用；文本与视觉模型各只有一个默认；新增默认停用；停用模型不被调用 |
| [ ] | AI-0-4 | 密钥安全：`AI_CREDENTIAL_KEY` 环境变量注入 AES-GCM 密钥（沿用 `FileAccessSigner` 的「缺失或 <32 字节即拒绝」写法）；密钥只写不回显，列表返回掩码，更新时空值表示不变更；`base_url` 仅允许 https（`localhost`/`127.0.0.1` 例外）且必须由管理员配置，用户输入不参与 URL 拼接 | 规则 | 数据库里看不到明文密钥；任何接口响应与日志不含密钥；非 https 云端地址保存被拒；缺失环境变量时保存模型给出明确提示 |
| [ ] | AI-0-5 | 连通性测试接口 `POST /api/admin/ai/model/{id}/test`（`system:ai:test`）：发一条无业务数据的固定探针，同时探测该模型是否支持 `response_format=json_object` 并回写 `supports_json_mode`，记录耗时与原因；测试失败不允许启用 | LLM | 测试请求不含任何业务数据；结果在列表可见；重复点击不产生多条日志垃圾 |
| [ ] | AI-0-6 | `AiDataSanitizer` + 数据分级字典（S1 内部/S2 商业敏感/S3 个人与凭证）：主体匿名化映射、手机号/身份证/邮箱/银行卡/座机/URL 正则打码、prompt 字段白名单、S2 按模型 `sensitivity_level` 拦截、S3 无条件剔除、出网前正则复扫命中即中止、返回内容同样过滤后再落日志；映射只在单次调用内存活，回填真实主体后才给前端 | 规则 | 单测覆盖手机号、姓名、供应商名、价格拦截、超限拒绝；构造越级 payload 时调用被拦并记 `SENSITIVE_BLOCKED`；脱敏前后字段数可对比 |
| [ ] | AI-0-7 | 结构化输出与反幻觉校验：请求带 `response_format`（不支持的模型走提示词约束 + 容错截取首个 JSON 对象）；反序列化到强类型草稿类后逐字段回查数据库（商品必须命中现有 ID、门店必须在该单据范围内、数量/单价必须可转 `BigDecimal` 且 > 0），越界字段丢弃并在前端标红 | 规则 | 模型编造的商品编码、超量数量、越权门店都不会进入草稿；单测覆盖非法 JSON、字段缺失、越界值 |
| [ ] | AI-0-8 | 独立线程池 `aiTaskExecutor`（core 2 / max 4 / 队列有界、满即拒并回「已有生成任务在跑」），与 `taskExecutor`（操作日志）隔离；管理端点击类同步等，定时批量走异步并先写 `status=0 生成中` | 规则 | 批量补货生成期间操作日志写入不受影响；并发重复点击不产生第二个任务 |
| [ ] | AI-0-9 | `ai_task_log` 迁移（幂等）+ 实体/Mapper/Service：task_type、biz_type、biz_id、store_id、supplier_id、model_id/model、prompt_version、sanitizer_version、status、confidence、payload_digest、masked_chars、blocked_fields、duration_ms、token 用量、adopted_by/time、error_msg；默认只存摘要不存原文 | 规则 | 生成/采纳/忽略/失败均落日志；同一业务可多次生成；`ai.log-payload=false` 时任何表字段都不含业务原文与密钥 |
| [ ] | AI-0-10 | 草稿元数据与幂等：DTO 统一 `aiTaskId/source/confidence/rationale`；按 `task_type+biz_type+biz_id+input_digest` 去重；重新生成替换未采纳草稿 | 规则 | 重复点击不产生重复草稿；已提交单据不被回写 |
| [ ] | AI-0-11 | 管理端页面：`views/system/ai.vue`（AI 总开关 + 参数 + 模型列表：新增/编辑/启停/设为默认/连通测试/删除）；菜单 `system_ai` 挂在系统管理下，按钮 `system_ai_edit`，动作码 `system:ai:view/edit/test`；`views/system/config.vue` 里保留 `ai_global_enabled` 的原始终态 | 前端 + SQL | 菜单按 `menu_code` 幂等插入且授权角色 1/2；无权限时按钮隐藏且接口拒绝；密钥输入框不回显历史值 |
| [ ] | AI-0-12 | 展示组件：管理端 `AiDraftBadge`、`AiRationaleDrawer`、差异高亮；小程序同型组件；统一 loading、失败与「AI 已关闭」提示 | 前端 | 两端可复用；开关关闭时入口不出现；提示文案区分「未启用」「无可用模型」「调用失败」 |
| [ ] | AI-0-13 | 配置与文档：yml 只留 `ai.credential-key`、`ai.log-payload`、`ai.default-timeout-ms`、`ai.retry`、`ai.mock`、`ai.log-retention-days`（连接信息与开关移出配置）；`supply-chain-backend/.env.example` 增加 `AI_CREDENTIAL_KEY`；AGENTS 生产环境变量清单、README、协议与隐私政策补「调用外部模型前先脱敏」说明 | 文档 | 文档键名与代码一致；`.env.example` 不含真实密钥；隐私说明覆盖供应商端上传报价图片的场景 |
| [ ] | AI-0-14 | 测试与门禁：开关拦截、模型选取、密钥加解密回环、脱敏规则、结构化输出校验、客户端降级与重试、日志写入单测 | 测试 | `mvn test`、`mvn clean package`、`pnpm typecheck`、`pnpm build` 通过；脱敏用例含真实格式手机号与身份证 |

### AI-1 采购决策段

| 完成 | ID | 任务与改动 | 引擎 | 验收标准 |
| --- | --- | --- | --- | --- |
| [ ] | AI-1-1 | 评标评分引擎：价格、可供量、供货周期、配送、质保/售后、`win_rate`、`performance_score` 归一化加权；权重可配置；缺失字段降权标注 | 规则/统计 | 单测覆盖单供应商、缺字段、价格异常、权重变化；输出分项得分与理由 |
| [ ] | AI-1-2 | 分店分配建议：按需求汇总（门店×商品×数量）分配，不超过可供量；供不应求按比例/优先级分摊并标注缺口 | 规则/优化 | 分配总数 ≤ 可供量且 ≤ 需求量；缺口可见；单测覆盖多门店与缺货 |
| [ ] | AI-1-3 | 评标建议接口：`GET /api/admin/inquiry/{id}/ai-evaluation`，`@SaCheckPermission("inquiry:award")`，只读；返回推荐行、得分、分配、理由、置信度；写 `ai_task_log` | 规则+LLM | 不写业务表；AI 关闭返回禁用标识；无可用模型时只回规则得分；通过 `AdminEndpointPermissionScanTest` |
| [ ] | AI-1-4 | 对比页接入：`QuoteCompareDialog.vue`/`CompareReportPanel.vue` 增加「AI 推荐」，回填中标行、采购价、门店分配；提交沿用 `quote/select`、`update-purchase-price`、`quote-item/update-store-allocation` | 前端+规则 | 人工可推翻；不新增批量写接口；`@OperationLog` 正常 |
| [ ] | AI-1-5 | 采购单草稿：`PreEditDialog.vue` 预填采购价、分配、备注；保存沿用 `/pre-edit-update` | 规则 | 校验规则不变；草稿可编辑；不自动创建采购单 |
| [ ] | AI-1-6 | 询价供应商名单建议：主供/备选绑定、中标率、履约分、供货周期、历史响应；规则生成，可增删 | 规则 | 不自动发起询价；推荐理由可见 |
| [ ] | AI-1-7 | 报价识别：供应商端 `pages/supplier/quote/detail.vue` 上传图片/PDF/Excel → 本地压缩与 EXIF 清理 → 视觉模型解析 → 按编码/名称/规格匹配询价明细 → 预填单价、数量、质保、备注；未匹配行标红；提交沿用 `submitQuote` | 多模态 | 不静默丢行；结果可编辑；原数量/绑定/锁校验不变；只有 `capability` 含 vision 且 `sensitivity_level≥2` 的模型才处理含价附件，否则提示改用本地模型；上传前给供应商一次明确告知 |
| [ ] | AI-1-8 | 门禁与 E2E：询价 → 报价 → 评标 → AI 推荐 → 调整 → 中标/分配 → 采购单 → 预编辑 → 收货 | 测试 | 全链路跑通；库存、成本、审核状态无异常；AI 日志可追溯；关开关后同链路行为与上线前一致 |

### AI-2 门店运营段

| 完成 | ID | 任务与改动 | 引擎 | 验收标准 |
| --- | --- | --- | --- | --- |
| [ ] | AI-2-1 | 需求计算引擎：销售净量（`sale_order_item` 扣 `sale_return_item`，排除作废）、可用库存（`quantity-locked_qty`）、在途（采购明细 `quantity` − 已入库 `actual_quantity-damaged_quantity`）、供货周期（绑定或报价） | 统计 | 单测覆盖无销售、退货、在途、部分收货、缺供货周期、取整；历史 <14 天标「数据不足」 |
| [ ] | AI-2-2 | 迁移：`replenishment_policy`、`replenishment_suggestion`；菜单 `replenishment` 与动作码 `replenishment:view/generate/adopt/policy`，授权角色 1/2 | SQL | 脚本可重复执行；按 `menu_code` 定位，不写死菜单 ID；头部含依赖自检 |
| [ ] | AI-2-3 | 生成任务：管理端手动生成 + `@Scheduled` 每日生成；Redisson 锁防重；按 `as_of_date+store+product` 幂等；开关关闭时任务直接跳过 | 规则 | 同日重复生成不重复行；多实例只跑一次；关闭后不再产生新建议与外呼 |
| [ ] | AI-2-4 | 门店智能要货：`pages/store/inquiry/new.vue` 增加「按建议填充」，展示建议量与依据，可改；提交沿用 `/api/store/purchase-request/create` | 统计 | 一键生成草稿；人工可改；门店端不出现成本、进价、毛利 |
| [ ] | AI-2-5 | 管理端补货建议：`views/replenishment/index.vue` 查看全部门店建议、维护策略、导出；不新增管理员代建要货单接口，采纳在门店端完成 | 规则 | 数据范围正确；菜单与权限生效；无成本泄露 |
| [ ] | AI-2-6 | 收货预填与差异：`pages/store/receipt/index.vue` 按采购/发货信息预填预计数量，实收与预计差异高亮，异常上报草稿沿用现有提交 | 规则 | 实收仍由门店填写；不自动入库；异常链不变 |
| [ ] | AI-2-7 | 盘点提示：`pages/store/stocktake/count.vue` 与盘点详情对差异大、负可用、长期零动销做提示 | 规则 | 提示可关闭；不自动改账；审核仍按实时库存重算差异 |
| [ ] | AI-2-8 | 销售导入映射：`views/sales/order/index.vue` 支持任意表头映射到固定列序，商品按编码/名称/规格匹配，预览未匹配行；表头样本送模型前剔除顾客与会员列；提交沿用 `importSales` | 规则+LLM | 不静默丢行；整批事务语义不变；未匹配可手工修正；含个人信息列时先脱敏 |
| [ ] | AI-2-9 | 门禁与 E2E：录入/导入销售 → 生成建议 → 门店采纳 → 审核 → 汇总 → 询价 → 收货 → 库存/流水核对 | 测试 | 库存不变式成立；成本快照正确；门店脱敏；日志无个人信息原文 |

### AI-3 协同分析段

| 完成 | ID | 任务与改动 | 引擎 | 验收标准 |
| --- | --- | --- | --- | --- |
| [ ] | AI-3-1 | 异常处理草稿：异常详情生成分类、处理建议、回复草稿；发送沿用现有响应接口；收件人姓名与手机号不上送 | LLM | 不自动发送；草稿可编辑；操作留痕 |
| [ ] | AI-3-2 | 审批风险摘要：要货审核弹窗、采购单详情显示超历史、重复、紧急、库存覆盖不足等提示 | 规则+LLM | 摘要不替代人工审核；不新增自动审批 |
| [ ] | AI-3-3 | 报表语义层问答：先定义指标与维度，自然语言 → 受控查询描述 → 现有 Mapper；禁止模型生成裸 SQL；按角色与门店限制；问答内容不落业务原文；如需逐字输出再评估 SSE | LLM+固定指标 | 越权查询被拒；指标与现有报表一致 |
| [ ] | AI-3-4 | 周报摘要：按周汇总采购、库存、销售毛利，生成文字摘要，只读可导出；云端模型场景下金额先做区间化 | LLM | 数字与报表口径一致；不落业务表 |
| [ ] | AI-3-5 | 采纳效果与安全审计视图：基于 `ai_task_log` 统计各 task_type 的生成、采纳、忽略、修改，以及 `SENSITIVE_BLOCKED`/失败原因分布；`ai_task_log` 保留期清理（默认 180 天） | 规则 | 口径固定；不采集个人敏感信息；清理只删日志行不动业务数据 |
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
| `AI_DISABLED` | 任一层开关关闭 | 短路返回，不外呼、不落新日志 |
| `NO_MODEL` | 没有满足能力与分级要求的启用模型 | 回退纯规则结果，提示去模型管理 |
| `SENSITIVE_BLOCKED` | 出网前复扫命中 S3 规则 | 中止调用，不落原始 payload |
| `TIMEOUT` / `UPSTREAM_5XX` / `RATE_LIMITED` / `CONN_ERROR` | 网络与上游 | 仅这几类允许重试 1 次，退避 1s、3s |
| `UPSTREAM_4XX` / `UPSTREAM_AUTH` | 401/403/400 | 不重试，列表标记模型待检修 |
| `BAD_JSON` / `TOKEN_LIMIT` | 响应不可解析、超出 `max_tokens` | 不重试，草稿置空 |

响应解析三级兜底：`response_format={"type":"json_object"}`（模型不支持则不带）→ 容错截取首个 `{` 到末个 `}` → Jackson 反序列化到强类型草稿类；真正的防幻觉关口是 AI-0-7 的字段回查，不是提示词。

多模态：`content` 数组内 `text` + `image_url`。本地模型直接内联 `data:image/jpeg;base64,...`（先压缩到 ≤1.5MB、清 EXIF）；含价附件一律走 base64，不生成免登录的文件签名 URL。

线程模型：AI 调用一次 5~30 秒，与操作日志共用的 `taskExecutor` 会互相拖累，所以单独一个 `aiTaskExecutor`（core 2 / max 4 / 有界队列）。管理端点击类同步等（超时即降级返回规则结果），每日补货与批量识别走异步，先写 `ai_task_log.status=0`。

提示词管理：`resources/ai/prompt/{task_type}.txt` + 代码内版本号，落进 `ai_task_log.prompt_version`，出问题能定位是哪版提示词。

### 6.2 数据库开关

| 载体 | 谁能改 | 关闭后的表现 |
| --- | --- | --- |
| `sys_config` 键 `ai_global_enabled` | 管理员在「AI 管理」页切换 | AI 接口返回 `AI_DISABLED`，`AiGateway` 直接短路，不查模型、不脱敏、不外呼、不落新日志 |

开关切换记录在 `sys_config` 的更新日志里（`@OperationLog`），不额外建审计表。低流量私有化部署，状态读取直接查库，不做跨实例缓存广播。没有配置任何模型时返回 `NO_MODEL`，同样不发起外呼。

### 6.3 模型注册表 `ai_model`

| 字段 | 说明 |
| --- | --- |
| `model_name` | 展示名，如「本地 Qwen2.5-14B」 |
| `provider` | `openaiCompatible` / `ollama` / 其他 OpenAI 兼容实现 |
| `endpoint_type` | 0-本地/内网、1-国内云、2-海外云；决定脱敏与数据分级默认策略 |
| `base_url` | 仅 https（本机例外），管理员填写，请求目标即该值 |
| `api_key_cipher` | AES-GCM 密文；接口只返回掩码，空值提交表示不变更 |
| `model_id` | 传给接口的实际模型标识 |
| `capability` | 能力位：chat、vision；报价识别只选含 vision 的模型 |
| `supports_json_mode` | 连通测试探测结果，决定是否下发 `response_format` |
| `sensitivity_level` | 该模型允许上送的最高数据分级（1 或 2），默认 1 |
| `max_tokens`、`timeout_ms`、`temperature` | 调用参数，逐模型可不同 |
| `priority`、`status`、`is_default` | 排序、启停、默认标记；文本与视觉各一个默认 |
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
7. 入站同样过滤：模型返回内容与错误信息写日志前过一遍，避免把敏感原文落到 `ai_task_log` 或前端提示里。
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
| `store_id`、`supplier_id` | 数据边界，可空 |
| `model_id`、`model`、`prompt_version` | 用的是哪条模型记录与提示词版本，便于回滚 |
| `sanitizer_version`、`payload_digest`、`masked_chars`、`blocked_fields` | 脱敏证据：只存摘要与计数，不存原文 |
| `status` | 0-生成中、1-已生成、2-已采纳、3-已忽略、4-失败（含 `SENSITIVE_BLOCKED`、`AI_DISABLED`、`NO_MODEL`） |
| `confidence` | 0~1，低置信度前端标红 |
| `input_digest` | 输入摘要，用于幂等 |
| `duration_ms`、`token_input`、`token_output` | 成本观察 |
| `adopted_by`、`adopted_time` | 采纳人 |
| `error_msg` | 失败原因（脱敏后） |

### 6.7 补货建议表

`replenishment_policy`：`scope_type`（0 全局/1 门店/2 分类/3 商品）、`scope_id`、`lookback_days`、`review_days`、`service_level`、`min_order_qty`、`enabled`。

`replenishment_suggestion`：`as_of_date`、`store_id`、`product_id`、`avg_daily_qty`、`daily_stddev`、`lead_days`、`available_qty`、`in_transit_qty`、`safety_qty`、`suggested_qty`、`status`（0 数据不足/1 待处理/2 已采纳/3 已忽略）、`reason`、`request_id`、`ai_task_id`。

唯一键：`(as_of_date, store_id, product_id, deleted)`，逻辑删除写法沿用 `IF(deleted=0,0,NULL)`。

### 6.8 草稿与闸口

1. AI 生成结果 → 前端回填现有表单/弹窗，展示「AI 草稿」标记、依据、置信度。
2. 人修改 → 沿用现有接口提交 → 写 `ai_task_log` 的采纳/修改结果。
3. 上一张单据确认后，可触发下一张草稿生成（如要货审核通过 → 询价草稿；报价截止 → 评标与采购单草稿），但仍停在草稿态。
4. 不新增独立审核流；现有状态机不动。

### 6.9 降级与置信度

- 开关关闭、无可用模型、LLM 超时/限流/非法 JSON：记录原因，返回规则结果或空草稿，不影响主流程，绝不绕过脱敏重试。
- 置信度低于阈值：不建议或标红，必须人工处理。
- 规则/统计引擎不依赖 LLM，AI 关闭时同等能力仍可用（只是没有解释与识别）。

### 6.10 权限与数据边界

| 端 | 能力 | 权限 |
| --- | --- | --- |
| 管理端 | AI 开关与模型管理、连通测试 | `system:ai:view` / `system:ai:edit` / `system:ai:test`，密钥字段只写不回显 |
| 管理端 | 评标建议、采购单预填、补货建议、异常草稿 | 沿用 `inquiry:award`、`purchaseOrder:edit`、`replenishment:*` 等动作码 |
| 门店端 | 智能要货、收货预填、盘点提示 | 仅本门店；只出数量，不出成本、进价、毛利；无模型配置入口 |
| 供应商端 | 报价识别、异常回复草稿 | 仅本供应商；不跨供应商读取；上传含价附件前需一次性告知；无模型配置入口 |

## 7. 验收指标

| 指标 | 定义 | 使用方式 |
| --- | --- | --- |
| 采纳率 | 未修改直接采纳的 AI 草稿 / 生成的草稿 | 首月观察，稳定后作为继续投入门槛 |
| 修改率 | 采纳但被修改的草稿 / 生成的草稿 | 修改率过高说明建议不可用 |
| 忽略率 | 人工忽略的草稿 / 生成的草稿 | 结合忽略原因排查场景 |
| 评标耗时 | 进入评标到采购单创建的平均时长 | 与上线前对比 |
| 分单缺口 | 供不应求时未满足的需求量 | 越低越好，允许合理缺口 |
| 要货误差 | 建议量与实际销量的偏差（按品类观察） | 首月只观察，不收窄参数 |
| 导入未匹配率 | 未匹配商品行 / 导入总行数 | 直接决定识别可用性 |
| 脱敏拦截数 | `SENSITIVE_BLOCKED` 次数与命中字段类型 | 不为 0 时先修规则，不放宽上限 |
| 模型失败率 | 超时/非 2xx/非法 JSON / 总调用 | 持续偏高则换模型或关掉对应能力 |

首月只观察、不设硬指标；稳定后再决定是否把「采纳率 ≥ 60%、修改率 ≤ 30%」作为继续投入的条件。

## 8. 不做清单

- 无人确认的自动提交、自动审批、自动作废。
- 模型直接生成裸 SQL 的报表问答。
- AI 代填实收数量、实盘数量，或绕过 `InventoryMovementSupport` 改库存。
- 默认把供应商价格、客户信息、个人信息发到云端。
- 把模型密钥回显给前端、写进仓库、打进日志或错误提示。
- 面向门店端/供应商端开放模型配置或开关，配置只在管理端。
- 提供「一键关闭脱敏」的开关；本机模型可放宽分级上限，但剔除规则不整体关闭。
- 引入 Spring AI、向量库、工作流引擎、Agent 编排框架。
- 多智能体跨企业自动编排（供应商、门店、总部全自动协商）。
- 微调、RAG 知识库：当前场景不需要，先不加。

## 9. 风险与应对

| 风险 | 表现 | 应对 |
| --- | --- | --- |
| 数据外泄 | 报价、价格、个人信息进入云端模型 | 数据库开关默认关；数据分级拦截；主体匿名化；出网前复扫命中即中止；云端模型上限默认 S1 |
| 密钥泄露 | 数据库或备份文件带明文密钥 | `AI_CREDENTIAL_KEY` 环境变量加密落库；只写不回显；日志与错误信息过滤密钥 |
| 越权配置 | 非管理员改开关或把模型指向自己的地址 | `system:ai:edit` 动作码 + `@OperationLog`；`base_url` 协议白名单，不接受任何非管理员输入 |
| SSRF | 模型地址指向内网敏感服务 | 只允许管理员配置且必须 https；请求目标固定为配置值；探针接口不接受 URL 参数；`Redirect.NEVER` |
| 复名风险 | 匿名化后模型仍能从上下文认出供应商 | 单次调用只带该任务必要行，不带全量清单；匿名映射不落盘；理由文本回填真实主体后再展示 |
| 模型幻觉 | 编造商品、数量、价格 | 强类型反序列化 + 字段回查数据库，越界即丢弃标红 |
| 盲签 | 用户不看理由直接确认 | 确认界面显示差异与依据；低置信度标红；抽样复核 |
| 冷启动 | 新装无销售历史，要货建议不可用 | 标注「数据不足」；按品类/同业态均值仅作参考；不硬算 |
| 线程占用 | 批量生成把日志与业务线程拖慢 | 独立 `aiTaskExecutor`、有界队列、重复点击直接拒绝 |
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
- 新增管理端写接口声明 `@SaCheckPermission`，需要审计的加 `@OperationLog`。
- 菜单通过 `menu_code` 幂等插入，不写死 `sys_menu` 主键。
- 门店端响应不出现成本、进价、毛利；两端不出现模型配置入口。
- 脱敏用例逐条验证（手机号、身份证、姓名、供应商名、价格），并确认 `ai_task_log` 与响应体中查不到原文与密钥。
- 数据库开关关闭后，跑一遍受影响链路，行为与 AI 上线前一致。
- E2E 覆盖正常、部分收货、异常、作废等状态，不只跑主路径。
- 不提交 `target/`、`dist/`、`node_modules/`、密钥与真实个人信息。

## 11. 待确认

- 第一段是否按「采购决策段」优先，还是先做「门店运营段」。
- 模型密钥加密口令：新增 `AI_CREDENTIAL_KEY` 环境变量（推荐），还是复用 `FILE_ACCESS_SECRET` 派生。
- 报价识别是否允许把含价附件发到云端；不允许则只在配了本地视觉模型时开放该入口。
- S2（价格/成本）默认仅本地模型这一条，是否需要在管理端做成可见的独立确认勾选。
- `ai_task_log` 的采纳效果与安全审计视图是否放进「系统管理」，还是并入「数据报表」。
- 报表问答是否需要逐字流式输出（要则 AI-3-3 需引入 SSE）；不则统一非流式。
- 是否需要在 README 的后续规划中登记本计划。
