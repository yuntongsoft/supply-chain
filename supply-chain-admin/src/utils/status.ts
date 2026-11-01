/**
 * 状态字典工具类
 * 用于将后端返回的状态值转换为可读的标签
 */

// 要货单状态（8个完整状态）
export const PURCHASE_REQUEST_STATUS = {
  '0': '待审核',
  '1': '审核通过',
  '2': '审核驳回',
  '3': '已询价',
  '4': '已采购',
  '5': '门店待收货',
  '6': '已完结',
  '7': '履约异常'
}

// 询价单状态
export const INQUIRY_STATUS = {
  '0': '待报价',
  '1': '已报价',
  '2': '评标中',
  '3': '已完成',
  '4': '已关闭'
}

// 报价状态
export const QUOTE_STATUS = {
  '0': '待报价',
  '1': '平台比价中',
  '2': '已中标',
  '3': '未中标'
}

// 采购单状态（7个完整状态）
export const PURCHASE_ORDER_STATUS = {
  '0': '待配送',
  '1': '待配货',
  '2': '配货完成',
  '3': '已发货',
  '4': '门店待收货',
  '5': '已完结',
  '6': '履约异常'
}

// 供应商状态
export const SUPPLIER_STATUS = {
  0: '启用',
  1: '禁用'
}

// 审核状态
export const AUDIT_STATUS = {
  0: '待审核',
  1: '已通过',
  2: '已驳回'
}

// 门店账号状态
export const STORE_ACCOUNT_STATUS = {
  0: '正常',
  1: '禁用'
}

// 紧急程度
export const URGENT_LEVEL = {
  'LOW': '低',
  'NORMAL': '普通',
  'HIGH': '高',
  'URGENT': '紧急'
}

/**
 * 获取状态标签
 * @param statusMap - 状态映射对象
 * @param value - 状态值
 * @param defaultLabel - 默认标签
 * @returns 状态标签
 */
export function getStatusLabel(statusMap, value, defaultLabel = '未知') {
  if (value === null || value === undefined) {
    return defaultLabel
  }
  return statusMap[value] || defaultLabel
}

/**
 * 获取要货单状态标签
 */
export function getPurchaseRequestStatusLabel(value) {
  return getStatusLabel(PURCHASE_REQUEST_STATUS, value)
}

/**
 * 获取询价单状态标签
 */
export function getInquiryStatusLabel(value) {
  return getStatusLabel(INQUIRY_STATUS, value)
}

/**
 * 获取报价状态标签
 */
export function getQuoteStatusLabel(value) {
  return getStatusLabel(QUOTE_STATUS, value)
}

/**
 * 获取采购单状态标签
 */
export function getPurchaseOrderStatusLabel(value) {
  return getStatusLabel(PURCHASE_ORDER_STATUS, value)
}

/**
 * 获取供应商状态标签
 */
export function getSupplierStatusLabel(value) {
  return getStatusLabel(SUPPLIER_STATUS, value)
}

/**
 * 获取审核状态标签
 */
export function getAuditStatusLabel(value) {
  return getStatusLabel(AUDIT_STATUS, value)
}

/**
 * 获取门店账号状态标签
 */
export function getStoreAccountStatusLabel(value) {
  return getStatusLabel(STORE_ACCOUNT_STATUS, value)
}

/**
 * 获取紧急程度标签
 */
export function getUrgentLevelLabel(value) {
  return getStatusLabel(URGENT_LEVEL, value)
}

/**
 * 通用状态信息映射（用于 StatusTag 组件）
 */
const STATUS_INFO_MAP = {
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
