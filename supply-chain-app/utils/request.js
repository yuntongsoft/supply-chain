// 后端服务地址：生产构建必须通过 VITE_API_BASE_URL 注入，仅开发环境回退到本机联调地址
const devFallbackBaseUrl = import.meta.env.DEV ? 'http://192.168.3.10:8081' : ''
const apiBaseUrl = (import.meta.env.VITE_API_BASE_URL || devFallbackBaseUrl).replace(/\/+$/, '')

if (!apiBaseUrl) {
  // 模块加载阶段抛错会让小程序直接白屏，现场无从判断是配置缺失；
  // 改为请求时提示，错误文案落到用户可见的位置
  console.error('[request] 未配置 VITE_API_BASE_URL，生产环境无法请求后端')
}

/** 当前请求基地址 */
export function getBaseUrl() {
  return apiBaseUrl
}

/**
 * 把后端返回的文件预览地址改写为当前后端地址
 * 预览地址的域名来自后端对外访问配置，移动端可能无法直接访问；
 * 签名只覆盖文件 ID 与过期时间，不参与域名，替换后不影响校验。
 */
export function resolveFilePreviewUrl(url) {
  if (!url || typeof url !== 'string') {
    return url
  }
  // 只处理文件服务路径，本地临时文件等其它地址原样返回
  const at = url.indexOf('/api/')
  if (at < 0) {
    return url
  }
  const base = apiBaseUrl
  const pathAndQuery = url.slice(at)
  return url.startsWith(base + '/') ? url : base + pathAndQuery
}

const buildQueryString = (params) => {
  const parts = []
  for (const key in params) {
    if (params[key] !== null && params[key] !== undefined && params[key] !== '') {
      parts.push(`${key}=${encodeURIComponent(params[key])}`)
    }
  }
  return parts.join('&')
}

// 区分「未登录（401）」与「无权限（403）」，避免无权限时被清空登录态踢回登录页
// 401：登录态失效 → 清 token + 提示 + reLaunch 登录页（并发请求只处理一次）
let redirectingToLogin = false
const handleUnauthorized = () => {
  if (redirectingToLogin) return
  redirectingToLogin = true
  uni.removeStorageSync('token')
  uni.removeStorageSync('userInfo')
  uni.showToast({ title: '登录已过期，请重新登录', icon: 'none' })
  setTimeout(() => {
    uni.reLaunch({
      url: '/pages/login/index',
      complete: () => { redirectingToLogin = false }
    })
  }, 800)
}

// 403：当前角色无该接口权限 → 只提示后端 msg 并返回上一页，绝不清 token
const handleForbidden = (msg) => {
  uni.showToast({ title: msg || '当前登录身份无权访问该接口', icon: 'none' })
  setTimeout(() => {
    const pages = getCurrentPages()
    if (pages.length > 1) uni.navigateBack()
  }, 800)
}

const request = (options) => {
  return new Promise((resolve, reject) => {
    if (!apiBaseUrl) {
      const msg = '未配置后端服务地址，请联系管理员'
      uni.showToast({ title: msg, icon: 'none' })
      reject({ code: 'CONFIG', msg })
      return
    }

    const token = uni.getStorageSync('token')

    // GET 请求过滤掉 null/undefined 的参数值，避免序列化为字符串 "null"/"undefined"
    let data = options.method === 'GET' ? options.params : options.data
    let url = options.url

    // 非 GET 请求如果有 params，拼接到 URL query string（后端 @RequestParam 从 URL 读取）
    if (options.method !== 'GET' && options.params) {
      const qs = buildQueryString(options.params)
      if (qs) {
        url += (url.includes('?') ? '&' : '?') + qs
      }
    }

    if (options.method === 'GET' && data && typeof data === 'object') {
      const cleaned = {}
      for (const key in data) {
        if (data[key] !== null && data[key] !== undefined && data[key] !== '') {
          cleaned[key] = data[key]
        }
      }
      data = cleaned
    }

    uni.request({
      url: getBaseUrl() + url,
      method: options.method || 'GET',
      data,
      // 超时兜底：uni.request 默认不超时，弱网下提交按钮会永久转圈；AI 起草这类接口自己带上限
      timeout: options.timeout || 15000,
      header: {
        'Content-Type': 'application/json',
        'Authorization': token ? `Bearer ${token}` : ''
      },
      success: (res) => {
        const code = res.data && res.data.code
        if (res.statusCode === 200) {
          if (code === 200) {
            resolve(res.data)
          } else if (code === 401) {
            // 未登录或登录已过期
            handleUnauthorized()
            reject(res.data)
          } else if (code === 403) {
            // 无权限：不清 token，提示后退回上一页
            handleForbidden(res.data && res.data.msg)
            reject(res.data)
          } else {
            uni.showToast({
              title: res.data.msg || '请求失败',
              icon: 'none'
            })
            reject(res.data)
          }
        } else if (res.statusCode === 401) {
          // HTTP 401：未登录或登录已过期
          handleUnauthorized()
          reject(res.data)
        } else if (res.statusCode === 403) {
          // HTTP 403：权限不足，不清 token
          handleForbidden(res.data && res.data.msg)
          reject(res.data)
        } else {
          uni.showToast({
            title: res.data?.msg || '网络错误',
            icon: 'none'
          })
          // HTTP 异常也带 code 抛出，页面 catch 以 e.code 守卫去重，避免重复 toast
          reject(Object.assign({}, res.data || {}, { code: code || res.statusCode }))
        }
      },
      fail: (err) => {
        uni.showToast({
          title: '网络请求失败',
          icon: 'none'
        })
        // 网络异常统一标记 code，页面 catch 以 e.code 守卫去重
        reject({ code: 'NETWORK', msg: '网络请求失败', raw: err })
      }
    })
  })
}

// 支持直接调用 request(options)
const requestWrapper = Object.assign(request, {
  get: (url, params) => request({ url, method: 'GET', params }),
  post: (url, data) => request({ url, method: 'POST', data }),
  put: (url, data) => request({ url, method: 'PUT', data }),
  delete: (url, params) => request({ url, method: 'DELETE', params })
})

export default requestWrapper