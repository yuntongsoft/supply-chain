/**
 * 状态标签工具类
 * 标签文案统一走字典（useDict），这里只维护状态码到 Element Plus 标签色的映射，
 * 取值与后端 com.supplychain.common.enums.StatusEnum 保持一致
 */

export type StatusTagType = 'success' | 'warning' | 'info' | 'danger' | 'primary'

// 采购单履约状态标签色，列表、详情、预编辑、异常弹窗共用
// 9-11 是直接采购单的审核态：待审核还没进履约，已驳回/已作废已终止，不参与配送进度
export const PURCHASE_ORDER_STATUS_TAGS: Record<string, StatusTagType> = {
  '0': 'primary',
  '1': 'warning',
  '2': 'info',
  '3': 'info',
  '4': 'warning',
  '5': 'success',
  '6': 'danger',
  '7': 'warning',
  '8': 'danger',
  '9': 'warning',
  '10': 'danger',
  '11': 'info'
}

// 要货单审核状态标签色
export const PURCHASE_REQUEST_STATUS_TAGS: Record<string, StatusTagType> = {
  '0': 'warning',
  '1': 'success',
  '2': 'danger',
  '3': 'info'
}

// 询价状态标签色
export const INQUIRY_STATUS_TAGS: Record<string, StatusTagType> = {
  '0': 'warning',
  '1': 'primary',
  '2': 'success',
  '3': 'success',
  '4': 'info',
  '5': 'info'
}

// 异常处理状态标签色，与异常列表、异常详情弹窗共用
export const ABNORMAL_STATUS_TAGS: Record<string, StatusTagType> = {
  '0': 'warning',
  '1': 'info',
  '2': 'success',
  '3': 'success',
  '4': 'danger'
}

// 异常类型标签色，与字典 abnormal_type 同步维护
export const ABNORMAL_TYPE_TAGS: Record<string, StatusTagType> = {
  'QUALITY_ISSUE': 'danger',
  'QUANTITY_SHORTAGE': 'warning',
  'WRONG_PRODUCT': 'warning',
  'DELAY_DELIVERY': 'info',
  'OVERDUE_PICKING': 'danger',
  'OVERDUE_SHIPPING': 'danger',
  'PRICE_DISPUTE': 'warning',
  'OTHER': 'info'
}

// 紧急程度标签色
export const URGENCY_TAGS: Record<string, StatusTagType> = {
  LOW: 'info',
  NORMAL: 'success',
  HIGH: 'warning',
  URGENT: 'danger'
}

// 入库单状态标签色（StatusEnum.WmsInboundStatus），待收货为调拨在途
export const WMS_INBOUND_STATUS_TAGS: Record<string, StatusTagType> = {
  '0': 'warning',
  '2': 'success',
  '3': 'info'
}

// 出库单状态标签色（StatusEnum.WmsOutboundStatus）
export const WMS_OUTBOUND_STATUS_TAGS: Record<string, StatusTagType> = {
  '0': 'warning',
  '1': 'success',
  '2': 'danger',
  '3': 'info'
}

// 盘点单状态标签色（StatusEnum.WmsStocktakeStatus），已生效代表差异已改账
export const WMS_STOCKTAKE_STATUS_TAGS: Record<string, StatusTagType> = {
  '0': 'warning',
  '1': 'success',
  '2': 'danger',
  '3': 'info',
  '4': 'primary'
}

// 调拨单状态标签色（StatusEnum.WmsTransferStatus），待收货代表在途占用中
export const WMS_TRANSFER_STATUS_TAGS: Record<string, StatusTagType> = {
  '0': 'warning',
  '1': 'primary',
  '2': 'success',
  '3': 'danger',
  '4': 'info'
}

// 库存流水变动类型标签色（StatusEnum.WmsChangeType），1-6 为入库方向
export const WMS_CHANGE_TYPE_TAGS: Record<string, StatusTagType> = {
  '1': 'success',
  '2': 'success',
  '3': 'success',
  '4': 'primary',
  '5': 'info',
  '6': 'warning',
  '7': 'danger',
  '8': 'danger',
  '9': 'warning',
  '10': 'warning',
  '11': 'warning',
  '12': 'info',
  '13': 'danger',
  '14': 'danger'
}

// 补货建议状态标签色（replenishment_suggestion.status），数据不足与已忽略同用中性档
export const REPLENISHMENT_STATUS_TAGS: Record<string, StatusTagType> = {
  '0': 'info',
  '1': 'warning',
  '2': 'success',
  '3': 'info'
}

// AI 调用状态标签色（ai_task_log.status，码值见 common/ai/AiTaskLedger），失败档含拦截与降级
export const AI_TASK_STATUS_TAGS: Record<string, StatusTagType> = {
  '0': 'warning',
  '1': 'primary',
  '2': 'success',
  '3': 'info',
  '4': 'danger'
}

// AI 发起端标签色，与操作日志页的 admin/store/supplier 三档保持一致
export const AI_END_TAGS: Record<string, StatusTagType> = {
  admin: 'primary',
  store: 'success',
  supplier: 'warning'
}

// AI 数据分级标签色：S2 商业敏感要一眼看出，它是上送前拦截的判据
export const AI_NEED_LEVEL_TAGS: Record<string, StatusTagType> = {
  '1': 'info',
  '2': 'warning'
}

// 往来台账分录类型标签色：形成应付为橙、冲减与结清为绿、开票为蓝，
// 承诺与作废回滚都是中性档，方向靠金额符号解释
export const LEDGER_ENTRY_TYPE_TAGS: Record<string, StatusTagType> = {
  '1': 'info',
  '2': 'warning',
  '3': 'success',
  '4': 'success',
  '5': 'primary',
  '6': 'success',
  '7': 'info',
  '8': 'info',
  '9': 'info',
  '10': 'info'
}

// 结算单类型标签色（StatusEnum.FinanceBillType）
export const FINANCE_BILL_TYPE_TAGS: Record<string, StatusTagType> = {
  '1': 'primary',
  '2': 'success'
}

// 结算单状态标签色（StatusEnum.FinanceBillStatus），只有已确认进往来台账
export const FINANCE_BILL_STATUS_TAGS: Record<string, StatusTagType> = {
  '0': 'warning',
  '1': 'success',
  '2': 'danger',
  '3': 'info'
}

/**
 * 按标签色映射取 Element Plus 标签类型，未知状态回落 fallback
 */
export function getStatusTagType(
  tagMap: Record<string, StatusTagType>,
  value?: string | number | null,
  fallback: StatusTagType = 'info'
): StatusTagType {
  if (value === null || value === undefined) return fallback
  return tagMap[String(value)] || fallback
}

interface StatusInfo {
  label: string
  bg: string
  color: string
}

/**
 * 通用状态信息映射（用于 StatusTag 组件）
 */
const STATUS_INFO_MAP: Record<string, StatusInfo> = {
  enabled: { label: '启用', bg: '#e7f8f1', color: '#12b76a' },
  disabled: { label: '禁用', bg: '#feedec', color: '#f04438' },
  normal: { label: '正常', bg: '#e7f8f1', color: '#12b76a' },
  pending: { label: '待处理', bg: '#fef4e6', color: '#f79009' },
  processing: { label: '处理中', bg: '#e8f2fd', color: '#006be6' },
  completed: { label: '已完成', bg: '#e7f8f1', color: '#12b76a' },
  rejected: { label: '已驳回', bg: '#feedec', color: '#f04438' },
  approved: { label: '已通过', bg: '#e7f8f1', color: '#12b76a' },
  default: { label: '未知', bg: '#f4f5f7', color: '#8a94a6' }
}

/**
 * 获取状态信息（包含标签、背景色、文字颜色）
 * @param status - 状态值
 * @returns 状态信息对象 { label, bg, color }
 */
export function getStatusInfo(status: string) {
  if (!status) {
    return STATUS_INFO_MAP.default
  }
  return STATUS_INFO_MAP[status] || STATUS_INFO_MAP.default
}
