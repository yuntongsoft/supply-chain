// 商品
export interface Product {
  id: number
  code: string
  name: string
  brand: string
  spec: string
  unit: string
  category: string
  refPrice: number
  supplierCount: number
  status: number // 1=上架, 0=下架
  image?: string
  remark?: string
}

// 供应商
export interface Supplier {
  id: number
  name: string
  contact: string
  phone: string
  category: string
  level: string // A/B/C
  score: number
  status: number
  quoteCount: number
  winRate: number
}

// 门店
export interface Store {
  id: number
  name: string
  region: string
  level: string
  contact: string
  phone: string
  status: number
  requestCount: number
}

// 要货单
export interface PurchaseRequest {
  id: number
  code: string
  storeName: string
  productName: string
  quantity: number
  urgency: string
  submitTime: string
  status: string
}

// 询价单
export interface Inquiry {
  id: number
  code: string
  productCount: number
  supplierCount: number
  mode: string
  deadline: string
  status: string
}

// 采购单
export interface PurchaseOrder {
  id: number
  code: string
  supplierName: string
  storeCount: number
  productCount: number
  totalAmount: number
  status: string
  createTime: string
}

// 报价
export interface Quote {
  supplierId: number
  supplierName: string
  unitPrice: number
  totalPrice: number
  deliveryCycle: string
  qualityGuarantee: string
  deliveryMode: string
  score: number
  images: string[]
}

// API 通用类型
export interface AjaxJson<T = unknown> {
  code: number
  data: T
  msg: string
}

export interface PageParam {
  pageNum?: number
  pageSize?: number
  page?: number
  size?: number
}

export interface PageResult<T> {
  records: T[]
  total: number
  page: number
  size: number
  pages?: number
}

// AI 能力类型：code 只认后端 AiTaskType 登记的环节标识，不接受接口路径或权限码
export interface AiTaskState {
  code: string
  label: string
  llmUsable: boolean
  ready: boolean
  reason: 'READY' | 'RULE_ONLY' | 'AI_DISABLED' | 'TASK_DISABLED' | 'NO_MODEL' | 'CREDENTIAL' | string
  message: string
  /** 环节风险位：HIGH 的环节前端只做逐行差异确认，不给一键全部采纳 */
  riskLevel?: 'LOW' | 'MEDIUM' | 'HIGH' | string
}

export interface AiEntrance {
  end: string
  enabled: boolean
  ready: boolean
  reason?: string
  tasks: AiTaskState[]
}

export interface AiModel {
  id?: number
  modelName: string
  provider?: string
  endpointType: number
  baseUrl: string
  modelId: string
  apiKey?: string
  capability?: string
  supportsJsonMode?: number
  sensitivityLevel?: number
  maxTokens?: number
  timeoutMs?: number
  temperature?: number
  priority?: number
  status?: string
  isDefault?: number
  lastTestStatus?: number
  lastTestTime?: string
  lastTestMsg?: string
  remark?: string
  createTime?: string
  hasApiKey?: boolean
  apiKeyMask?: string
}

export interface AiSettings {
  enabled: boolean
  switchReason: string
  switchMessage: string
  ready: boolean
  readyMessage?: string
  credentialReady: boolean
  enabledModelCount: number
  defaultModelName?: string
  defaultModelId?: string
  endpointType?: number
  sensitivityLevel?: number
  supportsJsonMode?: boolean
  lastTestStatus?: number
  lastTestTime?: string
  lastTestMsg?: string
  llmDisabledTasks: string[]
  tasks: AiTaskState[]
}

/** ai_task_log 的一行：bizNo/storeName/supplierName/adoptedName 是后端顺着 ID 回查出来的 */
export interface AiTaskLog {
  id: number
  taskType: string
  taskLabel: string
  bizType?: string
  bizId?: number
  bizNo?: string
  storeName?: string
  supplierName?: string
  /** admin/store/supplier */
  endCode?: string
  /** 本次声明的数据分级：1-内部 2-商业敏感 */
  needLevel?: number
  modelId?: number
  model?: string
  promptVersion?: string
  sanitizerVersion?: string
  /** 0-手动点击 1-定时批量 2-上游串联 */
  triggerType?: number
  /** 0-待执行/生成中 1-已生成 2-已采纳 3-已忽略 4-失败或跳过 */
  status: number
  confidence?: number
  durationMs?: number
  promptChars?: number
  replyChars?: number
  tokenInput?: number
  tokenOutput?: number
  maskedChars?: number
  blockedFields?: string
  /** AiErrorCode 枚举名 */
  errorMsg?: string
  errorDetail?: string
  draftValues?: string
  rationale?: string
  adoptedName?: string
  adoptedTime?: string
  createTime?: string
}

/** 调用记录的筛选条件，分页与状态计数共用同一份 */
export interface AiLogQuery {
  taskType?: string
  status?: number
  endCode?: string
  modelId?: number
  keyword?: string
  startTime?: string
  endTime?: string
}

/** 状态计数：只有数量，采纳率另有唯一口径入口 */
export interface AiTaskStatusCount {
  pending: number
  generated: number
  adopted: number
  ignored: number
  failed: number
  total: number
  /** 时间窗被服务端兜底或收敛时的说明，所选区间原样生效时为空 */
  windowNote?: string
}

/**
 * 采纳效果的一个环节。比对结论固定三句：已按建议执行 / 与建议不同 / 无可比对的实际单据，
 * 服务端已把环节名与差量说明翻成中文，页面不再渲染 taskType 这类标识。
 */
export interface AiAdoptionTask {
  /** 只用于回跳调用记录列表时带上筛选，不显示 */
  taskType?: string
  taskLabel: string
  generated?: number
  adopted?: number
  ignored?: number
  pending?: number
  /** 批量环节的失败按批次计，与整行的条数口径不同，服务端给 null 时本列留空 */
  failed?: number | null
  insufficient?: number | null
  countNote?: string
  comparable?: boolean
  notApplicableReason?: string
  asAdvised?: number
  differed?: number
  noActualRecord?: number
  adoptionRate?: number | null
  modifyRate?: number | null
  diffNote?: string
  sampleNote?: string
}

/** 失败与拦截原因的一行：环节 × 原因 × 条数 */
export interface AiAdoptionReason {
  taskType?: string
  taskLabel?: string
  errorCode?: string
  reasonLabel: string
  count?: number
}

/** 采纳效果与安全审计整页出参 */
export interface AiAdoptionMetrics {
  startTime?: string
  endTime?: string
  windowNote?: string
  totalRows?: number
  tasks?: AiAdoptionTask[]
  reasons?: AiAdoptionReason[]
  reasonNote?: string
  security?: {
    outboundBlocked?: number
    inboundBlocked?: number
    rationaleUnverified?: number
  }
  chained?: {
    pending?: number
    generated?: number
    adopted?: number
    ignored?: number
    failed?: number
    oldestPendingTime?: string
    note?: string
  }
  retentionDays?: number
  retentionNote?: string
}

/** 管理端补货建议行；reason 是模型依据，仅管理端下发，门店端出参不含该字段 */
export interface ReplenishmentSuggestion {
  id: number
  asOfDate: string
  storeId: number
  storeName?: string
  productId: number
  productCode?: string
  productName?: string
  specification?: string
  unit?: string
  avgDailyQty?: number
  dailyStddev?: number
  leadDays?: number
  availableQty?: number
  pendingRecvQty?: number
  receivedQty?: number
  damagedQty?: number
  safetyQty?: number
  suggestedQty?: number
  /** 0-数据不足 1-待处理 2-已采纳 3-已忽略 */
  status: number
  /** 数据不足时缺的是哪一项，其他状态为空 */
  statusHint?: string
  ignoreTime?: string
  ignoredUntil?: string
  reason?: string
  requestId?: number
  requestNo?: string
  requestStatus?: string
}

/** 补货建议筛选条件 */
export interface ReplenishmentQuery {
  storeId?: number
  status?: number
  startDate?: string
  endDate?: string
  keyword?: string
}

/** 补货策略：范围命中哪一行就整行生效 */
export interface ReplenishmentPolicy {
  id?: number
  /** 0-全局 1-门店 2-分类 3-商品 */
  scopeType: number
  scopeId?: number
  /** 范围对象名称，全局为「全部商品」 */
  scopeName?: string
  lookbackDays: number
  reviewDays: number
  serviceLevel: number
  minOrderQty?: number | null
  ignoreCooldownDays: number
  enabled: number
  remark?: string
  createTime?: string
  updateTime?: string
}

/** 一条审批风险信号：判定与文案都在服务端算好，前端只按 state 上色 */
export interface ApprovalRiskSignal {
  /** OVER_HISTORY / DUPLICATE / STOCK_COVERAGE / URGENCY */
  code: string
  label?: string
  hit: boolean
  /** HIT-需要看一眼 INFO-已核对且正常 NA-样本不足，给不出结论 */
  state?: 'HIT' | 'INFO' | 'NA' | string
  detail?: string
  quantity?: number | null
  baseline?: number | null
}

/** 审核时该重点看哪几行，按倍数降序、覆盖天数升序排 */
export interface ApprovalRiskItem {
  productCode?: string
  productName?: string
  quantity?: number | null
  historyQty?: number | null
  multiple?: number | null
  coverageDays?: number | null
  note?: string
}

/**
 * 审批风险摘要出参：signals 与各项数值来自本地规则，AI 关闭时照常给；
 * 只有 aiSummary 来自模型，出参里没有「建议通过/驳回」这一项
 */
export interface ApprovalRisk {
  docType?: string
  docId?: number
  docNo?: string
  riskLevel?: string
  itemCount?: number
  totalQty?: number | null
  historyDays?: number
  historyAvgQty?: number | null
  /** 参与历史均值的单据数，小于 2 就不构成可比基准 */
  historyDocs?: number | null
  duplicateCount?: number
  duplicateDocs?: string[]
  stockCoverageDays?: number | null
  coverageFloorDays?: number | null
  urgentLevel?: string
  urgentLabel?: string
  signals?: ApprovalRiskSignal[]
  focusItems?: ApprovalRiskItem[]
  aiSummary?: string
  /** READY-拿到摘要，NONE-本次只核对规则未调用模型，其余是错误码 */
  aiReason?: string
  aiMessage?: string
  aiTaskId?: number | null
  model?: string
  generatedTime?: string
}

/** 问答给出的一个数：文本已按单位格式化，前端不再换算也不补小数位 */
export interface ReportQaValue {
  code?: string
  name?: string
  text?: string
}

/** 明细一行，label 是行粒度名称（门店 / 一级品类 / 供应商） */
export interface ReportQaRow {
  label?: string
  cells?: ReportQaValue[]
}

/**
 * 报表语义层问答出参：数字全部来自现有三个统计接口，answer 由服务端按这些数字拼；
 * 模型只决定「问哪张表、取哪几个指标、区间与行数」，aiReason=OUT_OF_SCOPE 时一次库都没查
 */
export interface ReportQa {
  question?: string
  /** store / purchase / supplier */
  dataset?: string
  datasetLabel?: string
  dimension?: string
  startDate?: string
  endDate?: string
  keyword?: string
  summary?: ReportQaValue[]
  rows?: ReportQaRow[]
  sortMetricLabel?: string
  sortOrderLabel?: string
  answer?: string
  /** 口径被收敛时给的解释，逐条摊开而不是并进答案句子 */
  notes?: string[]
  /** READY-已取到数，OUT_OF_SCOPE-问的口径不在三张报表里，其余是错误码名 */
  aiReason?: string
  aiMessage?: string
  aiTaskId?: number | null
  model?: string
  rationale?: string
  generatedTime?: string
}

/** 周报一行指标：value/previous 是服务端算好的原值，band 才是送出给模型的那段表述 */
export interface WeeklyMetric {
  key?: string
  label?: string
  value?: number | null
  previous?: number | null
  deltaPercent?: number | null
  direction?: 'UP' | 'DOWN' | 'FLAT' | null
  unit?: string
  band?: string
  basis?: string
}

/**
 * 运营周报：九个指标全部来自现有报表接口，环比与结论句在服务端按同一批数拼；
 * summary 只有页面展示，不进导出文件，aiReason 非 READY 时 summary 为空而数字照常给
 */
export interface WeeklyReport {
  weekStart?: string
  weekEnd?: string
  prevStart?: string
  prevEnd?: string
  /** false 表示这一周还没过完，统计只到今天 */
  weekClosed?: boolean
  metrics?: WeeklyMetric[]
  overview?: string
  notes?: string[]
  summary?: string
  aiReason?: string
  aiMessage?: string
  aiTaskId?: number | null
  model?: string
  generatedTime?: string
}

// ==================== 往来台账与结算 ====================

/**
 * 供应商应付汇总：四个投影各是一句话，没有哪一列单独等于「欠多少」。
 * 金额列由 SQL 按分录类型分桶，账龄列由付款先进先出摊派后回填，
 * 未付 = 五个账龄桶之和 − 超付，负数表示超付
 */
export interface SupplierPayable {
  supplierId: number
  supplierName?: string
  /** 下单承诺：已下单未收货也在这一列，不能并进应付发生额 */
  commitAmount?: number | null
  payableAmount?: number | null
  invoicedAmount?: number | null
  paidAmount?: number | null
  /** 负数表示开票超出已发生额 */
  uninvoicedAmount?: number | null
  /** 负数表示超付 */
  unpaidAmount?: number | null
  notDueAmount?: number | null
  overdue30Amount?: number | null
  overdue60Amount?: number | null
  overdue90Amount?: number | null
  overdue90PlusAmount?: number | null
  overdueAmount?: number | null
  overpaidAmount?: number | null
  earliestDueDate?: string | null
  earliestBizDate?: string | null
  /** 供应商当前账期，仅作解释；历史行的到期日是写入时快照 */
  paymentTermDays?: number | null
}

/** 应付账龄分布：台账页顶部卡片，与列表同一批筛选条件 */
export interface PayableAging {
  supplierCount?: number
  unpaidAmount?: number | null
  notDueAmount?: number | null
  overdue30Amount?: number | null
  overdue60Amount?: number | null
  overdue90Amount?: number | null
  overdue90PlusAmount?: number | null
  overdueAmount?: number | null
  overpaidAmount?: number | null
  earliestDueDate?: string | null
}

/** 往来流水行：只读投影，方向由 amount 的符号解释 */
export interface LedgerEntry {
  id: number
  supplierId?: number
  supplierName?: string
  /** 1-采购下单 2-采购收货 3-采购退供 4-折让赔款 5-发票登记 6-付款登记 7-10-各类作废回滚 */
  entryType?: string
  amount?: number | null
  bizDate?: string
  periodKey?: string
  /** 只有收货行有值，反向行的到期日为空 */
  dueDate?: string | null
  orderId?: number | null
  orderItemId?: number | null
  productId?: number | null
  sourceType?: string
  sourceId?: number | null
  sourceNo?: string
  reverseOf?: number | null
  eventTime?: string
  operatorName?: string
  remark?: string
}

/** 应付台账筛选：余额是时点数，不做期间筛选 */
export interface PayableQuery {
  supplierId?: number
  keyword?: string
  onlyUnpaid?: boolean
}

/** 往来流水筛选：流量按业务日期归期 */
export interface LedgerEntryQuery {
  supplierId?: number
  entryType?: string
  orderId?: number
  keyword?: string
  startDate?: string
  endDate?: string
}

/** 结算明细行 */
export interface FinanceBillItem {
  id?: number
  orderId?: number | null
  orderItemId?: number | null
  orderNo?: string
  productId?: number | null
  productName?: string
  quantity?: number | null
  amount?: number | null
  /** 有值表示该金额已写入往来台账 */
  ledgerId?: number | null
  remark?: string
}

/** 结算单：发票与付款共用一套字段，只有已确认的单进台账 */
export interface FinanceBill {
  id?: number
  billNo?: string
  /** 1-发票登记 2-付款登记 */
  billType?: string
  supplierId?: number
  supplierName?: string
  billDate?: string
  invoiceNo?: string
  amount?: number | null
  /** 0-待审核 1-已确认 2-已驳回 3-已作废 */
  status?: string
  operatorName?: string
  auditName?: string
  auditTime?: string
  auditRemark?: string
  voidTime?: string
  createTime?: string
  attachmentFileIds?: string
  remark?: string
  items?: FinanceBillItem[]
}

/** 结算单筛选 */
export interface FinanceBillQuery {
  billType?: string
  supplierId?: number
  status?: string
  keyword?: string
  startDate?: string
  endDate?: string
}

/** 结算单登记入参：合计金额由服务端按明细求和，前端不传 */
export interface FinanceBillSave {
  billType: string
  supplierId?: number
  billDate?: string
  invoiceNo?: string
  attachmentFileIds?: string
  remark?: string
  items: Array<{
    orderId?: number | null
    /** 选到采购明细即按行核销，只挂单不填则按整单核销 */
    orderItemId?: number | null
    quantity?: number | null
    amount?: number | null
    remark?: string
  }>
}

/** 对账单行：一张采购单的四投影差额 */
export interface StatementOrderLine {
  orderId?: number | null
  orderNo?: string
  firstBizDate?: string
  lastBizDate?: string
  /** 0 表示本期无动销、只是还挂着余额 */
  periodEntryCount?: number
  commitAmount?: number | null
  payableAmount?: number | null
  invoicedAmount?: number | null
  paidAmount?: number | null
  uninvoicedAmount?: number | null
  unpaidAmount?: number | null
  earliestDueDate?: string | null
}

/**
 * 供应商对账单：期初/本期/期末是流量切片，未开票与未付差额取截至期末的全量口径，
 * 各行合计必然等于表头
 */
export interface PayableStatement {
  supplierId?: number
  supplierName?: string
  startDate?: string
  endDate?: string
  openingUnpaidAmount?: number | null
  periodPayableAmount?: number | null
  periodInvoicedAmount?: number | null
  periodPaidAmount?: number | null
  closingUnpaidAmount?: number | null
  closingUninvoicedAmount?: number | null
  commitAmount?: number | null
  payableAmount?: number | null
  invoicedAmount?: number | null
  paidAmount?: number | null
  /** 0 表示开票额都不超过已发生额，三单口径自洽 */
  invoiceExceededCount?: number
  overpaidCount?: number
  lines?: StatementOrderLine[]
}

/** 对账单筛选：供应商必填，期间留空由服务端取本月 */
export interface PayableStatementQuery {
  supplierId?: number
  startDate?: string
  endDate?: string
}
