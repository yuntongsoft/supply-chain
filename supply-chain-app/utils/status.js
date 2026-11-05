/**
 * 小程序端状态字典，取值与后端 com.supplychain.common.enums.StatusEnum 保持一致
 */

// 采购单履约状态
export const PURCHASE_ORDER_STATUS = {
  '0': '待配送',
  '1': '待配货',
  '2': '配货完成',
  '3': '已发货',
  '4': '门店待收货',
  '5': '已完结',
  '6': '履约异常',
  '7': '部分收货',
  '8': '部分异常'
}

// 履约状态 → 标签色 token，页面按 token 拼自己的样式类
const PURCHASE_ORDER_STATUS_CLASS = {
  '0': 'pending',
  '1': 'pending',
  '2': 'shipping',
  '3': 'transit',
  '4': 'transit',
  '5': 'completed',
  '6': 'exception',
  '7': 'transit',
  '8': 'exception'
}

export function getPurchaseOrderStatusLabel(value, defaultLabel = '未知') {
  if (value === null || value === undefined || value === '') {
    return defaultLabel
  }
  return PURCHASE_ORDER_STATUS[String(value)] || defaultLabel
}

export function getPurchaseOrderStatusClass(value) {
  return PURCHASE_ORDER_STATUS_CLASS[String(value)] || 'default'
}

// 供应商履约列表筛选：标签 → 后端状态值
export const SUPPLIER_FULFILLMENT_FILTERS = [
  // 待配货 = 待配送(0) + 待配货(1)：采购单创建后的初始状态是 0，系统不会单独写入 1
  { label: '待配货', status: '0,1' },
  { label: '待发货', status: '2' },
  { label: '已发货', status: '3' },
  { label: '已完结', status: '5' }
]

// 门店收货列表筛选：标签 → 后端状态值
export const STORE_RECEIPT_FILTERS = [
  { label: '待收货', status: '4' },
  { label: '已收货', status: '5' }
]
