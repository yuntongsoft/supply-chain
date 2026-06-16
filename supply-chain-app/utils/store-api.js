import request, { BASE_URL } from './request'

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
      url: BASE_URL + '/api/store/purchase-order-abnormal/material/upload',
      filePath: filePath,
      name: 'file',
      header: {
        'Authorization': 'Bearer ' + uni.getStorageSync('token')
      },
      success: (res) => {
        const data = JSON.parse(res.data)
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
 */
export function getFilePreviewUrl(id) {
  return request({
    url: '/api/store/purchase-order-abnormal/material/getFilePreviewUrl',
    method: 'GET',
    params: { id }
  })
}