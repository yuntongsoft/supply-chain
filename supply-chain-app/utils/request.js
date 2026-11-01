// API 基地址
//
// 默认空串：H5 与接口由同一个后端提供，空串即同源。
//
// App 端的取值顺序是：构建期内置地址 > 绑定页写入的本地存储 > 空串。
// 交付包里的通用 APK 走的是后两者：装到手机上才知道连哪台服务器，首次启动由绑定页写入，
// 因此构建期内置地址（BUILTIN_SERVER_URL）保持空串，一份包装到哪台服务器上都能用。
// 少数场景才把地址随包固定，取舍见下方 BUILTIN_SERVER_URL 的注释。
//
// 只有微信小程序没有运行时绑定入口，仍需编译期固定域名。这个赋值必须包在 #ifdef 里：
// 留一行无条件赋值再被覆盖，域名就会原样留在 H5 与 App 的产物里，
// 私有化交付做安全审计时会被质疑「是不是偷偷连回厂商服务器」。
let apiBaseUrl = 'http://192.168.3.10:8081'
// #ifdef MP-WEIXIN
// 将来若要按客户出包，需像消费者端那样引入占位符替换（见后端 MiniProgramPackageService）
apiBaseUrl = 'http://192.168.3.10:8081'
// #endif
// #ifndef MP-WEIXIN
apiBaseUrl = 'http://192.168.3.10:8081'
// #endif

/**
 * 构建期内置的服务器地址
 *
 * 交付包下发的通用 APK 必须保持空串：一份包服务所有客户，装机后首次启动由
 * 「连接服务器」绑定页写入本地存储（见 pages/bind/index.vue）。deploy/package.ps1
 * 取包时也按这个前提写说明——「安装包里不写任何服务器地址」。
 *
 * 只有确需把地址随包固定时才填（客户明确不接受绑定页、且这个包只服务一台服务器）。
 * 一旦填了，getBaseUrl 会直接返回它：绑定页不再出现，历史绑定值也不再生效，
 * 那样的包装到别的服务器上就再也改不回来。
 *
 * 填过地址的包必须用 HBuilderX 重新云打包才生效；不重打等于没改。
 */
const BUILTIN_SERVER_URL = 'http://192.168.3.10:8081'

// App 绑定页写入的存储键。App.vue 的启动守卫读的是同一个键，两边必须一致
export const SERVER_STORAGE_KEY = 'serverBaseUrl'

/** 本包是否在构建期写死了服务器地址（手动部署专用包） */
export function hasBuiltinServer() {
  // #ifdef APP-PLUS
  return !!BUILTIN_SERVER_URL
  // #endif
  return false
}

/**
 * 当前请求基地址
 *
 * 每次请求都实时读存储，而不是在模块加载时固定下来：绑定页保存后必须立刻生效，
 * 否则要等到下一次冷启动才连上新服务器，用户会以为保存失败了。
 */
export function getBaseUrl() {
  // 写死的地址优先于本地存储：这类包面向单一客户，地址由厂商随包固定，
  // 不能让历史绑定值或用户输入把整台设备带到别的服务器上
  // #ifdef APP-PLUS
  if (BUILTIN_SERVER_URL) {
    return BUILTIN_SERVER_URL
  }
  // #endif
  const saved = uni.getStorageSync(SERVER_STORAGE_KEY)
  if (saved) {
    return saved
  }
  return apiBaseUrl
}

/**
 * 把后端签发的文件预览地址改写为「当前 App 所连服务器」的同源地址
 *
 * 后端预览地址的域名取自对外访问地址（sys_config 的 scm.public.url 或 file.server-url），
 * 那是运营平台（PC）的入口；移动端连的是绑定页写入的另一台入口，H5 则是页面自身域名。
 * 原样使用会打到手机上不可达的域名，图片/视频就是一片空白；H5 页面若是 https
 * 而地址是 http，还会被浏览器判成混合内容直接拦掉。
 *
 * 签名（expires/sign）只覆盖文件 ID 与过期时间，不参与域名，所以替换 origin 不影响校验。
 */
export function resolveFilePreviewUrl(url) {
  if (!url || typeof url !== 'string') {
    return url
  }
  // 只处理文件服务路径，其它地址（本地临时文件、业务图标等）原样返回
  const at = url.indexOf('/api/')
  if (at < 0) {
    return url
  }
  const pathAndQuery = url.slice(at)
  const base = String(getBaseUrl() || '').replace(/\/+$/, '')
  // H5 无内置地址时返回同源相对路径，既不会打错域名也不会触发混合内容
  if (!base) {
    return pathAndQuery
  }
  // 已经指向当前服务器则保持原样
  if (url.startsWith(base + '/')) {
    return url
  }
  return base + pathAndQuery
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
      // 超时兜底：uni.request 默认不超时，弱网下提交按钮会永久转圈
      timeout: 15000,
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