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
 * 本门店最近一次测算的补货建议，供新建要货单时「按建议填充」
 */
export function getReplenishmentSuggestions() {
  return request({
    url: '/api/store/purchase-request/suggestion-list',
    method: 'GET'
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

/**
 * 门店看完驳回原因后确认提醒：首页「要货被驳回」待办不再统计该单
 */
export function ackPurchaseRequestReject(id) {
  return request({
    url: `/api/store/purchase-request/${id}/reject-ack`,
    method: 'POST'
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

// 异常管理接口

// 门店提交异常
export function submitAbnormal(orderId, data) {
  return request({
    url: `/api/store/purchase-order-abnormal/submit/${orderId}`,
    method: 'POST',
    data
  })
}

export function getStoreAbnormalList(params) {
  return request({
    url: '/api/store/purchase-order-abnormal/my-list',
    method: 'GET',
    params
  })
}

export function getStoreAbnormalStats() {
  return request({
    url: '/api/store/purchase-order-abnormal/stats',
    method: 'GET'
  })
}

export function getAbnormalDetail(id) {
  return request({
    url: `/api/store/purchase-order-abnormal/${id}`,
    method: 'GET'
  })
}

// 文件上传接口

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

// WMS 仓储管理接口：入库由收货确认自动生成，门店端只查询；出库申请由门店发起、总部审核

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
 * 门店入库单列表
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
 * 门店库存流水
 */
export function getStoreInventoryLogList(params) {
  return request({
    url: '/api/store/wms/inventory/log/list',
    method: 'GET',
    params
  })
}

// 出库申请接口：门店只发起与撤回，扣库存由总部审核触发

/**
 * 本店出库单列表
 */
export function getStoreOutboundList(params) {
  return request({
    url: '/api/store/wms/outbound/list',
    method: 'GET',
    params
  })
}

/**
 * 出库单详情
 */
export function getStoreOutboundDetail(id) {
  return request({
    url: `/api/store/wms/outbound/${id}`,
    method: 'GET'
  })
}

/**
 * 发起出库申请
 */
export function createStoreOutbound(data) {
  return request({
    url: '/api/store/wms/outbound/create',
    method: 'POST',
    data
  })
}

/**
 * 撤回待审核的出库申请
 */
export function withdrawStoreOutbound(id) {
  return request({
    url: `/api/store/wms/outbound/${id}/withdraw`,
    method: 'POST'
  })
}

/**
 * 上传出库凭证图片
 * @param {string} filePath - 本地文件路径
 * @returns {Promise} 返回上传结果，含文件 ID
 */
export function uploadOutboundImage(filePath) {
  return new Promise((resolve, reject) => {
    uni.uploadFile({
      url: getBaseUrl() + '/api/store/wms/outbound/material/upload',
      filePath: filePath,
      name: 'file',
      // 超时兜底：上传凭证图片时避免永久挂起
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
 * 获取出库凭证预览地址
 * @param {number} orderId - 出库单ID
 * @param {number} id - 文件ID
 * @returns {Promise} 返回预览地址URL
 */
export function getOutboundPreviewUrl(orderId, id) {
  return request({
    url: '/api/store/wms/outbound/material/getFilePreviewUrl',
    method: 'GET',
    params: { orderId, id }
  }).then(res => {
    if (res && res.data) {
      res.data = resolveFilePreviewUrl(res.data)
    }
    return res
  })
}

// 盘点接口：门店录入本店实盘数量，差异改账由总部审核触发

/**
 * 本店盘点单列表
 */
export function getStoreStocktakeList(params) {
  return request({
    url: '/api/store/wms/stocktake/list',
    method: 'GET',
    params
  })
}

/**
 * 盘点单详情
 */
export function getStoreStocktakeDetail(id) {
  return request({
    url: `/api/store/wms/stocktake/${id}`,
    method: 'GET'
  })
}

/**
 * 发起盘点（登记实盘数量）
 */
export function createStoreStocktake(data) {
  return request({
    url: '/api/store/wms/stocktake/create',
    method: 'POST',
    data
  })
}

/**
 * 保存全盘实盘数量（可分批续录）
 */
export function saveStoreStocktake(id, data) {
  return request({
    url: `/api/store/wms/stocktake/${id}/save`,
    method: 'POST',
    data
  })
}

/**
 * 提交全盘结果等待总部审核；有未盘项时需带 confirmMissed
 */
export function submitStoreStocktake(id, data) {
  return request({
    url: `/api/store/wms/stocktake/${id}/submit`,
    method: 'POST',
    data
  })
}

/**
 * 撤回待审核的盘点单
 */
export function withdrawStoreStocktake(id) {
  return request({
    url: `/api/store/wms/stocktake/${id}/withdraw`,
    method: 'POST'
  })
}

// 调拨接口：门店以本店为调出方发起，总部审核后两侧入账，调入店确认收货解锁在途

/**
 * 本店调拨单列表（调出与调入）
 */
export function getStoreTransferList(params) {
  return request({
    url: '/api/store/wms/transfer/list',
    method: 'GET',
    params
  })
}

/**
 * 调拨单详情
 */
export function getStoreTransferDetail(id) {
  return request({
    url: `/api/store/wms/transfer/${id}`,
    method: 'GET'
  })
}

/**
 * 可调入门店列表（不含本店）
 */
export function getStoreTransferStores() {
  return request({
    url: '/api/store/wms/transfer/stores',
    method: 'GET'
  })
}

/**
 * 发起调拨
 */
export function createStoreTransfer(data) {
  return request({
    url: '/api/store/wms/transfer/create',
    method: 'POST',
    data
  })
}

/**
 * 撤回待审核的调拨单（仅调出方）
 */
export function withdrawStoreTransfer(id) {
  return request({
    url: `/api/store/wms/transfer/${id}/withdraw`,
    method: 'POST'
  })
}

/**
 * 确认收货（仅调入门店）
 */
export function receiveStoreTransfer(id, data) {
  return request({
    url: `/api/store/wms/transfer/${id}/receive`,
    method: 'POST',
    data
  })
}

// 销售接口：门店登记当日销售或补录，提交即扣减本店库存；后端已抹掉成本与毛利字段

/**
 * 本店销售单列表
 */
export function getStoreSaleList(params) {
  return request({
    url: '/api/store/sales/order/list',
    method: 'GET',
    params
  })
}

/**
 * 销售单详情
 */
export function getStoreSaleDetail(id) {
  return request({
    url: `/api/store/sales/order/${id}`,
    method: 'GET'
  })
}

/**
 * 登记销售单
 */
export function createStoreSale(data) {
  return request({
    url: '/api/store/sales/order/create',
    method: 'POST',
    data
  })
}

/**
 * 作废本店销售单（限当日或次日）
 */
export function cancelStoreSale(id) {
  return request({
    url: `/api/store/sales/order/${id}/cancel`,
    method: 'POST'
  })
}

// 商城订单管理接口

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