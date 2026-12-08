/**
 * 询价管理模块的类型定义。
 * 列表、详情、报价对比等弹窗共用，避免 any 扩散。
 */

/** 询价单商品明细行 */
export interface InquiryItemDetail {
  productName: string
  productCode: string
  specification: string
  unit: string
  quantity: number
}

/** 询价单（列表行与详情共用；详情多带 items/validDays 等字段） */
export interface InquiryItem {
  id: number
  inquiryNo: string
  inquiryMode: string
  deadline: string
  status: string
  productCount?: number
  supplyRequirement?: string
  remark?: string
  validDays?: number
  createTime?: string
  items?: InquiryItemDetail[]
}

/** 顶部统计卡数据 */
export interface InquiryStatistics {
  inquiringCount: number
  quotedCount: number
  completedCount: number
  closedCount: number
  /** 报价截止但未定标的询价单数（第 5 张卡） */
  expiredCount: number
}

/** 导入要货明细的单行错误 */
export interface ImportRowError {
  rowNum: number
  storeCode: string
  productCode: string
  message: string
}

/** 导入结果 */
export interface ImportResult {
  success: boolean
  importedRows?: number
  aggregateNo?: string
  errors?: ImportRowError[]
}

/** 多维度比价报告：供应商综合评分行 */
export interface ComparisonSupplierRow {
  rank: number
  supplierName: string
  supplierLevel?: string
  performanceScore?: number
  winRate?: number
  supplyCycle?: string
  totalAmount?: number
  priceDeviationPct?: number
  priceAbnormal?: boolean
  comprehensiveScore?: number
}

/** 多维度比价报告：矩阵中单个供应商报价格子 */
export interface ComparisonMatrixCell {
  supplierId: number
  supplierName: string
  unitPrice?: number
  isLowestPrice?: boolean
  priceAbnormal?: boolean
}

/** 多维度比价报告：商品横向比价矩阵行 */
export interface ComparisonMatrixRow {
  productId: number
  productName: string
  specification?: string
  avgPrice?: number
  lastPurchasePrice?: number
  historicalLowestPrice?: number
  avgPriceLastSixMonths?: number
  supplierPrices: ComparisonMatrixCell[]
}

/** 多维度比价报告 */
export interface ComparisonReport {
  abnormalWarnings?: string[]
  supplierRows?: ComparisonSupplierRow[]
  productMatrix?: ComparisonMatrixRow[]
}

/** AI 评标：单个维度的 0~100 得分 */
export interface AiDimensionScore {
  code: string
  label: string
  score: number
}

/** AI 评标：一条待评报价行（本地七维得分为基准列） */
export interface AiCandidateScore {
  /** 与后端送模型的 supplierIndex 同一个值，模型的推荐位次也指它 */
  supplierIndex: number
  quoteId: number
  quoteItemId: number
  supplierId: number
  supplierName: string
  score?: number | null
  rank?: number | null
  dimensions?: AiDimensionScore[]
  /** 缺数据的维度 code，权重已按其余维度归一 */
  missing?: string[]
  dataAbnormal?: boolean
  reason?: string
}

/** AI 评标：推荐行的分店分配，quantity 即提交给门店分配接口的值 */
export interface AiAllocationRow {
  storeId: number
  storeName?: string
  demandQuantity?: number
  quantity: number
  allocatedByOthers?: number
  note?: string
}

/** AI 评标：一条询价明细的建议 */
export interface AiEvaluationItem {
  inquiryItemId: number
  /** 对比弹窗按商品分页签，靠它对到当前签 */
  productId?: number
  productCode?: string
  productName?: string
  demandQuantity?: number
  candidates: AiCandidateScore[]
  aiSupplierIndex?: number | null
  aiQuoteId?: number | null
  aiQuoteItemId?: number | null
  allocations?: AiAllocationRow[]
  allocationNote?: string
}

/** AI 评标建议出参：aiReason 非 READY 时没有推荐位，但本地得分行照常返回 */
export interface AiBidEvaluation {
  inquiryId: number
  inquiryNo?: string
  riskLevel?: string
  aiReason?: string
  aiMessage?: string
  aiTaskId?: number | null
  model?: string
  confidence?: number | null
  rationale?: string | null
  generatedTime?: string
  items?: AiEvaluationItem[]
}

/** 历史价格：单条成交记录 */
export interface PurchaseHistoryRow {
  orderNo: string
  supplierName: string
  unitPrice: number
  quantity?: number
  subtotal?: number
  purchaseTime?: string
}

/** 历史价格：商品价格档案 */
export interface ProductPriceHistory {
  lastPurchasePrice?: number
  lastSupplierName?: string
  historicalLowestPrice?: number
  historicalHighestPrice?: number
  avgPriceLastSixMonths?: number
  purchaseCountLastSixMonths?: number
  minPriceLastSixMonths?: number
  totalHistoryCount?: number
  history?: PurchaseHistoryRow[]
}

/** 已选商品汇总弹窗的单行（父组件预组装，弹窗纯展示） */
export interface SummaryRow {
  key: string
  quoteId: number
  productId: number
  productName: string
  supplierName: string
  unitPrice: number
  quantityText: string
  subtotal: number
}

/** 报价单（报价对比弹窗主数据） */
export interface Quote {
  id: number
  supplierId: number
  supplierName: string
  totalAmount: number
  supplyCycle: string
  deliveryMode: string
  warranty: string
  afterSaleDesc: string
  status: string
  performanceScore?: number
  items?: QuoteItem[]
}

/** 报价明细行 */
export interface QuoteItem {
  id: number
  quoteId: number
  productId: number
  productName: string
  productCode: string
  specification: string
  unit: string
  quantity: number
  maxSupplyQuantity?: number
  actualSupplyQuantity?: number
  unitPrice: number
  subtotal: number
  purchaseQuantity?: number
  purchasePrice?: number
  status?: string
  /** 商品级质保方案（供应商按商品填写，缺省时回退报价单级） */
  warranty?: string
  storeAllocations?: StoreAllocation[]
  productImage?: number[]
  productVideo?: number[]
}

/** 门店分配行（持久化于 quote_item.store_allocations JSON） */
export interface StoreAllocation {
  storeId: number
  storeName: string
  quantity: number
  demandQuantity?: number
}

/** 比价商品标签信息（由报价明细聚合） */
export interface ProductInfo {
  id: number
  name: string
  productCode?: string
  totalQuantity: number
  unit: string
}

/** 门店下拉项 */
export interface StoreOption {
  id: number
  storeName: string
}

/** 直接询价：门店要货数量行（quoteItemId 关联报价明细） */
export interface DirectStoreQty {
  quoteItemId: number
  storeId: number | null
  quantity: number
}

/** 确认下单弹窗：尚未填写门店数量的商品分组（父组件预组装） */
export interface NoAllocationGroup {
  itemId: number
  productName: string
  supplierName: string
  price: number
  unit: string
  maxSupply: number
  rows: DirectStoreQty[]
}

/** 门店分配弹窗的可编辑门店行（勾选 + 采购数量） */
export interface StoreAllocationDraft {
  storeId: number
  storeName: string
  quantity: number
  checked: boolean
}

/** 要货汇总明细（按门店合并、未询价；quote_item 反查要货来源用） */
export interface DemandItem {
  storeId: number
  storeName?: string
  totalQuantity: number
  demandItemIds?: number[]
}

/** 创建询价单：要货汇总商品行（选择需求步骤） */
export interface DemandProductRow {
  id?: number
  productId: number
  productName: string
  productCode?: string
  specification?: string
  unit: string
  storeCount?: number
  totalQuantity: number
  /** 已被直接采购占用的数量（含待审核单据） */
  purchasedQuantity?: number
  /** 剩余需求：询价按这个量发起，不是 totalQuantity */
  remainingQuantity?: number
}

/** 供应商列表/选择行 */
export interface SupplierRow {
  id: number
  supplierName: string
  contactName?: string
  contactPhone?: string
  status?: string
}

/** 询价名单建议：单个候选供应商的勾选依据 */
export interface SupplierShortlistRow {
  supplierId: number
  supplierName: string
  /** supplier.status='0'；禁用供应商不进推荐位但仍列出 */
  enabled?: boolean
  primaryProducts?: number
  coveredProducts?: number
  maxSupplyCycleDays?: number
  winRate?: number
  performanceScore?: number
  /** 同类目历史响应 P90（分钟），样本不足 3 条时为 null */
  responseP90Minutes?: number | null
  responseSamples?: number
  recommended?: boolean
  reasons?: string[]
}

/** 询价供应商名单与报价截止日建议：纯规则实时计算，不调模型也不落 ai_task_log */
export interface SupplierShortlist {
  productCount?: number
  productsWithoutBinding?: number
  suppliers?: SupplierShortlistRow[]
  /** 后端已按 'yyyy-MM-dd HH:mm:ss' 序列化，可直接填进截止日期选择器 */
  deadline?: string
  /** P90=按历史响应时长，DEFAULT=样本不足退回默认有效期 */
  deadlineBasis?: string
  deadlineSupplierName?: string
  deadlineSamples?: number
  deadlineNote?: string
}

/** 直接询价：商品选择行 */
export interface ProductRow {
  id: number
  productName: string
  productCode?: string
  specification?: string
  unit: string
}

/** 商品分类树节点 */
export type CategoryTreeNode = {
  id: number
  label: string
  children?: CategoryTreeNode[]
}

/** 后端分页响应（拦截器已解包 Result.data，字段可能缺失） */
export interface PagedResult<T> {
  records?: T[]
  total?: number
}

