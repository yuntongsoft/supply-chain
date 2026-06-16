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
      if (!isLoggingOut) {
        isLoggingOut = true
        ElMessage.error('没有操作权限，请重新登录')
        const userStore = useUserStore()
        userStore.logout()
      }
    } else if (error.response?.status === 500) {
      ElMessage.error('服务器内部错误')
    } else if (error.code === 'ECONNABORTED') {
      ElMessage.error('请求超时，请稍后重试')
    } else if (!error.response) {
      ElMessage.error('网络连接失败，请检查网络')
    }
    return Promise.reject(error)
  }
)

export default request