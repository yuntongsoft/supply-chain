/**
 * 要货审核模块的类型定义。
 * 与后端 /purchase-request 接口返回结构保持一致，页面与弹窗组件共用，避免 any 扩散。
 */

/** 要货单商品明细行 */
export interface RequestItemDetail {
  id: number
  productName: string
  productCode: string
  specification: string
  unit: string
  quantity: number
  purchaseStatus?: string
}

/** 要货申请单（列表行与详情共用同一结构，详情多带 items） */
export interface PurchaseRequest {
  id: number
  requestNo: string
  storeId: number
  storeName: string
  expectedArrivalTime: string
  urgentLevel: string
  remark: string
  status: string
  /** 门店提交时刻；回填前的旧行为空 */
  submitTime?: string
  createTime: string
  items: RequestItemDetail[]
}

/** 审核日志 */
export interface ReviewLog {
  id: number
  requestId: number
  reviewerId: number
  reviewerName: string
  /** 后端历史数据用 0/1 表示结果，部分环境返回字符串，统一按宽松类型处理 */
  reviewResult: number | string
  rejectReason?: string
  remark?: string
  createTime: string
}

/** 智能需求汇总的商品行（按商品聚合多家门店的需求） */
export interface AggregateProduct {
  productId: number
  productName: string
  specification: string
  unit: string
  /** 提出需求的门店数 */
  storeCount: number
  /** 各门店需求合计 */
  totalQuantity: number
  /** 已被直接采购占用的数量（含待审核单据） */
  purchasedQuantity?: number
  /** 剩余需求 = 总数量 − 已直采，询价按这个量发起 */
  remainingQuantity?: number
  /** 0 待询价 / 1 已询价 / 2 已采购 */
  inquiryStatus: number
}

/** IPage 分页结构 */
export interface PageResult<T> {
  records: T[]
  total: number
}
