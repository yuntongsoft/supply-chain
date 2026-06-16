import request from './request'

/**
 * 获取待收货列表（支持状态筛选）
 * @param {Object} params - 查询参数
 * @param {Number} params.pageNum - 页码
 * @param {Number} params.pageSize - 每页数量
 * @param {String} params.status - 订单状态(可选): null-待收货, '5'-已收货, 'all'-全部
 */
export function getPendingReceivingList(params) {
  return request({
    url: '/api/store/receiving/pending-list',  // ⭐ 使用正确的接口
    method: 'GET',
    params
  })
}

/**
 * ⭐ 已废弃：使用 getPendingReceivingList 替代
 * @deprecated
 */
export function getReceivingHistory(params) {
  console.warn('getReceivingHistory 已废弃，请使用 getPendingReceivingList')
  return getPendingReceivingList(params)
}

/**
 * 确认收货
 * @param {Number} id - 采购单ID
 * @param {Object} data - 收货数据
 */
export function confirmReceiving(id, data) {
  return request({
    url: `/api/store/receiving/${id}/confirm`,
    method: 'POST',
    data
  })
}

/**
 * 提交异常工单
 * @param {Number} id - 采购单ID
 * @param {Object} data - 异常数据
 */
export function reportAbnormal(id, data) {
  return request({
    url: `/api/store/receiving/${id}/report-abnormal`,
    method: 'POST',
    data
  })
}

/**
 * 获取采购单详情（包含明细）
 */
export function getPurchaseOrderDetail(id) {
  return request({
    url: `/api/admin/purchase-order/${id}`,
    method: 'GET'
  })
}
