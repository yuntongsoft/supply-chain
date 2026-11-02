import axios from 'axios'
import { ElMessage } from 'element-plus'
import { useUserStore } from '@/store/user'

const request = axios.create({
  baseURL: '/api/admin',
  timeout: 30000,
})

// 标记是否正在处理登出，防止重复调用
let isLoggingOut = false

// 请求拦截器 - 自动携带 Token
request.interceptors.request.use((config) => {
  const token = localStorage.getItem('token')
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }

  const method = (config.method || '').toLowerCase()
  // W01：`request.post(url, null, { params })` 这类调用会让浏览器以
  // application/x-www-form-urlencoded 发空体，后端 `@RequestBody` 直接解析失败，
  // 对外只看到 100207 系统繁忙（典型：PC 端【上架】必然报错）。
  // 统一把空 body 补成 JSON 空对象，并在遇到普通对象时显式声明 JSON。
  if (['post', 'put', 'patch'].includes(method) && (config.data === null || config.data === undefined)) {
    config.data = {}
  }
  const data = config.data
  const isPlainObject = data !== null && typeof data === 'object'
    && !(data instanceof FormData)
    && !(data instanceof Blob)
    && !(data instanceof ArrayBuffer)
    && !(data instanceof URLSearchParams)
  if (isPlainObject) {
    config.headers['Content-Type'] = 'application/json'
  }

  // 后端 pageSize 上限 100，调用方传入的 200/500 会被拒绝，
  // 而调用方通常 catch 后静默置空，导致下拉框、调度弹窗集体“无数据”。
  // 这里统一收敛到上限，保证数据能取到；新接口应使用 /options 轻量接口。
  const params = config.params
  if (params && typeof params === 'object') {
    for (const key of ['pageSize', 'size']) {
      const value = Number((params as Record<string, unknown>)[key])
      if (Number.isFinite(value) && value > 100) {
        ;(params as Record<string, unknown>)[key] = 100
      }
    }
  }

  return config
})

// 响应拦截器 - 解包 AjaxJson
request.interceptors.response.use(
  (response) => {
    // blob 响应直接返回原始数据，不走 JSON 解包逻辑
    if (response.config.responseType === 'blob') {
      return response.data
    }
    const res = response.data
    if (res.code === 200) {
      // 任一次成功响应即复位登出标记，避免一次 401 后本会话内后续认证失败被永久静默
      isLoggingOut = false
      return res.data // 直接返回 data 字段
    }
    // 业务错误
    ElMessage.error(res.msg || '操作失败')
    return Promise.reject(new Error(res.msg || '操作失败'))
  },
  (error) => {
    if (error.response?.status === 401) {
      if (!isLoggingOut) {
        isLoggingOut = true
        ElMessage.error('登录已过期，请重新登录')
        const userStore = useUserStore()
        userStore.logout()
      }
    } else if (error.response?.status === 403) {
      // Sa-Token 对“token 无效/未登录”同样返回 403，需要与“无权限”区分：
      // 前者必须清理登录态回登录页，否则刷新后只剩空菜单和 404。
      const msg = String(error.response?.data?.msg || '')
      const tokenInvalid = /token|未登录|登录状态|请先登录/i.test(msg)
      if (tokenInvalid) {
        if (!isLoggingOut) {
          isLoggingOut = true
          ElMessage.error('登录已过期，请重新登录')
          const userStore = useUserStore()
          userStore.logout()
        }
      } else {
        // 403 是「无权限」而不是「登录失效」——只提示，不清 token、不踢回登录页
        // 否则受限角色进入任一 @SaCheckRole 页面就会被强制登出，正在填写的表单全部丢失
        ElMessage.error('没有操作权限，请联系管理员')
      }
    } else if (error.response?.status === 500) {
      ElMessage.error('服务器内部错误')
    } else if (error.response?.status === 404) {
      // 404 多半是前端已经引用了新接口、服务器还在跑旧包。不提示的话页面只会
      // 停在「读取中」或永远灰着的按钮上，客户看不出是版本没对上，只会以为功能坏了
      ElMessage.error('接口不存在，服务器可能仍在运行旧版本，请联系实施人员更新后端')
    } else if (error.code === 'ECONNABORTED') {
      ElMessage.error('请求超时，请稍后重试')
    } else if (!error.response) {
      ElMessage.error('网络连接失败，请检查网络')
    }
    return Promise.reject(error)
  }
)

export default request