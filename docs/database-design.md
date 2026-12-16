# 数据库设计

MySQL 8.0.13+（迁移脚本使用函数索引）、InnoDB、utf8mb4。基线为 `supply-chain-backend/sql/supply_chain.sql`，之后按文件名顺序执行 `YYYY-MM-DD-主题.sql` 迁移脚本，完整顺序见 [AGENTS.md](../AGENTS.md)。

执行完整迁移后共 56 张表：基线 35 张、迁移新增 22 张，`2026-11-30-drop-distributed-lock.sql` 删除 1 张（`sys_distributed_lock`，锁已迁移到 Redis）。

## 通用约定

- 主键统一为自增 `id`；逻辑删除字段 `deleted`（0 未删除、1 已删除），MyBatis-Plus 自动过滤。
- 唯一索引普遍采用函数索引 `(IF(deleted = 0, 0, NULL))`，即只约束未删除记录，因此需要 MySQL 8.0.13+。
- 状态、类型全部存 `varchar` 码值，不建字典外键；码值与文案集中在 `StatusEnum`，前端通过 `utils/status.js`、`utils/dict.js` 映射。
- 除 `sys_role_menu` 的两条物理外键外，其余关联都由业务代码维护，没有数据库级外键约束。
- 系统是单组织多角色，所有表都没有 `tenant_id`，数据边界靠门店、供应商和业务单据绑定。
- 金额、单价、数量的列口径由 `2026-12-09-money-precision.sql` 收敛为三类：单价与成本单价一律 `decimal(12,4)`；金额与小计一律 `decimal(14,2)`；出入库、调拨、盘点、销售等台账数量一律 `decimal(10,2)`。比率与评分列（`ai_model.temperature`、`ai_task_log.confidence`、`supplier.performance_score`）不属于这三类。
- 例外只有 `replenishment_suggestion` 的 `avg_daily_qty`、`safety_qty`、`daily_stddev` 保留 4 位小数：它们是日均销与需求波动的中间量，截到 2 位会把补货点算低。
- Java 侧写入前统一过 `common/util/DecimalScale`，先按列口径舍入再乘算，让「库里单价 × 数量 = 库里金额」在字节层面成立；`MoneyPrecisionScanTest` 在构建期核对列类型与注释口径。

## 时间与期间口径

单据表上的时间列按「谁写入、之后能不能改、能不能当归属期」分成五类。混用会让同一张报表在不同日子给出不同数字，而这类差异只在月底对账时才暴露。

| 类别 | 代表列 | 写入者 | 规则 |
| --- | --- | --- | --- |
| 业务日期 | `sale_order.sale_time`、`sale_return_order.return_time`、`wms_stocktake_order.check_date` | 人填，缺省时落当天 | 期间归集的依据；提交、审核只补缺，不覆盖已填的值 |
| 期间键 | `replenishment_suggestion.as_of_date` | 生成任务写入 | 标记「哪一天的建议」，同一键下的行整批重算 |
| 事件时间 | `audit_time`、`supplier.audit_time`、`quote_submit_time`、`inbound_time`、`outbound_time`、`transfer_time`、`receive_time`、`wms_stocktake_order.effective_time`、`void_time`、`receiving_time`、`reject_ack_time`、`resolve_time`、`purchase_request.submit_time` | 服务器时钟在状态流转那一刻写一次 | 之后不回写，作废也不清空；没有业务日期的单据按它归期 |
| 计划与截止 | `inquiry_order.deadline`、`inquiry_order.expire_time`、`purchase_order.delivery_time`、`purchase_request.expected_arrival_time`、`replenishment_suggestion.ignored_until` | 人填或由规则算出的未来时点 | 只用于逾期与冷却判定，不作归属期 |
| 系统写入时间 | 每张表的 `create_time`、`update_time` | MySQL `DEFAULT CURRENT_TIMESTAMP` / `ON UPDATE CURRENT_TIMESTAMP` | 不是业务日期；`update_time` 不参与任何期间归集 |

- 代码里没有 `MetaObjectHandler`，也没有 `@TableField(fill = ...)`，`create_time` / `update_time` 全部由数据库写；唯一的显式写入是 `sys_log`。因此补录单据的 `create_time` 是录入日，不是业务发生日，不能拿它归期。
- 采购单、入库单、出库单、调拨单没有业务日期列，归期只能落在事件时间上，而未生效的单据事件时间是 NULL。入库、出库、调拨三个列表因此按 `IFNULL(inbound_time, create_time)`、`IFNULL(outbound_time, create_time)`、`IFNULL(transfer_time, create_time)` 过滤，否则这些单子在任意区间里都查不出来；采购单列表不提供时间区间，要货单列表按 `COALESCE(submit_time, create_time)` 筛。
- 盘点单有业务日期 `check_date`，列表筛选与展示列同源，都取清点日期并按整天粒度比较（`pageStocktake` 的起止入参是日期，不是时刻）；未生效的单子也有清点日期，不会漏在区间外。`effective_time` 只是审核生效事件，不作区间筛选。
- 采购单没有业务日期，报表的归期全部落在事件上，不再按录入日或会被改单刷新的 `update_time` 归集：「已完结金额与单量」「供应商本月完结额」取完结事件——该单最后一笔非占位收货的 `receiving_time` 与已解除异常的 `resolve_time` 中较晚者（`PurchaseOrderCompletionSupport`）；履约率、异常率与准时交付率的分子分母取同一批「按承诺归期进入窗口」的订单，跨月完成也不会超过 100%；供应商成交金额按承诺归期进窗，定标建单没有审核时间时以建单时刻充当承诺时刻（`COALESCE(audit_time, create_time)`，与台账下单承诺同源）；首页采购趋势、周报异常采购单数与询价页历史成交参考也取这一承诺时刻归期；报价统计按 `quote_submit_time` 归期。
- 要货与入驻各有事件时刻：`purchase_request.submit_time` 在门店提交要货的那一刻写下（提交即建单，存量由 `2026-12-16-request-supplier-event-time.sql` 按建档时刻回填），报表的要货单量与各门店要货数、门店列表的本月要货数、AI 审批风险的回溯窗口都按 `COALESCE(submit_time, create_time)` 归期，两端要货列表与详情显示的「提交时间」也取同一列。`supplier.audit_time` 只在第一次入驻审核通过时写下，「新增入驻」按它归期——待审核与驳回的申请还没入驻，不进任何期间，这两态该列为空。
- 台账流水不另设业务日期录入：`ledger_entry.biz_date` 由写入方从来源单据取（下单取审核通过日、收货取收货日、退供取出库日、折让取结案日、结算单取开票日或付款日），`period_key` 是它的生成列且只用于分组——没有期间关闭与锁期机制，补录旧单照样入账；`event_time` 记录实际时刻，不参与分桶。
- 作废窗口是业务日期与服务器时钟的双条件：`requireWithinVoidWindow` 判业务日期是否落在当日或次日，回填更早的单据照样能登记，只是落库后不能再作废，跨期只能走退货。
- 时钟只有一个来源：应用服务器本地时区，不做跨时区换算。日期判定用 `LocalDate`，截止与逾期判定用 `LocalDateTime`；同一方法内既比日期又比时刻时只取一次当前时间再派生，避免跨午夜时两次取值差一天。
- 新增单据表必须带一列人填的业务日期，不要复用 `create_time` 当归属期。

## 组织、账号与权限

```mermaid
erDiagram
    STORE ||--o{ STORE_ACCOUNT : "门店账号"
    STORE ||--o| WMS_WAREHOUSE : "一店一仓"
    SUPPLIER ||--o{ SUPPLIER_ACCOUNT : "供应商账号"
    SYS_ROLE ||--o{ SYS_USER : "角色"
    SYS_ROLE ||--o{ SYS_ROLE_MENU : ""
    SYS_MENU ||--o{ SYS_ROLE_MENU : ""
    SYS_MENU ||--o{ SYS_MENU : "父子菜单"

    STORE {
        bigint id PK
        varchar store_code UK "门店编码"
        varchar store_name
        varchar region
        varchar status
    }
    STORE_ACCOUNT {
        bigint id PK
        bigint store_id FK
        varchar account UK "登录账号"
        varchar password "BCrypt 哈希"
        varchar status
    }
    SUPPLIER {
        bigint id PK
        varchar supplier_code UK
        varchar supplier_name
        varchar audit_status
        varchar status
    }
    SUPPLIER_ACCOUNT {
        bigint id PK
        bigint supplier_id FK
        varchar account UK
        varchar password
        varchar status
    }
    SYS_USER {
        bigint id PK
        varchar username UK
        bigint role_id FK
        varchar status
    }
    SYS_ROLE {
        bigint id PK
        varchar role_code
        varchar role_name
    }
    SYS_ROLE_MENU {
        bigint role_id PK, FK
        bigint menu_id PK, FK
    }
    SYS_MENU {
        bigint id PK
        bigint parent_id FK
        varchar menu_code UK
        varchar menu_type
        varchar permission "按钮权限码"
        varchar component "对应前端视图路径"
    }
    WMS_WAREHOUSE {
        bigint id PK
        varchar warehouse_code UK
        bigint store_id FK, UK "一店一仓"
        varchar warehouse_type
    }
```

管理端用户挂单一 `role_id`，角色与菜单通过 `sys_role_menu` 多对多关联；菜单按 `menu_code` 定位，新增页面必须在迁移脚本里插入菜单记录。门店与供应商各自独立账号表，登录后 Token 记录来源，路由前缀决定可访问的接口。

## 商品与供应商

```mermaid
erDiagram
    PRODUCT_CATEGORY ||--o{ PRODUCT_CATEGORY : "父子分类"
    PRODUCT_CATEGORY ||--o{ PRODUCT : "分类"
    PRODUCT ||--o{ PRODUCT_SUPPLIER_BINDING : ""
    SUPPLIER ||--o{ PRODUCT_SUPPLIER_BINDING : ""

    PRODUCT_CATEGORY {
        bigint id PK
        varchar category_code UK
        bigint parent_id FK
        int level
    }
    PRODUCT {
        bigint id PK
        varchar product_code UK
        varchar product_name
        bigint category_id FK
        decimal reference_price
        varchar status
    }
    PRODUCT_SUPPLIER_BINDING {
        bigint id PK
        bigint product_id FK
        bigint supplier_id FK
        decimal supply_price
        int supply_cycle
    }
    SUPPLIER {
        bigint id PK
        varchar supplier_code UK
        varchar supplier_name
        varchar status
    }
```

`product_supplier_binding` 的唯一键是 `(product_id, supplier_id)`（未删除记录），同一商品可绑定多个供应商。供应商报价必须绑定本次询价涉及的商品，提交时按明细校验。

## 要货 → 汇总 → 询价 → 采购 → 收货

```mermaid
erDiagram
    STORE ||--o{ PURCHASE_REQUEST : "发起要货"
    PURCHASE_REQUEST ||--o{ PURCHASE_REQUEST_ITEM : ""
    PURCHASE_REQUEST ||--o{ PURCHASE_REQUEST_REVIEW_LOG : "审核记录"
    PURCHASE_REQUEST_ITEM ||--o{ DEMAND_AGGREGATE_ITEM : "汇总"
    DEMAND_AGGREGATE ||--o{ DEMAND_AGGREGATE_ITEM : ""
    DEMAND_AGGREGATE ||--o{ INQUIRY_ORDER : "发起询价"
    INQUIRY_ORDER ||--o{ INQUIRY_ORDER_ITEM : ""
    INQUIRY_ORDER ||--o{ QUOTE : "供应商报价"
    SUPPLIER ||--o{ QUOTE : ""
    QUOTE ||--o{ QUOTE_ITEM : ""
    INQUIRY_ORDER_ITEM ||--o{ QUOTE_ITEM : ""
    INQUIRY_ORDER ||--o{ PURCHASE_ORDER : "定标"
    QUOTE ||--o| PURCHASE_ORDER : "中标报价"
    SUPPLIER ||--o{ PURCHASE_ORDER : ""
    PURCHASE_ORDER ||--o{ PURCHASE_ORDER_ITEM : "按门店分配"
    QUOTE_ITEM ||--o{ PURCHASE_ORDER_ITEM : ""
    DEMAND_AGGREGATE_ITEM ||--o{ PURCHASE_ORDER_ITEM : "直采核销来源"
    STORE ||--o{ PURCHASE_ORDER_ITEM : ""
    PURCHASE_ORDER ||--o{ PURCHASE_ORDER_FULFILLMENT : "履约阶段"
    PURCHASE_ORDER ||--o{ PURCHASE_ORDER_ABNORMAL : "异常事件"
    PURCHASE_ORDER ||--o{ RECEIVING_RECORD : "门店收货"
    RECEIVING_RECORD ||--o{ RECEIVING_ITEM : ""
    PURCHASE_ORDER_ITEM ||--o{ RECEIVING_ITEM : ""
    PRODUCT ||--o{ PURCHASE_REQUEST_ITEM : ""
    PRODUCT ||--o{ DEMAND_AGGREGATE_ITEM : ""
    PRODUCT ||--o{ INQUIRY_ORDER_ITEM : ""
    PRODUCT ||--o{ QUOTE_ITEM : ""
    PRODUCT ||--o{ PURCHASE_ORDER_ITEM : ""
    PRODUCT ||--o{ RECEIVING_ITEM : ""
    STORE ||--o{ DEMAND_AGGREGATE_ITEM : "来源门店"
    STORE ||--o{ PURCHASE_ORDER_FULFILLMENT : ""
    STORE ||--o{ PURCHASE_ORDER_ABNORMAL : "门店上报"
    STORE ||--o{ RECEIVING_RECORD : ""
    SYS_USER ||--o{ PURCHASE_REQUEST_REVIEW_LOG : "审核人"

    PURCHASE_REQUEST {
        bigint id PK
        varchar request_no UK
        bigint store_id FK
        varchar status
        tinyint aggregated
    }
    PURCHASE_REQUEST_ITEM {
        bigint id PK
        bigint request_id FK
        bigint product_id FK
        decimal quantity
        decimal reference_price
    }
    PURCHASE_REQUEST_REVIEW_LOG {
        bigint id PK
        bigint request_id FK
        bigint reviewer_id FK
        varchar review_result
    }
    DEMAND_AGGREGATE {
        bigint id PK
        varchar aggregate_no UK
    }
    DEMAND_AGGREGATE_ITEM {
        bigint id PK
        bigint aggregate_id FK
        bigint request_item_id FK
        bigint store_id FK
        decimal total_quantity
        decimal purchased_quantity "直接采购已占用，含待审核"
        varchar inquiry_status
    }
    INQUIRY_ORDER {
        bigint id PK
        varchar inquiry_no UK
        bigint aggregate_id FK
        tinyint inquiry_mode
        varchar status
        datetime expire_time
    }
    INQUIRY_ORDER_ITEM {
        bigint id PK
        bigint inquiry_id FK
        bigint product_id FK
        decimal quantity
        varchar aggregate_item_ids "来源汇总明细，逗号分隔"
    }
    QUOTE {
        bigint id PK
        bigint inquiry_id FK
        bigint supplier_id FK
        decimal total_amount
        varchar status
    }
    QUOTE_ITEM {
        bigint id PK
        bigint quote_id FK
        bigint inquiry_item_id FK
        decimal unit_price
        decimal quantity
        decimal purchase_quantity
        decimal max_supply_quantity
        text store_allocations
    }
    PURCHASE_ORDER {
        bigint id PK
        varchar order_no UK
        bigint inquiry_id FK
        bigint quote_id FK
        bigint supplier_id FK
        decimal total_amount
        varchar status "含 9-待审核 / 10-已驳回 / 11-已作废"
        bigint operator_id "直采制单人"
        bigint audit_id "直采审核人"
        varchar pre_abnormal_status "异常前履约阶段"
    }
    PURCHASE_ORDER_ITEM {
        bigint id PK
        bigint order_id FK
        bigint quote_item_id FK
        bigint agg_item_id FK "来源需求汇总明细，直采才有"
        bigint store_id FK
        decimal quantity
        decimal unit_price
        decimal actual_shipped_quantity
    }
    PURCHASE_ORDER_FULFILLMENT {
        bigint id PK
        bigint order_id FK
        varchar stage
        varchar delivery_type
        bigint store_id FK
    }
    PURCHASE_ORDER_ABNORMAL {
        bigint id PK
        bigint order_id FK
        bigint store_id FK "门店上报时有值"
        varchar abnormal_type
        varchar abnormal_status
        decimal refund_amount
        int escalation_count
    }
    RECEIVING_RECORD {
        bigint id PK
        bigint order_id FK
        bigint store_id FK
        varchar status
        varchar pre_abnormal_status "异常前收货状态"
        tinyint abnormal_placeholder
    }
    RECEIVING_ITEM {
        bigint id PK
        bigint receiving_id FK
        bigint order_item_id FK
        decimal ordered_quantity
        decimal actual_quantity
        decimal damaged_quantity
    }
    STORE {
        bigint id PK
        varchar store_code UK
        varchar store_name
    }
    SUPPLIER {
        bigint id PK
        varchar supplier_code UK
        varchar supplier_name
    }
    PRODUCT {
        bigint id PK
        varchar product_code UK
        varchar product_name
    }
    SYS_USER {
        bigint id PK
        varchar username UK
        bigint role_id FK
    }
```

几个关键约束：

- `purchase_order` 唯一键 `(inquiry_id, supplier_id)`：一次询价对一个供应商只生成一张采购单。总部直接采购的单 `inquiry_id` 为空，唯一键对 NULL 不生效，同一供应商可分批开多张；防重复占用靠同一批 `agg_item_id` 的分布式锁加上 `purchased_quantity` 的条件更新，不靠唯一索引。
- `purchase_order.status` 的 `9`-待审核、`10`-已驳回、`11`-已作废只由直接采购写入，存量询价定标单保持原值不回填；读取面一律按这三值枚举排除，履约、库存、在途与报表分母里不出现它们。
- 需求核销按数量不按状态位：`demand_aggregate_item.purchased_quantity` 记已占用量（含待审核单），剩余需求 = `total_quantity - purchased_quantity`；只有占用到等于 `total_quantity` 才把 `inquiry_status` 置 `2`，部分采购后剩余需求仍可继续询价或直采，驳回与作废会把占用量退回；待审核单改单先退回本单旧占用再按新行重新占用，`purchase_order_item` 整单换一批而不是逐行改，不留「一半新一半旧」的中间态。
- `receiving_record` 唯一键 `(order_id, store_id)`：同一采购单同一门店只有一条收货记录；破损数量包含在实收数量内，入库量 = 实收 − 破损。
- 采购单的履约阶段由 `purchase_order_fulfillment` 按门店记录，异常挂起时把当前阶段写进 `purchase_order.pre_abnormal_status`，解除后据此恢复，避免异常恢复后停在错误节点。
- 异常事件单独成表，`purchase_order_abnormal.abnormal_status` 与订单状态解耦，一个订单可以产生多条异常记录。

## 门店仓储（WMS）

```mermaid
erDiagram
    STORE ||--o| WMS_WAREHOUSE : "门店仓"
    WMS_WAREHOUSE ||--o{ WMS_INVENTORY : ""
    PRODUCT ||--o{ WMS_INVENTORY : ""
    WMS_WAREHOUSE ||--o{ WMS_INVENTORY_LOG : ""
    PRODUCT ||--o{ WMS_INVENTORY_LOG : ""
    WMS_WAREHOUSE ||--o{ WMS_INBOUND_ORDER : ""
    WMS_WAREHOUSE ||--o{ WMS_OUTBOUND_ORDER : ""
    WMS_WAREHOUSE ||--o{ WMS_STOCKTAKE_ORDER : ""
    WMS_WAREHOUSE ||--o{ WMS_TRANSFER_ORDER : "调出仓/调入仓"
    STORE ||--o{ WMS_INBOUND_ORDER : ""
    STORE ||--o{ WMS_OUTBOUND_ORDER : ""
    STORE ||--o{ WMS_STOCKTAKE_ORDER : ""
    STORE ||--o{ WMS_TRANSFER_ORDER : "调出门店/调入门店"
    SUPPLIER ||--o{ WMS_INBOUND_ORDER : "采购入库"
    SUPPLIER ||--o{ WMS_OUTBOUND_ORDER : "采购退货"
    PURCHASE_ORDER ||--o{ WMS_INBOUND_ORDER : ""
    PURCHASE_ORDER ||--o{ WMS_OUTBOUND_ORDER : "采购退货"
    PRODUCT ||--o{ WMS_INBOUND_ITEM : ""
    PRODUCT ||--o{ WMS_OUTBOUND_ITEM : ""
    PRODUCT ||--o{ WMS_STOCKTAKE_ITEM : ""
    PRODUCT ||--o{ WMS_TRANSFER_ITEM : ""

    WMS_INBOUND_ORDER ||--o{ WMS_INBOUND_ITEM : ""
    WMS_OUTBOUND_ORDER ||--o{ WMS_OUTBOUND_ITEM : ""
    WMS_STOCKTAKE_ORDER ||--o{ WMS_STOCKTAKE_ITEM : ""
    WMS_TRANSFER_ORDER ||--o{ WMS_TRANSFER_ITEM : ""
    WMS_TRANSFER_ORDER ||--o| WMS_OUTBOUND_ORDER : "调出仓自动生成"
    WMS_TRANSFER_ORDER ||--o| WMS_INBOUND_ORDER : "调入仓自动生成"
    RECEIVING_RECORD ||--o| WMS_INBOUND_ORDER : "收货确认自动生成"
    RECEIVING_ITEM ||--o| WMS_INBOUND_ITEM : ""

    WMS_WAREHOUSE {
        bigint id PK
        varchar warehouse_code UK
        bigint store_id FK, UK "一店一仓"
        varchar warehouse_type
        int expiry_warn_days "临期预警窗口，0 不预警"
    }
    WMS_INVENTORY {
        bigint id PK
        bigint warehouse_id FK, UK
        bigint store_id FK
        bigint product_id FK, UK
        varchar batch_no UK "系统生成，空为历史未分批"
        varchar batch_key UK "batch_no 空值归一键"
        decimal quantity "账面数量"
        decimal locked_qty "调拨在途占用"
        decimal available_qty "可用量 = 数量 − 在途占用"
        decimal unit_cost "该批次移动加权均价"
        date production_date
        date expiry_date "FEFO 按此升序，空排最后"
        bigint supplier_id "入库来源供应商"
        int version
    }
    WMS_INVENTORY_LOG {
        bigint id PK
        bigint warehouse_id FK
        bigint store_id FK
        bigint product_id FK
        varchar batch_no "批次快照"
        date production_date
        date expiry_date
        bigint supplier_id
        varchar change_type "1-16"
        decimal change_qty
        decimal before_qty
        decimal after_qty
        varchar source_type
        bigint source_id
        bigint source_item_id "原单据明细，退货按此回原批次"
        decimal restored_qty "已恢复额度；NULL 未核实的旧行"
        decimal unit_cost "成本快照"
        decimal cost_amount
    }
    WMS_INBOUND_ORDER {
        bigint id PK
        varchar inbound_no UK
        bigint warehouse_id FK
        bigint store_id FK
        bigint order_id FK "采购单"
        bigint supplier_id FK
        varchar inbound_type "1-6"
        varchar source_type
        bigint source_id
        varchar status
        decimal total_amount
    }
    WMS_INBOUND_ITEM {
        bigint id PK
        bigint inbound_id FK
        bigint receiving_item_id FK
        bigint order_item_id FK
        decimal expected_qty
        decimal received_qty
        decimal qualified_qty
        decimal damaged_qty
        decimal unit_price
        varchar batch_no "批次快照"
        date production_date
        date expiry_date
    }
    WMS_OUTBOUND_ORDER {
        bigint id PK
        varchar outbound_no UK
        bigint warehouse_id FK
        bigint store_id FK
        bigint order_id FK "采购退货必填"
        bigint supplier_id FK "采购退货回填"
        varchar outbound_type "0-5"
        varchar source_type
        varchar status
    }
    WMS_OUTBOUND_ITEM {
        bigint id PK
        bigint outbound_id FK
        bigint order_item_id FK
        decimal outbound_qty
        decimal unit_price
        varchar batch_no "批次快照；跨批次出库按批次拆行"
        date expiry_date
    }
    WMS_STOCKTAKE_ORDER {
        bigint id PK
        varchar stocktake_no UK
        bigint warehouse_id FK
        bigint store_id FK
        varchar stocktake_type "0 全盘 / 1 抽盘"
        int total_items
        int missed_items
        decimal diff_amount
        varchar status
    }
    WMS_STOCKTAKE_ITEM {
        bigint id PK
        bigint stocktake_id FK
        bigint product_id FK
        decimal book_qty
        decimal actual_qty
        decimal diff_qty
        varchar batch_no "批次快照；批次按行盘点"
        date expiry_date
    }
    WMS_TRANSFER_ORDER {
        bigint id PK
        varchar transfer_no UK
        bigint from_store_id FK
        bigint from_warehouse_id FK
        bigint to_store_id FK
        bigint to_warehouse_id FK
        bigint outbound_id FK
        bigint inbound_id FK
        varchar status
    }
    WMS_TRANSFER_ITEM {
        bigint id PK
        bigint transfer_id FK
        bigint product_id FK
        decimal book_qty
        decimal transfer_qty
        varchar batch_no "实际调拨批次；审核时跨批次拆行"
        date production_date
        date expiry_date
        bigint supplier_id "原供应商快照"
    }
    WMS_STOCK_RESTORE_ACTION {
        bigint id PK
        varchar action_key UK "来源类型:来源ID:明细ID:动作类型"
        varchar source_type "wms_outbound_order / sale_order"
        bigint source_id
        bigint source_item_id
        decimal requested_qty "NULL 表示恢复该明细全部剩余额度"
        decimal restored_qty "NULL 未完成 / 0 确无可恢复"
    }
    STORE {
        bigint id PK
        varchar store_code UK
        varchar store_name
    }
    PRODUCT {
        bigint id PK
        varchar product_code UK
        varchar product_name
        int valid_days "保质期天数，空表示不按批次管效期"
    }
    RECEIVING_RECORD {
        bigint id PK
        bigint order_id FK
        bigint store_id FK
        varchar status
    }
    RECEIVING_ITEM {
        bigint id PK
        bigint receiving_id FK
        bigint order_item_id FK
        decimal actual_quantity
        decimal damaged_quantity
    }
    SUPPLIER {
        bigint id PK
        varchar supplier_code UK
        varchar supplier_name
    }
    PURCHASE_ORDER {
        bigint id PK
        varchar order_no UK
    }
```

仓储记到「门店仓 + 商品 + 批次」粒度，不含库位。批次号由系统在入库时按入库单生成，用户不维护、也不拆批并批；历史库存在批次号为空的行上，卖出即止，不做期初重算。几处由代码保证的关联没有外键：

- 收货确认生成入库单：`wms_inbound_order.source_type = 'receiving_record'`、`source_id` 指向 `receiving_record.id`，唯一索引 `(source_type, source_id)` 保证一张收货记录只生成一次入库单。
- 调拨审核生成成对凭证：出库单与入库单的 `source_type = 'wms_transfer_order'`，入库单 `source_id` 指向调拨单；调拨单回写 `outbound_id`、`inbound_id`。
- 入库单的 `source_type` 只有 `receiving_record`（收货确认自动生成）和 `wms_transfer_order`（调拨审核自动生成）两种；出库单、盘点单、调拨单的 `source_type` 取 `manual`（总部代登记）或 `store_submit`（门店发起），门店发起的单据才允许门店撤回、才向门店推送审核结果。
- 库存流水通过 `source_type + source_id` 反向定位业务单据，不建外键。

### 库存台账不变式

- `wms_inventory.quantity` 必须等于该仓库该商品该批次全部 `wms_inventory_log.change_qty` 之和；所有库存变动只能走 `InventoryMovementSupport`，禁止直接更新 `wms_inventory`。
- 可用量 = `quantity - locked_qty`，落成 `available_qty` 列；`locked_qty` 只承载调拨在途占用，出库、调拨、盘点都按可用量校验，批次拆行后同一商品多行，聚合与扣减都看列上的值。
- `wms_inventory` 唯一键 `(warehouse_id, product_id, batch_key)`，`batch_key` 是 `batch_no` 的生成列（`NULL` 归为空串），一个仓库一个商品一个批次只有一行；批次为空的行承载历史库存与不分批入库。
- 出库与销售按 FEFO 消费：有效期早的先出，无有效期排最后；跨批次时按批次拆明细行、逐行写流水，出库明细存 `batch_no` 与 `expiry_date` 快照，调拨明细另存生产日期与供应商。
- 成本按批次移动加权，各批次独立均价；入库更新该批次的 `unit_cost`，出库取该批次出库前均价且不改均价，流水逐笔记录 `unit_cost` 与 `cost_amount` 快照，历史流水不回算。
- 退货与作废回到原出库批次：流水 `source_item_id` 指回原单据明细，`restored_qty` 记该行已恢复额度（`NULL` 为未核实的旧行，`0` 为有明细但尚未恢复）；`wms_stock_restore_action.action_key` 唯一，以及流水 `uk_restore_log_action` 的 `(original_log_id, restore_action_id)` 唯一，保证同一恢复动作重放不二次回补。
- 作废与冲销只写反向流水，不删除历史流水：入库作废写类型 `13`，出库作废写类型 `14`。
- 临期口径：有效期当天仍算可售，只有 `daysToExpiry < 0` 才是已过期；库存徽标的窗口取仓库 `expiry_warn_days`（`0` 表示不预警），临期预警页另用页面选择的提前天数（默认 30，后端夹到 1~365），已过期批次不受窗口限制，两处都按「已过期 / 7 天内 / 预警期内」三档分桶，第 7 天算 7 天内。

库存流水变动类型（`wms_inventory_log.change_type`）：

| 码值 | 含义 | 码值 | 含义 |
| --- | --- | --- | --- |
| 1 | 采购入库 | 9 | 调拨出库 |
| 2 | 期初入库 | 10 | 退供出库 |
| 3 | 盘盈入库 | 11 | 领用出库 |
| 4 | 调拨入库 | 12 | 其他出库 |
| 5 | 其他入库 | 13 | 入库作废回滚 |
| 6 | 退货入库 | 14 | 出库作废回滚 |
| 7 | 报损出库 | 15 | 销售出库 |
| 8 | 盘亏出库 | 16 | 销售退货入库 |

## 销售与毛利

```mermaid
erDiagram
    STORE ||--o{ SALE_ORDER : ""
    WMS_WAREHOUSE ||--o{ SALE_ORDER : ""
    SALE_ORDER ||--o{ SALE_ORDER_ITEM : ""
    SALE_ORDER ||--o{ SALE_RETURN_ORDER : "退货"
    STORE ||--o{ SALE_RETURN_ORDER : ""
    SALE_RETURN_ORDER ||--o{ SALE_RETURN_ITEM : ""
    SALE_ORDER_ITEM ||--o{ SALE_RETURN_ITEM : "按原销售明细退"
    PRODUCT ||--o{ SALE_ORDER_ITEM : ""
    PRODUCT ||--o{ SALE_RETURN_ITEM : ""

    SALE_ORDER {
        bigint id PK
        varchar sale_no UK
        bigint store_id FK
        bigint warehouse_id FK
        varchar source_type "manual / store / import"
        varchar external_no UK "与 store_id 组合唯一"
        decimal gross_amount
        decimal discount_amount
        decimal net_amount
        decimal total_cost_amount
        varchar status
    }
    SALE_ORDER_ITEM {
        bigint id PK
        bigint order_id FK
        bigint product_id FK
        decimal qty
        decimal sale_price
        decimal net_amount
        decimal cost_unit "出库前移动均价快照"
        decimal cost_amount
    }
    SALE_RETURN_ORDER {
        bigint id PK
        varchar return_no UK
        bigint store_id FK
        bigint sale_order_id FK
        decimal refund_amount
        decimal total_cost_amount
        varchar status
    }
    SALE_RETURN_ITEM {
        bigint id PK
        bigint return_order_id FK
        bigint sale_item_id FK
        decimal qty
        decimal refund_price
        decimal refund_amount
        decimal cost_unit
        decimal cost_amount
    }
    STORE {
        bigint id PK
        varchar store_code UK
        varchar store_name
    }
    WMS_WAREHOUSE {
        bigint id PK
        bigint store_id FK, UK
    }
    PRODUCT {
        bigint id PK
        varchar product_code UK
        varchar product_name
    }
```

- 销售提交与成本快照在同一事务内完成，缺货整单失败；导入按 `(store_id, external_no)` 唯一键幂等。
- 销售不生成出库单，直接写库存流水类型 `15`；退货写类型 `16` 并回补库存。
- 退货按原销售明细累计可退量校验，成本按原 `cost_unit` 冲减。
- 销售与退货作废仅限业务时间为当日或次日；销售作废写类型 `14` 回补库存，退货作废写类型 `13` 扣回库存。
- 毛利报表只汇总 `sale_order`、`sale_return_order` 落账金额，不重新计算成本。

## 往来台账与结算

```mermaid
erDiagram
    SUPPLIER ||--o{ LEDGER_ENTRY : "party_id"
    SUPPLIER ||--o{ FINANCE_BILL : ""
    PURCHASE_ORDER ||--o{ LEDGER_ENTRY : "order_id"
    PURCHASE_ORDER_ITEM ||--o{ LEDGER_ENTRY : "order_item_id"
    PURCHASE_ORDER_ITEM ||--o{ FINANCE_BILL_ITEM : "行级核销"
    FINANCE_BILL ||--o{ FINANCE_BILL_ITEM : ""
    FINANCE_BILL_ITEM |o--o| LEDGER_ENTRY : "ledger_id"
    LEDGER_ENTRY |o--o| LEDGER_ENTRY : "reverse_of 指回被冲原行"

    LEDGER_ENTRY {
        bigint id PK
        varchar party_type "本期只有 supplier"
        bigint party_id "供应商ID"
        varchar entry_type "1-10，7-10 是反向行"
        decimal amount "带符号，增应付为正"
        date biz_date "归期依据"
        char period_key "yyyyMM 生成列"
        date due_date "仅收货行写入"
        bigint order_id FK
        bigint order_item_id FK
        varchar source_type "多态来源单据类型"
        bigint source_id "来源单据行ID"
        bigint reverse_of FK
        varchar idempotency_key UK "entry_type:source_type:source_id"
    }
    FINANCE_BILL {
        bigint id PK
        varchar bill_no UK "FB 发票 / PA 付款"
        varchar bill_type "1-发票登记 2-付款登记"
        bigint supplier_id FK
        date bill_date "台账行的 biz_date"
        varchar invoice_no "同号码只允许一条有效登记"
        decimal amount "明细求和，含税"
        varchar status "0待审核 1已确认 2已驳回 3已作废"
    }
    FINANCE_BILL_ITEM {
        bigint id PK
        bigint bill_id FK
        bigint order_id FK
        bigint order_item_id FK
        decimal quantity "按金额登记时可空"
        decimal amount
        bigint ledger_id "确认后回写的台账行"
    }
    SUPPLIER {
        bigint id PK
        varchar supplier_code UK
        varchar supplier_name
        int payment_term_days "0-现结，收货到期日的账期来源"
    }
```

分录类型（`ledger_entry.entry_type`）与它落在哪条投影：

| 码值 | 含义 | 金额方向 | 来源行 `source_type` |
| --- | --- | --- | --- |
| 1 | 采购下单（承诺） | 正 | `purchase_order_item` |
| 2 | 采购收货（应付发生） | 正 | `receiving_item` |
| 3 | 采购退供 | 负 | `wms_outbound_item` |
| 4 | 折让赔款 | 负 | `purchase_order_abnormal` |
| 5 | 发票登记 | 正 | `finance_bill_item` |
| 6 | 付款登记 | 正 | `finance_bill_item` |
| 7 | 下单作废回滚 | 负 | 与被冲行同源 |
| 8 | 收货作废回滚 | 负 | 与被冲行同源 |
| 9 | 退供作废回滚 | 正 | 与被冲行同源 |
| 10 | 结算单作废回滚 | 负 | 与被冲行同源 |

- `ledger_entry` 与 `wms_inventory_log` 同构，是「钱」的唯一台账：只增不改不删，作废由 `LedgerSupport` 写一条 `reverse_of` 指回原行的反向行。唯一例外是下单承诺（`1`）可整行重述金额（采购单预编辑改价后承诺要跟明细小计一致），结算分录（`5`/`6`）一旦入账只能走作废，否则「台账累计 = 实际应付」在对账时无法自证。
- 只有 `LedgerSupport` 能写这张表：`LedgerEntryMapper` 不得出现在 finance 模块之外，`new LedgerEntry(...)` 只允许在 `LedgerSupport` 里出现一次，任何 mapper XML 都不许对台账下 DML，`LedgerWriteAccessScanTest` 在构建期拦住这三类越界。
- 幂等键 `{entry_type}:{source_type}:{source_id}` 上是纯唯一索引 `uk_ledger_idempotency`（不带 `deleted` 表达式，删行也挡），存量回填与业务写入共用同一套键，重跑或并发重试都复用既有行而不是插出第二笔。
- 金额带符号写入，`3`/`4`/`7`/`8`/`10` 必须为负，`9` 冲的是负数退供、取反后为正，方向由 `LedgerEntryType.NEGATIVE_VALUES` 单点判定，写入方过 `checkSign`。
- 余额是投影不是列：下单承诺 = Σ(`1`,`7`)，应付发生额 = Σ(`2`,`3`,`4`,`8`,`9`)，已开票 = Σ(`5`) + Σ(`10` 且原行为 `5`)，已付款 = Σ(`6`) + Σ(`10` 且原行为 `6`)，未付 = 应付发生额 − 已付款，未开票 = 应付发生额 − 已开票。`10` 是发票与付款共用的反向行，只凭自己的类型分不清冲的是哪一类，四段投影都要顺着 `reverse_of` 连回原行取它的类型归位；Σ 全部行不等于任何余额，承诺并进发生额会把没收货的单子算成欠款。
- 读取面必须带 `party_type = 'supplier'`：`party_id` 与门店、仓库、供应商的主键共用一段数值空间，少这个谓词别人的分录会被摊进这家供应商，账龄卡与台账列表必然对不上。
- `due_date` 只落收货行，= `biz_date` + 写入时 `supplier.payment_term_days` 的快照，后续改账期不回溯历史行；反向行没有到期日，账龄按 `biz_date` 兜底归桶，否则作废回滚会被当成未到期而少算逾期。
- 账龄不落行级核销表：`PayableAgingSupport` 在读取时把冲减（退供、折让、收货作废、付款）按业务日期先进先出摊到最早未清的槽位上，槽位 = 收货行 + 退供作废行 + 冲付款的结算作废行，摊不掉的即超付，恒等式「未到期 + 逾期 1-30 + 31-60 + 61-90 + 91 以上 − 超付 = 未付」；桶边界含右端，逾期整天数落在 30/60/90 的那一行归较低桶，页面最后一列因此写「91 天以上」。
- 「还有余额」的判定档只有一个来源 `LedgerSupport.OPEN_UNIT = 0.005`：`selectSupplierPayable` 的 `HAVING`、应付卡片「N 家供应商有未付余额」的计数、对账单的超开与超付行数都取它，`LedgerSqlParityTest` 把 XML 里的字面量钉回这个常量；金额列只有 2 位，半分以下只能是舍入噪声。管理端两个页面给颜色阈值用的是同值的本地字面量（前端引不到 Java 常量），改这个数时那两处要一起看。
- 结算单：发票与付款共用 `finance_bill`，`bill_type` 分流，审核/作废/附件链只写一遍；`amount` 由明细行求和后写入，不接受前端直填；按含税口径登记，不拆税额。只有「已确认」写台账并把行ID回写 `finance_bill_item.ledger_id`，作废据此逐行冲回并只填 `void_time`（不清空审核留痕），驳回不产生分录。
- 同一发票号只允许一条待审核/已确认登记：`uk_invoice_no` 的第二段是表达式，只有未删除的待审核/已确认发票行取 `0`，付款行、驳回与作废的旧行取 `NULL`，而 `NULL` 不参与唯一判定；服务端登记前先查重，插入时把索引冲突翻成「刚被其他人登记」，两人同时提交同一张票由索引兜住。

明确不补的三条边界，写在这里而不是留给下一个人踩：

- 折让赔款（`4`）没有对应的反向类型，异常结案后改处理方式不会自动回滚这笔冲减；`checkSign` 认死 `4` 只能为负，界面也没有登记折让的入口，所以历史折让行本期不做更正冲回，只能靠对账单上的未开票/未付差额看出来人工调整。没有「作废异常单」这条链路，因此不新增类型 `11`。
- 跨单据的重复开票没有服务端硬拦（幂等键按结算明细行落，一张采购明细拆两行登记不会互相拦），超开靠对账单上并列的下单/收货/开票金额暴露。
- 供应商停用后仍可核销与作废它名下的存量单：欠款不会因为停用消失，拦在登记入口只会让这笔钱没有落点。

## 系统支撑

```mermaid
erDiagram
    SYS_DICT_CATEGORY ||--o{ SYS_DICT_ITEM : ""

    SYS_CONFIG {
        bigint id PK
        varchar config_key UK
        varchar config_value
        varchar config_group
    }
    SYS_DICT_CATEGORY {
        bigint id PK
        varchar category_code UK
        varchar category_name
    }
    SYS_DICT_ITEM {
        bigint id PK
        bigint category_id FK
        varchar item_value
        varchar item_label
    }
    SYS_LOG {
        bigint id PK
        varchar module
        bigint business_id "多态，指向被操作单据"
        varchar operator_name
        varchar result
    }
    SYS_NOTIFICATION {
        bigint id PK
        bigint receiver_id "多态接收人"
        tinyint receiver_type "0 门店 / 1 供应商 / 2 管理员"
        varchar is_read
    }
    SYS_NOTICE_CONFIG {
        bigint id PK
        varchar notice_code
        varchar notice_name
    }
    FILE_UPLOAD_INFO {
        bigint id PK
        varchar filename
        varchar url
        bigint size
    }
    FILE_STORAGE_CONFIG {
        bigint id PK
        varchar name UK
        varchar storage "local/minio/oss/cos"
    }
```

| 表 | 用途 |
| --- | --- |
| `sys_config` | 系统参数，`config_key` 唯一 |
| `sys_dict_category` / `sys_dict_item` | 字典分类与字典项，`category_code` 唯一 |
| `sys_log` | 操作日志，记录模块、业务 ID、操作人、结果 |
| `sys_notification` | 站内通知，按接收人类型区分管理端、门店、供应商 |
| `sys_notice_config` | 通知渠道与触发规则配置 |
| `file_upload_info` | 上传文件元数据，预览/下载地址由 `FILE_ACCESS_SECRET` 签名 |
| `file_storage_config` | 文件存储配置（本地磁盘或对象存储），`name` 唯一 |
| `sys_role_menu` | 唯一的物理外键表，角色删除时级联删除菜单关联 |

### 未画入 ER 的列

下列列在多张表里重复出现，语义是快照或多态引用，逐条连线会把图挤乱，统一在正文说明：

- 操作人快照：`operator_id` / `operator_name` 出现在 WMS 四类单据、库存流水、`sys_log` 与 `purchase_order` 等表，`operator_name` 冗余存储，不联表 `sys_user`；采购单上这两列只由总部直接采购写入，询价定标生成的单留空。
- 审核与作废快照：多数业务单据带 `audit_id` / `audit_name`（审核通过人），销售单与销售退货单另有 `void_id`（作废人）；采购单的 `audit_id` / `audit_remark` 同样只在直接采购链路上写，都是留痕快照，不建外键。
- 多态引用：`wms_inventory_log.source_id` 由 `source_type` 决定指向哪类单据；`ledger_entry.source_type` + `source_id` 同理指回产生这笔分录的那一行（`purchase_order_item` / `receiving_item` / `wms_outbound_item` / `purchase_order_abnormal` / `finance_bill_item`），`party_id` 由 `party_type` 决定指向供应商还是将来的客户；`sys_log.business_id` 由 `module` 决定；`sys_notification.receiver_id` 由 `receiver_type` 区分门店 / 供应商 / 管理员；`file_upload_info.object_id` 由 `object_type` 区分业务对象。这些列没有统一目标表。
- 冗余门店：WMS 单据、`wms_inventory`、`wms_inventory_log` 同时存 `store_id` 与 `warehouse_id`，用于门店端免联表查询，二者指向同一门店，由代码保证一致。
- `inquiry_order_item.aggregate_item_ids`：逗号分隔的汇总明细 ID 集合，用于回溯本次询价合并了哪些门店需求，不是单值外键。

## 迁移与基线

- 基线已包含全部采购链路、账号权限与系统表，旧库另补唯一索引与密码哈希；门店仓储、销售、直接采购、往来台账、AI 基座与补货建议都是基线之后的增量迁移。
- 只有一处有先后要求：金额精度收敛要先于台账回填，否则回填进来的金额带着旧列精度，「台账累计 = 实际应付」不成立。
- 直接采购不建新表、不改既有单据关系：采购单补制单人与审核人列，采购明细补 `agg_item_id`，需求汇总明细补 `purchased_quantity`，另写 `9`/`10`/`11` 三个状态字典项与「审核」「作废」两个按钮权限。
- 往来台账新建 `ledger_entry`、`finance_bill`、`finance_bill_item`，给 `supplier` 补账期天数，存量分录按 `purchase_order_item`（承诺）、`receiving_item`（收货）、`wms_outbound_item`（退供）、`purchase_order_abnormal`（折让赔款）四类来源行回填，与业务写入共用 `uk_ledger_idempotency`。
- AI 基座建 `ai_model` 与 `ai_task_log`，同一次迁移写入 `ai_global_enabled`、`ai_llm_disabled_tasks` 两个参数与「AI 调用记录」菜单；`ai_task_log` 只由 `common/ai` 的记账方法写入，业务单据不被它改动。
- 补货建议建 `replenishment_policy` 与 `replenishment_suggestion`，只由测算与采纳/忽略动作写入，不参与库存变动；建议行按（基准日, 门店, 商品）唯一，`status` 0-数据不足 1-待处理 2-已采纳 3-已忽略，`request_id` 指向采纳后生成的要货单，`ai_task_id` 指向本批共用的 `ai_task_log` 行。
- 每个迁移脚本可重复执行，头部带依赖自检；新增表或列时先执行迁移再启动新版本后端。
- 菜单与种子数据按 `menu_code`、业务编码定位，不写死主键。
