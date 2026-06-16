import request, { BASE_URL } from './request'

export function supplierLogin(data) {
  return request({
    url: '/api/supplier/auth/login',
    method: 'POST',
    data
  })
}

export function supplierLogout() {
  return request({
    url: '/api/supplier/auth/logout',
    method: 'POST'
  })
}

export function getSupplierInfo() {
  return request({
    url: '/api/supplier/auth/info',
    method: 'GET'
  })
}

export function getSupplierStats() {
  return request({
    url: '/api/supplier/stats',
    method: 'GET'
  })
}

export function getNotificationList(params) {
  return request({
    url: '/api/supplier/notification/list',
    method: 'GET',
    params
  })
}

export function markNotificationRead(id) {
  return request({
    url: `/api/supplier/notification/${id}/read`,
    method: 'POST'
  })
}

export function markAllNotificationRead() {
  return request({
    url: '/api/supplier/notification/read-all',
    method: 'POST'
  })
}

export function getSupplierInquiryList(params) {
  return request({
    url: '/api/supplier/inquiry/list',
    method: 'GET',
    params
  })
}

// 获取询价统计
export function getSupplierInquiryStats() {
  return request({
    url: '/api/supplier/inquiry/stats',
    method: 'GET'
  })
}

export function getSupplierInquiryDetail(id) {
  return request({
    url: `/api/supplier/inquiry/${id}`,
    method: 'GET'
  })
}

export function submitQuote(data) {
  return request({
    url: '/api/supplier/quote/submit',
    method: 'POST',
    data
  })
}

// 上传报价素材
export function uploadQuoteMaterial(filePath) {
  return new Promise((resolve, reject) => {
    uni.uploadFile({
      url: BASE_URL + '/api/supplier/quote/material/upload',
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

// 获取文件预览地址
export function getFilePreviewUrl(id) {
  return request({
    url: '/api/supplier/quote/material/getFilePreviewUrl',
    method: 'GET',
    params: { id }
  })
}

export function getSupplierQuoteList(params) {
  return request({
    url: '/api/supplier/quote/list',
    method: 'GET',
    params
  })
}

export function getSupplierFulfillmentList(params) {
  return request({
    url: '/api/supplier/fulfillment/list',
    method: 'GET',
    params
  })
}

export function getSupplierFulfillmentDetail(id) {
  return request({
    url: `/api/supplier/fulfillment/${id}`,
    method: 'GET'
  })
}

export function submitPicking(id, data) {
  return request({
    url: `/api/supplier/fulfillment/${id}/picking`,
    method: 'POST',
    data
  })
}

export function submitFulfillmentShip(id, data) {
  return request({
    url: `/api/supplier/fulfillment/${id}/ship`,
    method: 'POST',
    data
  })
}

export function changeSupplierPassword(data) {
  return request({
    url: '/api/supplier/auth/change-password',
    method: 'POST',
    data
  })
}

export function getNotificationPreference() {
  return request({
    url: '/api/supplier/notification/preference',
    method: 'GET'
  })
}

export function updateNotificationPreference(data) {
  return request({
    url: '/api/supplier/notification/preference',
    method: 'POST',
    data
  })
}

export function getUnreadCount() {
  return request({
    url: '/api/supplier/notification/unread-count',
    method: 'GET'
  })
}

// ==================== 异常管理接口 ====================

// 获取供应商异常列表
export function getSupplierAbnormalList(params) {
  return request({
    url: '/api/supplier/purchase-order-abnormal/my-list',
    method: 'GET',
    params
  })
}

// 获取供应商异常统计数据（按状态分组）
export function getSupplierAbnormalStats() {
  return request({
    url: '/api/supplier/purchase-order-abnormal/stats',
    method: 'GET'
  })
}

// 获取某个采购单的异常列表
export function getAbnormalListByOrderId(orderId) {
  return request({
    url: `/api/supplier/purchase-order-abnormal/order/${orderId}`,
    method: 'GET'
  })
}

// 获取异常详情
export function getAbnormalDetail(id) {
  return request({
    url: `/api/supplier/purchase-order-abnormal/${id}`,
    method: 'GET'
  })
}

// 供应商响应异常
export function supplierRespondAbnormal(id, data) {
  return request({
    url: `/api/supplier/purchase-order-abnormal/respond/${id}`,
    method: 'POST',
    data
  })
}
