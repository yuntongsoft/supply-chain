import request, { getBaseUrl, resolveFilePreviewUrl } from './request'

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

/**
 * 上传结果里的预览/下载地址归一化到当前 App 所连服务器
 *
 * 后端拼的是对外访问地址（PC 入口），移动端原样加载多半是空白，原因见 resolveFilePreviewUrl。
 */
function normalizeUploadDto(dto) {
  if (!dto || typeof dto !== 'object') {
    return dto
  }
  if (dto.previewPath) {
    dto.previewPath = resolveFilePreviewUrl(dto.previewPath)
  }
  if (dto.downloadPath) {
    dto.downloadPath = resolveFilePreviewUrl(dto.downloadPath)
  }
  return dto
}

// 上传报价素材
export function uploadQuoteMaterial(filePath) {
  return new Promise((resolve, reject) => {
    uni.uploadFile({
      url: getBaseUrl() + '/api/supplier/quote/material/upload',
      filePath: filePath,
      name: 'file',
      // 超时兜底：上传大图时避免永久挂起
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
          resolve(normalizeUploadDto(data.data))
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

// 获取文件预览地址（已归一化到当前 App 所连服务器，可直接放进 image/video 的 src）
export function getFilePreviewUrl(id) {
  return request({
    url: '/api/supplier/quote/material/getFilePreviewUrl',
    method: 'GET',
    params: { id }
  }).then(res => {
    if (res && res.data) {
      res.data = resolveFilePreviewUrl(res.data)
    }
    return res
  })
}

// 供应商端 AI 入口清单：只判本端登录态，是页面显隐的唯一出处
export function getSupplierAiEntrances() {
  return request({
    url: '/api/supplier/ai/entrances',
    method: 'GET'
  })
}

/**
 * 识别报价附件：表格由后端本地解析，图片与 PDF 由后端转成页图走视觉模型
 *
 * inquiryId 与 fileExt 放 query：后端用 @RequestParam 读，multipart 里的表单字段不参与绑定；
 * fileExt 是因为 H5 传的是 blob 地址、小程序会把临时文件改成散列名，两边都可能丢掉扩展名。
 * 视觉通道要同步等模型（一次 5~30 秒），超时比素材上传放宽。
 */
export function recognizeQuoteAttachment(inquiryId, filePath, fileExt) {
  const query = '?inquiryId=' + encodeURIComponent(inquiryId)
    + (fileExt ? '&fileExt=' + encodeURIComponent(fileExt) : '')
  return new Promise((resolve, reject) => {
    uni.uploadFile({
      url: getBaseUrl() + '/api/supplier/quote/recognize' + query,
      filePath: filePath,
      name: 'file',
      timeout: 60000,
      header: {
        'Authorization': 'Bearer ' + uni.getStorageSync('token')
      },
      success: (res) => {
        let data
        try {
          data = JSON.parse(res.data)
        } catch (e) {
          reject({ code: 'PARSE', msg: '识别响应异常，请重试' })
          return
        }
        if (data && data.code === 200) {
          resolve(data.data)
        } else {
          reject({ code: data && data.code, msg: (data && data.msg) || '识别失败' })
        }
      },
      fail: (err) => {
        reject({ code: 'NETWORK', msg: '识别请求失败，请检查网络后重试', raw: err })
      }
    })
  })
}

export function getSupplierQuoteList(params) {
  return request({
    url: '/api/supplier/quote/list',
    method: 'GET',
    params
  })
}

export function getMyQuoteDetail(inquiryId) {
  return request({
    url: '/api/supplier/quote/' + inquiryId + '/my-quote',
    method: 'GET'
  })
}

// 撤回报价（截止前自助修正，撤回后可重新提交）
export function withdrawSupplierQuote(inquiryId) {
  return request({
    url: `/api/supplier/quote/${inquiryId}/withdraw`,
    method: 'POST'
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

// 异常管理接口

export function getSupplierAbnormalList(params) {
  return request({
    url: '/api/supplier/purchase-order-abnormal/my-list',
    method: 'GET',
    params
  })
}

export function getSupplierAbnormalStats() {
  return request({
    url: '/api/supplier/purchase-order-abnormal/stats',
    method: 'GET'
  })
}

export function getAbnormalListByOrderId(orderId) {
  return request({
    url: `/api/supplier/purchase-order-abnormal/order/${orderId}`,
    method: 'GET'
  })
}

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

/**
 * AI 起草本次回复：只回一段可改的正文，不提交、不写业务表。
 * 模型侧一次调用要十几秒，15 秒的默认超时会让服务端还在等模型时前端先报错
 */
export function draftAbnormalReply(id) {
  return request({
    url: `/api/supplier/purchase-order-abnormal/${id}/ai-draft`,
    method: 'POST',
    timeout: 60000
  })
}
