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
