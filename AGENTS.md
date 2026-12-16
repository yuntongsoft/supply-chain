# 开发指南

面向新贡献者，功能清单、业务规则与迭代规划以根目录 [README.md](README.md) 为准；`supply-chain-backend/README.md` 是旧版说明，版本号和目录结构已过期，不要引用。

## 仓库结构

| 路径 | 说明 |
| --- | --- |
| `pom.xml` | Maven 聚合工程，同时作为 BOM 统一管理第三方依赖版本 |
| `supply-chain-backend` | Spring Boot 3 后端，唯一 Maven 子模块 |
| `supply-chain-admin` | Vue 3 + TypeScript + Element Plus 管理后台，pnpm 管理 |
| `supply-chain-app` | uni-app 小程序，包含门店端与供应商端 |
| `docs/database-design.md` | 表关系、关键字段与库存台账、往来台账不变式 |
| `docs/screenshots` | README 使用的截图 |

后端业务代码在 `com.supplychain.module` 下按模块分包：`dashboard`、`dict`、`file`、`finance`、`inquiry`、`product`、`purchase`、`report`、`sales`、`store`、`supplier`、`system`、`wms`；公共能力在 `com.supplychain.common`。

## 环境要求

- JDK 17
- Maven 3.8+
- MySQL 8.0.13+（迁移脚本使用函数索引）
- Redis 6.0+（登录态会话与分布式锁，本地默认 `localhost:6379`）
- Node.js 18+ 与 pnpm（管理后台以 `pnpm-lock.yaml` 为准）
- HBuilderX（运行微信小程序）

## 本地启动

### 数据库

开发环境读取 `application-dev.yml`：`localhost:3306` 的 `gitee_supply_chain`；账号默认 `root`，密码不写入仓库，启动前通过 `SPRING_DATASOURCE_PASSWORD` 环境变量提供。

```bash
mysql -u root -p -e "CREATE DATABASE IF NOT EXISTS gitee_supply_chain DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;"
mysql -u root -p gitee_supply_chain < supply-chain-backend/sql/supply_chain.sql
```

`supply_chain.sql` 是基线。仓储与销售能力在 `supply-chain-backend/sql/` 的日期脚本里，命名格式 `YYYY-MM-DD-主题.sql`，按文件名排序即执行顺序。全新库按下面的期次顺序执行：

- `2026-11-18-wms-inbound-inventory.sql`
- `2026-11-19-wms-outbound.sql`
- `2026-11-21-wms-stocktake.sql`
- `2026-11-23-wms-transfer.sql`
- `2026-11-27-wms-stocktake-full.sql`
- `2026-11-28-wms-cancel-reversal.sql`
- `2026-11-29-wms-cost.sql`
- `2026-11-30-sales.sql`
- `2026-11-30-purchase-order-abnormal-hold.sql`（采购单增加异常前阶段列，异常解除后据此恢复履约阶段）
- `2026-11-30-drop-distributed-lock.sql`（删除已迁移到 Redis 的 MySQL 锁表，可在任意期次之后执行）
- `2026-12-04-ai-foundation.sql`（AI 模型表、调用记录表与开关参数）
- `2026-12-06-ai-task-log-menu.sql`（AI 调用记录菜单）
- `2026-12-07-replenishment.sql`（补货建议策略表、建议表与菜单，须在 AI 基座之后执行）
- `2026-12-08-direct-purchase.sql`（直采制单/审核列、需求已占用数量、状态字典与审核作废权限）
- `2026-12-08-purchase-request-reject-ack.sql`（要货单的门店驳回已读时间列）
- `2026-12-09-money-precision.sql`（单价列收敛到 4 位、金额列收敛到 2 位，最后只读核对存量单据是否仍不自洽）
- `2026-12-10-ledger-payable.sql`（往来台账流水表、结算单表与财务菜单，并回填存量采购/收货/退供/赔款单据；须在精度收敛之后执行）
- `2026-12-12-wms-batch.sql`（库存批次维度与 batch_key 唯一索引、available_qty 列、原批次恢复凭证表、单据明细批次列、商品保质期与仓库临期预警窗口、临期预警菜单；须在十一期 WMS 各期次之后执行）
- `2026-12-13-wms-transfer-batch.sql`（调拨明细记录实际搬运批次：batch_no/production_date/expiry_date/supplier_id；审核时调出仓同商品多批次会拆行；须在 `2026-12-12-wms-batch.sql` 之后执行）
- `2026-12-16-request-supplier-event-time.sql`（要货单的提交时刻 `submit_time` 与供应商的入驻通过时刻 `audit_time`，含存量回填，报表归期靠这两列）

旧库升级另按需执行 `2026-11-05-rbac-index-password.sql`（RBAC、唯一索引、密码升级）。若旧库在菜单修复前跑过一期脚本，先执行 `2026-11-20-menu-repair.sql`，再重跑一遍 `2026-11-19-wms-outbound.sql`。

每个脚本都可重复执行，头部写了依赖自检和执行说明，执行前先看头部注释。新增表或列时先跑迁移再启动新版本后端，否则接口会因缺表缺列报错。

批次口径上线后可用 `supply-chain-backend/sql/2026-12-13-wms-batch-reconcile.sql` 对账：只有 SELECT，不建对象、不挂 compose，核对按批次的账实相等、恢复额度、空批次存量与临期分布。

### Redis

登录态会话与分布式锁都走 Redis，后端启动时建立连接，Redis 不可用时直接启动失败。Sa-Token 的会话数据由 `SaTokenRedisDao` 基于 Redisson 存进 Redis，键统一在 `supply-chain:satoken:` 前缀下（本机 Redis 常被多个项目共用，Sa-Token 默认键只带 token 名，不加前缀会和其他应用互相覆盖）；清空这些键或更换 `database` 会让已签发的 Token 全部失效。本地默认连接 `localhost:6379`、无密码、`database 0`：

```bash
docker run -d --name supply-chain-redis -p 6379:6379 redis:7-alpine
```

### 后端

```bash
cd supply-chain-backend
mvn clean package
java -jar target/supply-chain-backend.jar
```

默认启用 `dev` 配置，端口 `8081`，接口文档 `http://localhost:8081/doc.html`。生产启动追加 `--spring.profiles.active=prod`。

`mvn clean package` 会执行单元测试；只为快速打包时可加 `-DskipTests`，但提交前必须补跑测试。

### 管理后台

```bash
cd supply-chain-admin
pnpm install
pnpm dev
```

访问 `http://localhost:3000`，Vite 已把 `/api` 代理到 `http://localhost:8081`。提交前至少执行 `pnpm typecheck`；发布构建用 `pnpm build`。

### 小程序

用 HBuilderX 打开 `supply-chain-app`，运行到微信小程序模拟器。后端地址由 `VITE_API_BASE_URL` 注入，入口在 `utils/request.js`；未配置时开发环境回退到源码中的本机联调地址，生产构建必须显式注入。正式发布还需在微信公众平台配置 request 合法域名。

## 后端约定

### 包结构

```
module/<模块>/
├── controller/admin|store|supplier
├── service/ 与 service/impl/
├── mapper/（XML 在 resources/mapper）
├── entity/
├── vo/       # 请求入参
├── dto/      # 响应出参
└── support/  # 无状态计算、校验、事务支撑
```

不是每个模块都有全部目录，新代码就近放入现有分层，不要另起一套结构。

### 接口与数据对象

- 管理端查询入参用 `XxxQueryVO`，写操作入参用 `XxxSaveVO`、`XxxAuditVO` 等；响应统一用 `XxxDTO`，不要把 entity 直接返回给前端。
- 统一返回 `Result<T>`；分页返回 `Result<PageResult<T>>`，分页入参用 `PageParam`，兼容 `page/pageSize` 与 `page/size`，每页上限 100。
- 参数校验使用 `jakarta.validation` 注解并在 Controller 加 `@Valid`；业务失败抛 `BusinessException(errorCode, message)`，由 `GlobalExceptionHandler` 统一转换。
- Controller 加 `@Tag` 与 `@Operation`，保证 `/doc.html` 可读。

### 认证与权限

- 使用 Sa-Token，登录后请求头为 `Authorization: Bearer <token>`；登录态与会话存 Redis，多实例共享，不要改回默认内存 DAO。
- 路由前缀决定账号来源：`/api/admin/**`、`/api/store/**`、`/api/supplier/**`。门店与供应商 Token 不能调用管理端接口。
- 管理端 Controller 用 `@SaCheckPermission` 控制查看权限，多数标在类上；写操作在方法上补动作码，例如 `wmsInbound:cancel`。
- 管理端写接口必须声明 `@SaCheckPermission`，`AdminEndpointPermissionScanTest` 会在构建时拦截遗漏（仅登录态自身操作和上传在白名单）。
- 需要审计的写操作加 `@OperationLog(module, operationType, description)`，描述支持 `#{#id}` 形式的 SpEL。
- 不要随意往 `SaTokenConfig` 的公开路径里加接口。

### 数据访问与事务

- MyBatis-Plus：主键自增、逻辑删除字段 `deleted`、下划线转驼峰；复杂 SQL 放 `resources/mapper/**/*.xml`。
- 多表或多行写入加 `@Transactional(rollbackFor = Exception.class)`。
- 并发扣减、状态流转用条件更新、`selectForUpdate` 或唯一索引保证幂等，不要先查后改。
- 分布式锁统一用 `DistributedLock` 的模板方法：锁在事务外获取，锁内开启并提交业务事务，提交后释放；不要在 `@Transactional` 方法内直接加锁。
- 单价用 `decimal(12,4)`，金额用 `decimal(14,2)`，数量用 `decimal(10,2)`；Java 侧统一 `BigDecimal`，写入前先过 `common/util/DecimalScale` 归到列口径，再参与乘算，否则「库里单价 × 数量 = 库里金额」不成立。列口径的完整表述与统计量例外见 `docs/database-design.md`。

### 业务不变量

- 所有库存变动必须走 `InventoryMovementSupport`，禁止直接更新 `wms_inventory`。
- 库存行 `quantity` 必须等于该仓库该商品该批次全部 `wms_inventory_log.change_qty` 之和。
- `wms_inventory.locked_qty` 只承载调拨在途占用；可用量 = `quantity - locked_qty`，出库、调拨、盘点都按可用量校验。
- 批次是库存行的维度：唯一键为 `(warehouse_id, product_id, batch_key)`，`batch_key` 是 `batch_no` 的空值归一键，历史行与不分批的入库落在空批次上；批次号由系统在入库时生成，不支持手工维护、拆批或并批。
- 批次拆行后同一商品在库存里有多行，读取聚合与流水扣减都按批次行，不要退回按商品现算。
- 出库与销售按 FEFO（先到期先出，无有效期排最后）消费，跨批次时按批次拆明细行并逐行写流水；单据明细存批次快照，出入库与盘点记 `batch_no` 与 `expiry_date`，入库另记生产日期，调拨另记生产日期与供应商。
- 成本按批次移动加权，各批次独立均价，跨批次出库按批次逐行记成本金额。
- 退货与作废回到原出库批次：流水 `source_item_id` 指回原单据明细，`restored_qty` 记该行已恢复额度（`NULL` 为未核实的历史行、`0` 为有明细但尚未恢复），`wms_stock_restore_action.action_key` 与流水 `uk_restore_log_action` 保证同一恢复动作重放不二次回补；不能按商品随便挑个批次补回。
- 临期口径：有效期当天仍算可售，只有 `daysToExpiry < 0` 才是已过期；库存徽标的窗口取仓库 `wms_warehouse.expiry_warn_days`（`0` 表示不预警），临期预警页另用页面选择的提前天数（默认 30，后端夹到 1~365），已过期批次不受窗口限制；两处都按「已过期 / 7 天内 / 预警期内」分桶，第 7 天算 7 天内。
- 作废与冲销通过写反向流水完成，不删除历史流水。
- 门店端 WMS 响应通过 `WmsStoreViewSupport` 抹掉成本、单价、毛利；销售门店端接口不下发成本与毛利，页面也不得展示这些字段。
- 销售提交与成本快照在同一事务内完成；退货按累计可退量校验；销售与退货作废仅限业务时间为当日或次日。
- 单据归期看业务日期（`sale_time`、`return_time`、`check_date`），没有业务日期的看事件时间（要货单量看 `purchase_request.submit_time`、新增入驻看 `supplier.audit_time`，读取一律 `COALESCE(事件列, create_time)` 兜住回填前的旧行）；`create_time` 是录入日、`update_time` 会被任何改动刷新，两者都不作期间归集。提交与审核只补填业务日期，不得覆盖人已填的值，完整口径见 `docs/database-design.md` 的「时间与期间口径」。
- `purchase_order.status` 的 `9`/`10`/`11`（待审核、已驳回、已作废）不进履约、库存、在途、风险与报表分母；读取面按这三值枚举排除（Java 用 `PurchaseOrderStatus.INACTIVE_VALUES`，XML 用 `NOT IN`），不要用「状态小于某值」的范围比较。
- 总部直接采购建单只占用需求不起履约：提交即 `9`；`9` 是唯一可改档，改单必须「先退本单旧占用 → 再按新行占用 → 整单换明细」，顺序反过来会把自己占的量当成别人买走的，锁键取新旧需求行的并集并排重排序；审核通过的同一事务里才建 `purchase_order_fulfillment` 并通知供应商；驳回与作废按 `purchase_order_item.agg_item_id` 把数量退回 `demand_aggregate_item.purchased_quantity`。
- `demand_aggregate_item.purchased_quantity` 只由直接采购写入；剩余需求 = `total_quantity - purchased_quantity`，它是询价建单与门店自动分配共用的唯一分母，不分批次、不设唯一索引，分批采购靠同一批 `agg_item_id` 的分布式锁加条件更新防超占。
- 门店端首页待办只列门店自己做得动、做完即清零的事项，每行计数与落点列表用同一接口同一筛选；驳回这类终态提醒要有已读落点（`purchase_request.reject_ack_time` 由门店看完原因时写入），不能永久挂在待办里，也不能靠前端本地缓存。
- 往来台账 `ledger_entry` 是应付方向的唯一事实源，只有 `LedgerSupport` 的 `record` / `restateCommitment` / `reverse` / `reverseByKey` 能写：`LedgerEntryMapper` 不出 finance 模块、`new LedgerEntry(` 只出现在这一处、任何 mapper XML 不对台账下 DML，`LedgerWriteAccessScanTest` 在构建期拦住这三类越界。表 append-only，作废写 `reverse_of` 指回原行的反向行，不删行、不改额；唯一例外是下单承诺（`1`）可整行重述金额，结算分录（`5`/`6`）入账后只能作废。
- 台账余额是投影不是列：承诺 = Σ(`1`,`7`)、应付发生额 = Σ(`2`,`3`,`4`,`8`,`9`)、已开票与已付款各含 `10` 里对应那一半，未付 = 应付发生额 − 已付款；`10` 是发票与付款共用的反向行，只凭自己的类型分不清冲的是哪类，必须顺 `reverse_of` 连回原行归位，写死 `entry_type IN (...)` 就会算错。读写台账都要带 `party_type = 'supplier'`，`party_id` 与门店、仓库主键共用一段数值空间。
- 账龄不落行级核销表，读取时按业务日期先进先出摊派，恒等式「未到期 + 四个逾期桶 − 超付 = 未付」必须成立；「还有余额」的判定档只有 `LedgerSupport.OPEN_UNIT`（0.005）一个来源，XML 的 `HAVING` 字面量由 `LedgerSqlParityTest` 钉回它。
- 结算单只有审核通过才写台账，并把行ID回写 `finance_bill_item.ledger_id`，作废据此逐行冲回且只填 `void_time`；`amount` 由明细求和、不接受前端直填，含税口径不拆税额；同一发票号只允许一条待审核/已确认登记（`uk_invoice_no` 函数索引 + 登记前查重 + 索引冲突翻译）。
- 新增分录类型要同时改四处：`StatusEnum.LedgerEntryType`（含 `NEGATIVE_VALUES` 与 `reverseOf`）、`LedgerEntryMapper.xml` 的投影、`PayableAgingSupport` 的槽位/冲减归类、管理端 `utils/dict.ts` 的 `ledger_entry_type` 兜底项；缺一处就会出现台账页与账龄卡各说一套。
- 系统是单组织多角色，不使用 `tenant_id`；数据边界靠门店、供应商和业务单据绑定。

## 管理后台约定

- 路由由后端菜单动态生成，菜单的 `component` 对应 `src/views/{component}.vue`。新增页面除了 Vue 文件，还必须在迁移脚本里插入菜单记录，否则路由不会注册。
- 接口统一写在 `src/api/index.ts`，`src/api/request.ts` 的 `baseURL` 是 `/api/admin`，响应拦截器会解包 `data` 字段。
- 401 会清理登录态并回登录页，403 只提示无权限、不清 Token；不要在前端重复处理这两类状态。
- 按钮权限用 `v-permission`；一次点击会连续调用多个接口的按钮用 `v-permission.all`，避免中途 403。
- 页面按业务域分目录（如 `views/wms`、`views/sales`），与后端模块不必一一对应；提交前跑 `pnpm typecheck`。

## 小程序约定

- 门店端页面在 `pages/store/**`，供应商端在 `pages/supplier/**`，两端不要互相引用页面。
- 请求封装在 `utils/request.js`，统一携带 Token，并区分 401（清登录态）与 403（只提示）。
- 业务接口按端拆在 `utils/store-api.js`、`utils/supplier-api.js`、`utils/store-receipt-api.js` 等文件。
- 状态映射与字典读取使用 `utils/status.js`、`utils/dict.js`，不要在页面里硬编码状态文案。
- 图标统一走 `components/ScIcon.vue` + `utils/icons.js`（24×24 描边字形 + 按业务域分的语义色，SVG 现拼成 base64），不再新增 `static/icon` 位图引用：位图改尺寸就发糊，选中态要另画一张，圆角与投影还各自烘死在图里。一级入口用 `solid` 实色底配白色图形，行内次级才用淡底；同一组并列图标的 tone 必须属于同一套业务域配色。
- 门店端不得展示成本、进价与毛利。

## AI 接入

治理基座已落地：数据库开关、模型管理与密钥加解密、脱敏层、调用网关、`ai_task_log` 与调用记录页、采纳回写、上游串联。业务环节已按四段接入（环节清单与出境分级见 [docs/ai-tasks.md](docs/ai-tasks.md)），采购决策段（评标建议与分店分配、报价识别、采购单草稿串联、供应商名单建议）已全部接入；门店运营段（补货建议、门店智能要货、收货预填、盘点提示、销售导入映射）与协同分析段的异常处理草稿、审批风险摘要、报表语义层问答、周报摘要、采纳效果与安全审计视图代码已接入。下列约束对已落地代码与新增环节同等有效：

- 接入方式：JDK 17 `java.net.http.HttpClient` + 已装配的 Jackson，打 OpenAI 兼容的 `/chat/completions`；不引 Spring AI、向量库、工作流引擎、Agent 编排框架。AI 链路唯一的第三方新增依赖是 PDFBox 3.0.1，只用于把报价 PDF 按页渲染成位图交给视觉模型，不做文本抽取。
- 唯一调用入口是 `common/ai/AiGateway`，业务 Service 不直接持有 `HttpClient`、不直接读密钥。
- 唯一开闸是 `sys_config` 键 `ai_global_enabled`，关闭时不发起任何模型调用；另有一个只能收紧不能放开的环节级键（见下），不存在第二个「打开 AI」的入口。
- 模型连接信息由管理端「AI 模型管理」维护，密钥 AES-GCM 加密落库、只写不回显；口令来自环境变量 `AI_CREDENTIAL_KEY`。
- 上送数据先过 `AiDataSanitizer`：S3 个人信息永不进 prompt；S2 价格/成本默认只送本地模型，云端模型默认上限 S1，要上送 S2 必须管理员把该模型 `sensitivity_level` 显式提到 2。
- 独立线程池 `aiTaskExecutor`（core 2 / max 4），不复用操作日志的 `taskExecutor`。
- 串联草稿必须异步：业务事务内只写 `ai_task_log(status=0)`，`afterCommit` 后再投 `aiTaskExecutor`；审核事务内不调用模型，`@Transactional(rollbackFor = Exception.class)` 下 AI 超时会让整笔审核回滚。
- 采纳结果由提交接口的可空 `aiTaskId` 回写 `ai_task_log`（条件更新 `status 1→2`），批量草稿（补货建议）改由业务行 ID 取该行落库的 `ai_task_id`；回写失败不影响提交；不做「按 `task_type+biz_id` 反查最近一条」的隐式匹配。
- 会写 `ai_task_log` 的接口用 POST：`AdminEndpointPermissionScanTest` 只扫 POST/PUT/DELETE/PATCH，GET 会绕过门禁，且一次 5~30 秒的 GET 会被浏览器预取与代理重试。
- AI 只起草不自动提交；不直接写库；不绕过 `InventoryMovementSupport`。
- 门店端与供应商端不下发模型生成的自由文本理由，出参类不定义该字段，只出结构化数量与固定模板文案。例外只有一种：模型替该端本人起草的正文（供应商回复采购员的那段话）属于该端要发出去的内容，可下发并可编辑；采购侧的处理建议、依据文本仍按上一条拦截。
- 采纳回写只在人真的把草稿填进表单时发生：`aiTaskId` 随「填入」动作置位，读过一眼就提交、或表单里留着没点过填入的请求都不带这个字段，否则采纳率会被「看过但没用」抬高。
- 报价表格通道（Excel/CSV）的单价与数量一律由服务端本地读出，模型只允许回答「哪一列对应哪个字段」，且认回的列名必须在首行逐字命中；AI 关闸或没有可用模型时表格照常解析，不能因为模型不可用就报不了价。
- 门店端与供应商端不开放模型配置入口；门店端不出现成本、进价、毛利。
- 开关管的是「是否调用模型」，不是「业务功能是否存在」：禁止把「请先开启 AI」做成提交、审核或定标的前置条件，也禁止做成阻断性弹窗；关闸时已存的 AI 值只在服务端出参屏蔽并给 `aiDisabled` 标识，库里字节不动，不返回空列表、不改写纯规则行的说明。
- 环节级收紧另用一个键 `ai_llm_disabled_tasks`（逗号分隔 `task_type`），只能在总闸之上收紧不能反向放开；纯规则环节出现在这个串里时保存直接报错。
- 新增 `sys_config` 键必须同时交付读取方与「改值即变行为」的断言用例，否则就是死键；判定读取要覆盖「行缺失 / `status=1` / `config_value` 非 `'1'`」三态且都不抛异常，表读不到时同样判未启用。
- 出网前与入站后都要扫：模型回复里再出现 S3 内容时整条结果丢弃、按失败降级，不做打码后交付；商业敏感词按发起端隐去，`ai_task_log` 要落发起端与声明分级。
- 采纳与修改指标不加「人改过」标记列，按 `draft_values` 的结构化引用与业务既成事实回查比对，比较前按语义值归一（数值 `compareTo`、日期到秒、JSON 键排序），任一侧为空时单独一档不并入分母。
- 采纳效果的指标 Service 只注入 `AdoptionEvidenceProbe` 这一个窄接口，回查落在哪张表由各业务模块的探针自己回答，指标层不得 import 任何业务 Mapper；环节要么装探针，要么在 `AdoptionExemptions` 登记「无既成事实可比」的那句人话，`AiAdoptionProbeCoverageTest` 与 `AiLayeringTest` 在构建期钉住这两条。视图只出「已按建议执行 / 与建议不同（差多少）/ 无可比对的实际单据」三句与两个比例，读给管理员的话里不出现表名、列名与枚举码。
- 建议类计算复用现有算法与口径，不另写 AI 版本：门店分配沿用 `InquiryStoreAllocationSupport.autoAllocateStores` 的剩余需求分母，供货周期与询价截止日统一用最近秩法取 P90 并给样本下限与脏值过滤。
- `ai_task_log` 的写入走 `REQUIRES_NEW` 独立事务并在调用侧吞异常：业务回滚不能带走拦截记录，记账失败不能带崩业务；结论串一律「先替换密钥 → 再脱敏 → 再截断」。
- AI 入口显隐判定每端只收在一处 composable，走只要本端登录态的 `/api/{admin|store|supplier}/ai/entrances`（门店与供应商 Token 调不动 `/api/admin/**`），不复用挂 `system:ai:view` 的配置接口；依据抽屉只在管理端，且不提供任何写库动作。
- 串联的 `@Scheduled` 兜底只扫描与投递，不在调度线程内直接调用模型：默认 `TaskScheduler` 单线程且与过期询价、逾期检查同池，一轮 50 行 × 每行 5~30 秒会把其他定时任务一起拖住；投递被拒时行留在 `status=0` 交下一轮。
- 只读审计列表的时间窗在服务层收敛（AI 调用记录：未选起点按最近 7 天、跨度上限 90 天），分页与计数共用同一次归一化，实际生效区间随计数出参回一句说明，不在两个入口各取各的窗。
- 报表问答只走指标目录，不接受模型给的 SQL、表名或列名：目录编码逐字取自统计 DTO 字段名并由单测核对，取数复用 `ReportService`，答案由服务端按这些原值拼；新增可问的报表等于往目录加编码，必须同步 `AiDataSanitizerTest` 的出境键字面量与目录单测的 DTO 反射断言，否则「与报表口径一致」就失去证明。

## 数据库迁移

- 每次结构或种子变更新增一个 `YYYY-MM-DD-主题.sql`（主题用英文短横线连接，如 `2026-11-30-sales.sql`），不要修改已经执行过的迁移脚本。
- 脚本必须可重复执行：建表用 `CREATE TABLE IF NOT EXISTS`，加列前查 `information_schema`，种子用唯一键或 `WHERE NOT EXISTS` 去重。
- 菜单按 `menu_code` 定位，禁止写死 `sys_menu` 主键。历史上写死 ID 曾覆盖 4 个按钮权限；`uk_menu_code` 还会吞掉重复编码。`sys_config` 的 `uk_config_key` 与 `sys_menu` 的 `uk_menu_code` 都不含 `deleted` 表达式，被逻辑删除的旧行仍占用键，幂等种子要先 `UPDATE` 复活再 `INSERT`。
- 脚本开头放依赖自检查询，缺前置数据时明确提示先执行哪个脚本，参考 `2026-11-30-sales.sql`。
- 不要插入绕过库存写入口的演示单据，否则会破坏「库存数量 = 流水累计」。
- 种子中的密码与联系方式保持哈希或脱敏值，不要回填真实账号和手机号。

## 测试与提交

```bash
# 后端单元测试（Mockito，不依赖数据库）
cd supply-chain-backend
mvn test

# 后端完整构建（含测试）
mvn clean package

# 管理后台类型检查与构建
cd supply-chain-admin
pnpm typecheck
pnpm build
```

- 单元测试通过、构建通过都只是门禁，不等于功能已验证。提交前必须跑通受影响链路的端到端流程，尤其是库存、审核、作废与跨端展示。
- `mvn test` 会同时生成 JaCoCo 覆盖率报告：`supply-chain-backend/target/site/jacoco/index.html`。覆盖率只用于观察趋势，不设阈值门禁，不要为刷数字写空测试；新增测试优先覆盖刚修复的缺陷与状态流转分支。报告排除 entity、dto、vo、enums 等纯数据类，统计口径只含业务代码。
- 不要提交 `target/`、`dist/`、`node_modules/` 等构建产物。
- 提交前检查 `git status`，避免把本地配置、日志和密钥带进提交。

## 配置与安全

- 开发配置在 `application-dev.yml`；生产配置在 `application-prod.yml`，不提供数据源默认值，缺少环境变量会直接启动失败。
- 生产必须提供：`SPRING_DATASOURCE_URL`、`SPRING_DATASOURCE_USERNAME`、`SPRING_DATASOURCE_PASSWORD`、`SPRING_DATA_REDIS_HOST`、`SPRING_DATA_REDIS_PORT`、`SPRING_DATA_REDIS_PASSWORD`、`FILE_ACCESS_SECRET`（至少 32 字节）、`FILE_SERVER_URL`、`CORS_ALLOWED_ORIGINS`。
- `AI_CREDENTIAL_KEY`（模型密钥的 AES-GCM 口令，至少 32 字节）不在必配清单里：不配也能启动，只用本地/内网模型也不受影响，但保存带密钥的云端模型会被拒；换口令会让已存密钥全部解不开，只能重新录入。
- `application-dev.yml` 里的文件签名密钥只用于本地，不能带到生产。
- 生产关闭接口文档；不要在 prod 打开 `springdoc` 或恢复 Knife4j 增强。
- 不提交密钥、真实手机号、邮箱和明文密码。

## 依赖与代码风格

- 版本统一在根 `pom.xml` 的 `properties` 与 `dependencyManagement` 中管理，子模块声明依赖时不写 `<version>`。
- 不引入 Spring AI、向量库、工作流引擎、Agent 编排框架；AI 接入只用 JDK 自带 `HttpClient` + Jackson。
- Knife4j 4.5.0 的增强器与 springdoc 2.8.x 不兼容，当前 `knife4j.enable=false`；升级前先核对 springdoc 版本。
- 遵循根目录 `.editorconfig`：UTF-8、LF；Java/XML 4 空格，前端、YAML、SQL 2 空格。
- 注释用中文，只解释非显而易见的“为什么”；不要写步骤编号、复述代码或模板化 Javadoc。
- 构造器注入统一用 Lombok `@RequiredArgsConstructor`。

## 不要做

- 不要引入 `tenant_id` 或多租户改造。
- 不要绕过 `InventoryMovementSupport` 直接改库存表，也不要绕过 `LedgerSupport` 写 `ledger_entry`。
- 不要向门店端返回或展示成本、进价、毛利，也不要把 AI 生成的自由文本理由下发到门店端或供应商端。
- 不要写非幂等迁移、不要修改历史迁移脚本、不要写死菜单主键。
- 不要提交密钥、真实个人信息或未脱敏种子数据。
- 不要引入 Actuator、指标、APM、traceId、告警等运维监控组件；本项目是私有化低流量部署。
- 不要引入 Spring AI、向量库、工作流引擎、Agent 编排框架；AI 接入只用 JDK 自带 `HttpClient` + Jackson。
- 不要让 AI 直接写库或绕过 `InventoryMovementSupport` 改库存；AI 只起草，人工确认后再走现有 Service。
- 不要在审核或提交事务内同步调用 AI；串联草稿一律 `afterCommit` 异步。
- 不要把模型密钥、个人信息、价格与成本直发外部模型；上送前必须过 `AiDataSanitizer`，密钥只写不回显。
- 不要在门店端或供应商端开放模型配置或开关；配置只在管理端。
- 不要在未完成端到端验证时提交代码或宣称功能完成。