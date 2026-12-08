/**
 * 采购履约模块的类型定义。
 * 列表、卡片视图与各操作弹窗共用。
 */

/** 采购单（列表行；items 仅用于统计商品数，明细结构由详情接口返回） */
export interface PurchaseOrder {
  id: number
  orderNo: string
  supplierId?: number
  supplierName: string
  totalAmount: number
  status: string
  createTime: string
  /** 配送模式：0 直配 / 1 集采集配 */
  deliveryMode?: number
  /** 是否走越库流程：1 是 */
  crossDock?: number
  /** 询价定标生成的单有值；直接采购建单为 null，作废只放给人工新建的单 */
  inquiryId?: number | null
  /** 制单人：只有人工新建的采购单才写 */
  operatorName?: string
  auditName?: string
  auditTime?: string
  auditRemark?: string
  /** 采购说明：直采单建单时填写，审核页要看它才知道制单人要的是什么 */
  remark?: string
  /** 期望到货时间，直接采购单建单时可填 */
  deliveryTime?: string
  items?: PurchaseOrderItemLine[]
}

/** 采购单明细行：列表只用它数商品数，详情与审核用它摊数量与单价 */
export interface PurchaseOrderItemLine {
  id?: number
  storeId?: number
  storeName?: string
  productName?: string
  productCode?: string
  specification?: string
  unit?: string
  quantity?: number
  unitPrice?: number
  pickingStatus?: string
}

/** 顶部统计卡数据 */
export interface PurchaseOrderStatistics {
  pendingAudit?: number
  pendingPicking?: number
  picking?: number
  shipped?: number
  pendingReceive?: number
  completed?: number
  abnormal?: number
}

/**
 * 可直接采购的要货单下拉项：服务端只返回还有剩余需求的单，
 * 整单买满或已进询价流程的不会出现，驳回/作废退回占用后又会回来。
 */
export interface ManualPurchaseRequestOption {
  requestId: number
  requestNo: string
  storeName?: string
  expectedArrivalTime?: string
  /** 还有剩余需求的商品行数 */
  openItemCount?: number
}

/**
 * 直接采购候选行：一条已审核要货单里该供应商可供、且还有剩余的需求。
 * 后端按 product_supplier_binding 过滤，页面不再判绑定；
 * 单价默认取供货价，可在表单里改成实际成交价。
 */
export interface ManualPurchaseCandidate {
  aggItemId: number
  requestId: number
  requestNo: string
  storeId: number
  storeName: string
  productId: number
  productName: string
  productCode?: string
  specification?: string
  unit?: string
  totalQuantity: number
  purchasedQuantity: number
  remainingQuantity: number
  /** 编辑回显时本单在该需求行已占的数量，建单时不下发 */
  orderedQuantity?: number
  /** 编辑回显时本单该行已保存的采购单价，用于回填而不是退回供货价 */
  orderedPrice?: number | null
  supplyPrice?: number | null
  /** 0 主供 / 1 备选 */
  supplierType?: number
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

/**
 * AI 异常处理草稿：归类与处置方式只在命中登记项时有值，回复正文可改后才会随既有接口发出。
 * 本环节不落业务表，aiTaskId 只是提交时回写采纳的句柄。
 */
export interface AiAbnormalDraft {
  abnormalId: number
  orderId?: number
  orderNo?: string
  riskLevel?: string
  /** READY-拿到草稿，NONE-没有可回查的草稿，其余是错误码 */
  aiReason?: string
  aiMessage?: string
  /** 处理或代响应时原样带回做采纳回写 */
  aiTaskId?: number | null
  model?: string
  generatedTime?: string
  suggestedCategory?: string
  suggestedCategoryLabel?: string
  /** 工单当前的归类标签，面板用它说明「建议改到哪、现在是什么」 */
  currentCategoryLabel?: string
  /** 命中处理方式枚举的编码，处理弹窗按它预选；建议里点到两项以上时不猜 */
  suggestedHandleMethod?: number | null
  suggestedHandleMethodLabel?: string
  /** 【处理建议】原文 */
  advice?: string
  /** 【回复草稿】原文；模型认为信息不足时为空 */
  replyDraft?: string
}
