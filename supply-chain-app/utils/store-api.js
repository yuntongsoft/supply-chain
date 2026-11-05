import request, { getBaseUrl, resolveFilePreviewUrl } from './request'

export function storeLogin(data) {
  return request({
    url: '/api/store/auth/login',
    method: 'POST',
    data
  })
}

export function storeLogout() {
  return request({
    url: '/api/store/auth/logout',
    method: 'POST'
  })
}

export function getPurchaseRequestList(params) {
  return request({
    url: '/api/store/purchase-request/list',
    method: 'GET',
    params
  })
}

export function getPurchaseRequestDetail(id) {
  return request({
    url: `/api/store/purchase-request/${id}`,
    method: 'GET'
  })
}

export function createPurchaseRequest(data) {
  return request({
    url: '/api/store/purchase-request/create',
    method: 'POST',
    data
  })
}

/**
 * 撤回待审核要货单
 */
export function withdrawPurchaseRequest(id) {
  return request({
    url: `/api/store/purchase-request/${id}/withdraw`,
    method: 'POST'
  })
}

export function updatePurchaseRequest(id, data) {
  return request({
    url: `/api/store/purchase-request/${id}/update`,
    method: 'PUT',
    data
  })
}

export function submitPurchaseRequest(id) {
  return request({
    url: `/api/store/purchase-request/${id}/submit`,
    method: 'POST'
  })
}

export function getProductList(params) {
  return request({
    url: '/api/store/purchase-request/product-list',
    method: 'GET',
    params
  })
}

export function getProductCategories() {
  return request({
    url: '/api/store/purchase-request/category-list',
    method: 'GET'
  })
}

export function getStoreInfo() {
  return request({
    url: '/api/store/purchase-request/info',
    method: 'GET'
  })
}

export function getPurchaseRequestItems(requestId) {
  return request({
    url: `/api/store/purchase-request/${requestId}/items`,
    method: 'GET'
  })
}

// 消息通知相关API
export function getNotificationList(params) {
  return request({
    url: '/api/store/notification/list',
    method: 'GET',
    params
  })
}

export function markNotificationRead(id) {
  return request({
    url: `/api/store/notification/${id}/read`,
    method: 'POST'
  })
}

export function markAllNotificationRead() {
  return request({
    url: '/api/store/notification/read-all',
    method: 'POST'
  })
}

/**
 * 修改密码
 */
export function changePassword(data) {
  return request({
    url: '/api/store/auth/change-password',
    method: 'POST',
    data
  })
}

/**
 * 门店采购单列表
 */
export function getPurchaseOrderList(params) {
  return request({
    url: '/api/store/purchase-order/list',
    method: 'GET',
    params
  })
}
/**
 * 获取统计数据
 */
export function  getPurchaseOrderStatistics(){
	return request({
	  url: '/api/store/purchase-order/statistics',
	  method: 'GET'
	})
}
/**
 * 门店采购单详情
 */
export function getPurchaseOrderDetail(id) {
  return request({
    url: `/api/store/purchase-order/${id}`,
    method: 'GET'
  })
}

/**
 * 获取通知偏好
 */
export function getNotificationPreference() {
  return request({
    url: '/api/store/notification/preference',
    method: 'GET'
  })
}

/**
 * 更新通知偏好
 */
export function updateNotificationPreference(data) {
  return request({
    url: '/api/store/notification/preference',
    method: 'POST',
    data
  })
}

/**
 * 未读消息数
 */
export function getUnreadCount() {
  return request({
    url: '/api/store/notification/unread-count',
    method: 'GET'
  })
}

// ==================== 异常管理接口 ====================

// 门店提交异常
export function submitAbnormal(orderId, data) {
  return request({
    url: `/api/store/purchase-order-abnormal/submit/${orderId}`,
    method: 'POST',
    data
  })
}

// 获取门店异常列表
export function getStoreAbnormalList(params) {
  return request({
    url: '/api/store/purchase-order-abnormal/my-list',
    method: 'GET',
    params
  })
}

// 获取门店异常统计数据（按状态分组）
export function getStoreAbnormalStats() {
  return request({
    url: '/api/store/purchase-order-abnormal/stats',
    method: 'GET'
  })
}

// 获取异常详情
export function getAbnormalDetail(id) {
  return request({
    url: `/api/store/purchase-order-abnormal/${id}`,
    method: 'GET'
  })
}

// ==================== 文件上传接口 ====================

/**
 * 上传异常证据图片
 * @param {string} filePath - 本地文件路径
 * @returns {Promise} 返回上传结果 { fileId, url }
 */
export function uploadAbnormalImage(filePath) {
  return new Promise((resolve, reject) => {
    uni.uploadFile({
      url: getBaseUrl() + '/api/store/purchase-order-abnormal/material/upload',
      filePath: filePath,
      name: 'file',
      // 超时兜底：上传证据图片时避免永久挂起
      timeout: 30000,
      header: {
        'Authorization': 'Bearer ' + uni.getStorageSync('token')
      },
      success: (res) => {
        let data
        try {
          data = JSON.parse(res.data)
        } catch (e) {
          // 网关/代理异常时可能返回 HTML，解析失败必须 reject，否则页面一直卡在「上传中」
          reject(new Error('上传响应异常，请重试'))
          return
        }
        if (data.code === 200) {
          resolve(data.data)
        } else {
          reject(new Error(data.msg || '上传失败'))
        }
      },
      fail: (err) => {
        reject(err)
      }
    })
  })
}

/**
 * 获取文件预览地址
 * @param {number} id - 文件ID
 * @returns {Promise} 返回预览地址URL
 *
 * 地址已归一化到当前 App 所连服务器：后端拼的是对外访问地址（PC 入口），
 * 原样使用在手机上会打不开，见 request.js 的 resolveFilePreviewUrl。
 */
export function getFilePreviewUrl(id) {
  return request({
    url: '/api/store/purchase-order-abnormal/material/getFilePreviewUrl',
    method: 'GET',
    params: { id }
  }).then(res => {
    if (res && res.data) {
      res.data = resolveFilePreviewUrl(res.data)
    }
    return res
  })
}

// ==================== WMS 仓储管理接口 ====================

/**
 * 门店库存列表
 */
export function getStoreInventoryList(params) {
  return request({
    url: '/api/store/wms/inventory/list',
    method: 'GET',
    params
  })
}

/**
 * 门店库存汇总统计
 */
export function getStoreInventorySummary() {
  return request({
    url: '/api/store/wms/inventory/summary',
    method: 'GET'
  })
}

/**
 * 门店入库单列表（待收货/历史）
 */
export function getStoreInboundList(params) {
  return request({
    url: '/api/store/wms/inbound/list',
    method: 'GET',
    params
  })
}

/**
 * 入库单详情
 */
export function getStoreInboundDetail(id) {
  return request({
    url: `/api/store/wms/inbound/${id}`,
    method: 'GET'
  })
}

/**
 * 门店确认收货（入库单审核上架）
 */
export function confirmStoreReceipt(id, data) {
  return request({
    url: `/api/store/wms/inbound/${id}/confirm-receipt`,
    method: 'POST',
    data: data || {}
  })
}

/**
 * 入库单明细
 */
export function getStoreInboundItems(id) {
  return request({
    url: `/api/store/wms/inbound/${id}/items`,
    method: 'GET'
  })
}

/**
 * 审核通过
 */
export function auditStoreInbound(id) {
  return request({
    url: `/api/store/wms/inbound/${id}/audit`,
    method: 'POST'
  })
}

/**
 * 上架完成（带库位分配）
 */
export function putOnShelfStoreInbound(id, data) {
  return request({
    url: `/api/store/wms/inbound/${id}/put-on-shelf`,
    method: 'POST',
    data: data || {}
  })
}

/**
 * 门店仓库库位列表
 */
export function getStoreLocationList(locationType) {
  const params = {}
  if (locationType !== undefined && locationType !== null) {
    params.locationType = locationType
  }
  return request({
    url: '/api/store/wms/location/list',
    method: 'GET',
    params
  })
}

/**
 * 门店盘点列表
 */
export function getStoreInventoryCheckList(params) {
  return request({
    url: '/api/store/wms/inventory-check/list',
    method: 'GET',
    params
  })
}

/**
 * 盘点单详情
 */
export function getStoreInventoryCheckDetail(id) {
  return request({
    url: `/api/store/wms/inventory-check/${id}`,
    method: 'GET'
  })
}

/**
 * 创建盘点（全盘）
 */
export function createStoreInventoryCheck(data) {
  return request({
    url: '/api/store/wms/inventory-check/create',
    method: 'POST',
    data
  })
}

export function addStoreInventoryCheckItem(id, productId, locationId, batchNo) {
  return request({
    url: `/api/store/wms/inventory-check/${id}/add-item`,
    method: 'POST',
    data: { productId, locationId, batchNo }
  })
}

/**
 * 提交盘点项（录入实盘数量）
 */
export function submitStoreInventoryCheckItem(itemId, data) {
  return request({
    url: `/api/store/wms/inventory-check/item/${itemId}/submit`,
    method: 'POST',
    data
  })
}

/**
 * 完成盘点
 */
export function completeStoreInventoryCheck(id) {
  return request({
    url: `/api/store/wms/inventory-check/${id}/complete`,
    method: 'POST'
  })
}

/**
 * 审核盘点（调整库存）
 */
export function auditStoreInventoryCheck(id) {
  return request({
    url: `/api/store/wms/inventory-check/${id}/audit`,
    method: 'POST'
  })
}

/**
 * 取消盘点
 */
export function cancelStoreInventoryCheck(id) {
  return request({
    url: `/api/store/wms/inventory-check/${id}/cancel`,
    method: 'POST'
  })
}

// ==================== 分拣作业接口 ====================

/**
 * 拣货任务列表
 */
export function getPickTaskList(params) {
  return request({
    url: '/api/store/wms/picking/tasks',
    method: 'GET',
    params
  })
}

/**
 * 拣货任务详情
 */
export function getPickTaskDetail(id) {
  return request({
    url: `/api/store/wms/picking/tasks/${id}`,
    method: 'GET'
  })
}

/**
 * 我的拣货任务
 */
export function getMyPickTasks(params) {
  return request({
    url: '/api/store/wms/picking/my-tasks',
    method: 'GET',
    params
  })
}

/**
 * 领取拣货任务
 */
export function claimPickTask(id) {
  return request({
    url: `/api/store/wms/picking/tasks/${id}/claim`,
    method: 'POST'
  })
}

/**
 * 完成单项拣货
 */
export function pickTaskItem(itemId, data) {
  return request({
    url: `/api/store/wms/picking/item/${itemId}/pick`,
    method: 'POST',
    data
  })
}

/**
 * 完成拣货任务
 */
export function completePickTask(id) {
  return request({
    url: `/api/store/wms/picking/tasks/${id}/complete`,
    method: 'POST'
  })
}

/**
 * 出库单列表
 */
export function getOutboundList(params) {
  return request({
    url: '/api/store/wms/picking/outbound/list',
    method: 'GET',
    params
  })
}

/**
 * 出库单详情
 */
export function getOutboundDetail(id) {
  return request({
    url: `/api/store/wms/picking/outbound/${id}`,
    method: 'GET'
  })
}

/**
 * 门店库存流水
 */
export function getStoreInventoryLogList(params) {
  return request({
    url: '/api/store/wms/inventory/log/list',
    method: 'GET',
    params
  })
}

// ==================== 商城订单管理接口 ====================

/**
 * 商城订单列表（按当前门店过滤）
 */
export function getStoreMallOrderList(params) {
  return request({
    url: '/api/store/mall-order/list',
    method: 'GET',
    params
  })
}

/**
 * 商城订单详情
 */
export function getStoreMallOrderDetail(id) {
  return request({
    url: `/api/store/mall-order/${id}`,
    method: 'GET'
  })
}

/**
 * 更新商城订单状态
 */
export function updateStoreMallOrderStatus(id, status) {
  return request({
    url: `/api/store/mall-order/${id}/status`,
    method: 'PUT',
    data: { status }
  })
}