/**
 * 小程序端状态字典工具类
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

// 紧急程度
export const URGENT_LEVEL = {
  'LOW': '低',
  'NORMAL': '普通',
  'HIGH': '高',
  'URGENT': '紧急'
}

/**
 * 获取状态标签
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
 * 获取紧急程度标签
 */
export function getUrgentLevelLabel(value) {
  return getStatusLabel(URGENT_LEVEL, value)
}
