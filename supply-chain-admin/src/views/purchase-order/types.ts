/**
 * 采购履约模块的类型定义。
 * 列表、卡片视图与各操作弹窗共用。
 */

/** 采购单（列表行；items 仅用于统计商品数，明细结构由详情接口返回） */
export interface PurchaseOrder {
  id: number
  orderNo: string
  supplierName: string
  totalAmount: number
  status: string
  createTime: string
  /** 配送模式：0 直配 / 1 集采集配 */
  deliveryMode?: number
  /** 是否走越库流程：1 是 */
  crossDock?: number
  items?: unknown[]
}

/** 顶部统计卡数据 */
export interface PurchaseOrderStatistics {
  pendingPicking?: number
  picking?: number
  shipped?: number
  pendingReceive?: number
  completed?: number
  abnormal?: number
}

/** 履约异常记录（列表行） */
export interface AbnormalRecord {
  id: number
  orderNo: string
  supplierName: string
  abnormalType: string
  description: string
  abnormalStatus: number | string
  operatorName: string
  createTime: string
}

/** 履约异常统计数据 */
export interface AbnormalStatistics {
  /** 异常总数（各状态之和） */
  total?: number
  pending?: number
  processing?: number
  resolved?: number
  /** 已关闭（abnormal_status=3） */
  closed?: number
  escalated?: number
  todayNew?: number
}

/** AI 采购单草稿建议：建单事务提交后由串联任务生成，行与门店按当前明细重列 */
export interface AiPurchaseDraft {
  orderId: number
  orderNo?: string
  riskLevel?: string
  /** READY 或 NONE：回查只读已有草稿，不会带着调用失败原因回来 */
  aiReason?: string
  /** 预填生效时随保存带回，做采纳回写 */
  aiTaskId?: number | null
  model?: string
  confidence?: number | null
  rationale?: string | null
  generatedTime?: string
  rows?: AiPurchaseDraftRow[]
}

/** 一条中标报价行在本单里的建议 */
export interface AiPurchaseDraftRow {
  /** 与出境的 quoteItemKey 同源 */
  rowKey: string
  productCode?: string
  productName?: string
  unit?: string
  currentQuantity?: number
  /** 与本单一致或模型没给时为 null，面板不提示这一行 */
  suggestedQuantity?: number | null
  remark?: string | null
  allocations?: AiPurchaseAllocation[]
}

/** 行内单个门店的数量建议 */
export interface AiPurchaseAllocation {
  storeId?: number
  storeName?: string
  currentQuantity?: number
  suggestedQuantity?: number | null
}
