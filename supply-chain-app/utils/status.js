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
  '8': '部分异常',
  // 采购单审核态：后端不会下发到门店端与供应商端，留全是为了漏出来时不显示成「未知」
  '9': '待审核',
  '10': '已驳回',
  '11': '已作废'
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
  '8': 'exception',
  '9': 'pending',
  '10': 'exception',
  '11': 'default'
}

// 与后端 StatusEnum.PurchaseOrderStatus.INACTIVE_VALUES 同口径：单据未生效或已终止，两端列表与筛选都不出现
export const PURCHASE_ORDER_INACTIVE_STATUS = ['9', '10', '11']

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

// 入库类型，取值与 StatusEnum.WmsInboundType 一致
export const WMS_INBOUND_TYPE = {
  '1': '采购入库',
  '2': '退货入库',
  '3': '盘盈入库',
  '4': '调拨入库',
  '5': '期初入库',
  '6': '其他入库'
}

// 入库单状态，取值与 StatusEnum.WmsInboundStatus 一致，待收货仅调拨入库单使用
export const WMS_INBOUND_STATUS = {
  '0': '待收货',
  '2': '已入库',
  '3': '已作废'
}

// 库存流水变动类型，取值与 StatusEnum.WmsChangeType 一致
export const WMS_CHANGE_TYPE = {
  '1': '采购入库',
  '2': '期初入库',
  '3': '盘盈入库',
  '4': '调拨入库',
  '5': '其他入库',
  '6': '退货入库',
  '7': '报损出库',
  '8': '盘亏出库',
  '9': '调拨出库',
  '10': '退供出库',
  '11': '领用出库',
  '12': '其他出库',
  '13': '入库作废回滚',
  '14': '出库作废回滚',
  '15': '销售出库',
  '16': '销售退货入库'
}

// 出库类型，取值与 StatusEnum.WmsOutboundType 一致
export const WMS_OUTBOUND_TYPE = {
  '0': '门店配送',
  '1': '采购退货',
  '2': '调拨出库',
  '3': '其他出库',
  '4': '报损出库',
  '5': '领用出库'
}

// 出库单状态，取值与 StatusEnum.WmsOutboundStatus 一致
export const WMS_OUTBOUND_STATUS = {
  '0': '待审核',
  '1': '已出库',
  '2': '已驳回',
  '3': '已作废'
}

/** 门店可自主发起的出库类型：配送与调拨属调拨期，退供由总部绑定采购单登记 */
export const STORE_OUTBOUND_TYPES = [
  { value: '4', label: '报损出库' },
  { value: '5', label: '领用出库' },
  { value: '3', label: '其他出库' }
]

// 盘点类型，取值与 StatusEnum.WmsStocktakeType 一致；全盘按在库商品生成明细，抽盘只登记差异商品
export const WMS_STOCKTAKE_TYPE = {
  '0': '全盘',
  '1': '抽盘'
}

// 盘点单状态，取值与 StatusEnum.WmsStocktakeStatus 一致，已生效代表差异已改账
export const WMS_STOCKTAKE_STATUS = {
  '0': '待审核',
  '1': '已生效',
  '2': '已驳回',
  '3': '已作废',
  '4': '盘点中'
}

// 调拨类型，取值与 StatusEnum.WmsTransferType 一致
export const WMS_TRANSFER_TYPE = {
  '0': '门店配送',
  '2': '调拨出库'
}

// 调拨单状态，取值与 StatusEnum.WmsTransferStatus 一致，待收货代表调入仓在途占用未解锁
export const WMS_TRANSFER_STATUS = {
  '0': '待审核',
  '1': '待收货',
  '2': '已完成',
  '3': '已驳回',
  '4': '已作废'
}

// 销售单状态，取值与后端 SaleConstants 一致
export const SALE_STATUS = {
  '0': '生效',
  '1': '已作废'
}

// 销售单据来源，取值与后端 SaleConstants 一致
export const SALE_SOURCE_TYPE = {
  manual: '总部登记',
  store: '门店登记',
  import: '外部导入'
}

export function getSaleStatusLabel(value, defaultLabel = '未知') {
  if (value === null || value === undefined || value === '') {
    return defaultLabel
  }
  return SALE_STATUS[String(value)] || defaultLabel
}

export function getSaleSourceLabel(value, defaultLabel = '未知') {
  if (value === null || value === undefined || value === '') {
    return defaultLabel
  }
  return SALE_SOURCE_TYPE[String(value)] || defaultLabel
}

export function getWmsInboundTypeLabel(value, defaultLabel = '未知') {
  if (value === null || value === undefined || value === '') {
    return defaultLabel
  }
  return WMS_INBOUND_TYPE[String(value)] || defaultLabel
}

export function getWmsInboundStatusLabel(value, defaultLabel = '未知') {
  if (value === null || value === undefined || value === '') {
    return defaultLabel
  }
  return WMS_INBOUND_STATUS[String(value)] || defaultLabel
}

export function getWmsChangeTypeLabel(value, defaultLabel = '未知') {
  if (value === null || value === undefined || value === '') {
    return defaultLabel
  }
  return WMS_CHANGE_TYPE[String(value)] || defaultLabel
}

/** 1-6、14、16 为入库方向（数量为正），其余为出库方向 */
export function isWmsInboundChange(value) {
  const code = Number(value)
  return (code >= 1 && code <= 6) || code === 14 || code === 16
}

export function getWmsOutboundTypeLabel(value, defaultLabel = '未知') {
  if (value === null || value === undefined || value === '') {
    return defaultLabel
  }
  return WMS_OUTBOUND_TYPE[String(value)] || defaultLabel
}

export function getWmsOutboundStatusLabel(value, defaultLabel = '未知') {
  if (value === null || value === undefined || value === '') {
    return defaultLabel
  }
  return WMS_OUTBOUND_STATUS[String(value)] || defaultLabel
}

export function getWmsTransferTypeLabel(value, defaultLabel = '未知') {
  if (value === null || value === undefined || value === '') {
    return defaultLabel
  }
  return WMS_TRANSFER_TYPE[String(value)] || defaultLabel
}

export function getWmsTransferStatusLabel(value, defaultLabel = '未知') {
  if (value === null || value === undefined || value === '') {
    return defaultLabel
  }
  return WMS_TRANSFER_STATUS[String(value)] || defaultLabel
}

export function getWmsStocktakeTypeLabel(value, defaultLabel = '未知') {
  if (value === null || value === undefined || value === '') {
    return defaultLabel
  }
  return WMS_STOCKTAKE_TYPE[String(value)] || defaultLabel
}

export function getWmsStocktakeStatusLabel(value, defaultLabel = '未知') {
  if (value === null || value === undefined || value === '') {
    return defaultLabel
  }
  return WMS_STOCKTAKE_STATUS[String(value)] || defaultLabel
}
