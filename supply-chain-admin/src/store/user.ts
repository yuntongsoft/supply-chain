import { defineStore } from 'pinia'
import { authApi, systemApi } from '@/api'
import router,{ resetDynamicRoutes } from '@/router'
import { useDictStore } from './dict'
import { useAppStore } from './app'
export interface UserInfo {
  id?: number
  username: string
  realName?: string
  nickname?: string
  avatar?: string
  role?: string
  phone?: string
  email?: string
}

export interface MenuItem {
  id: number
  menuName: string
  menuCode: string
  menuType: string
  path?: string
  component?: string
  icon?: string
  parentId: number
  children?: MenuItem[]
}

/** 登录接口返回体（部分环境直接返回 token 字符串，见 login 中的兼容分支） */
type LoginResult = { token?: string; userInfo?: UserInfo } | string

// 本地缓存可能被手动改写或写坏，解析失败时按无缓存处理
const readJsonFromStorage = <T>(key: string, fallback: T): T => {
  const raw = localStorage.getItem(key)
  if (!raw) {
    return fallback
  }
  try {
    return JSON.parse(raw) as T
  } catch (e) {
    console.error(`[用户权限] 读取本地存储 ${key} 失败:`, e)
    localStorage.removeItem(key)
    return fallback
  }
}

export const useUserStore = defineStore('user', {
  state: () => ({
    token: localStorage.getItem('token') || '',
    userInfo: null as UserInfo | null,
    menus: [] as MenuItem[],  // 用户菜单树
    permissions: [] as string[],  // 按钮权限标识列表
  }),
  getters: {
    isLoggedIn: (state) => !!state.token,
    username: (state) => state.userInfo?.realName || state.userInfo?.username || '',
    avatar: (state) => state.userInfo?.avatar || '',
  },
  actions: {
    setToken(token: string) {
      this.token = token
      localStorage.setItem('token', token)
    },
    setUserInfo(info: UserInfo) {
      this.userInfo = info
      if (info.username) {
        localStorage.setItem('username', info.username)
      }
    },
    setMenus(menus: MenuItem[]) {
      this.menus = menus
      localStorage.setItem('menus', JSON.stringify(menus))
    },
    setPermissions(permissions: string[]) {
      this.permissions = permissions
      localStorage.setItem('permissions', JSON.stringify(permissions))
    },
    hasPermission(permission: string): boolean {
      return this.permissions.includes(permission)
    },
    async login(data: { username: string; password: string }) {
      const res = (await authApi.login(data)) as LoginResult
      // 假设后端返回 { token: 'xxx', userInfo: { ... } }
      this.setToken(typeof res === 'string' ? res : res.token || '')
      if (typeof res !== 'string' && res.userInfo) {
        this.setUserInfo(res.userInfo)
      } else {
        this.setUserInfo({ username: data.username })
      }
      // 获取完整用户信息
      try {
        const userInfo = (await authApi.getUserInfo()) as UserInfo
        this.setUserInfo(userInfo)
      } catch {
        // 可选：获取失败不影响登录
      }
      
      // 获取用户菜单和权限
      await this.fetchUserMenusAndPermissions()
      
      return res
    },
    async fetchUserMenusAndPermissions(): Promise<boolean> {
      try {
        // 并行请求菜单树和权限列表
        const [menuRes, permRes] = await Promise.all([
          systemApi.getUserMenuTree(),
          systemApi.getUserPermissions()
        ]) as [MenuItem[], string[]]
        
        this.setMenus(menuRes || [])
        this.setPermissions(permRes || [])
        return true
      } catch (error) {
        console.error('[用户权限] 获取菜单和权限失败:', error)
        return false
      }
    },
    resetSession() {
      this.token = ''
      this.userInfo = null
      this.menus = []
      this.permissions = []
      localStorage.removeItem('token')
      localStorage.removeItem('username')
      localStorage.removeItem('menus')
      localStorage.removeItem('permissions')
      useDictStore().clearDictCache()
    },
    async logout() {
      try {
        await authApi.logout()
      } catch {
        // 忽略登出接口错误
      }
      this.resetSession()

      // 清空页签并摘掉当前账号的动态路由，换账号登录时不会残留上一个账号的页面
      useAppStore().closeAllViews()
      resetDynamicRoutes()
      router.push({ path: '/login'})
    },
    async restoreLogin() {
      // 页面刷新时从 localStorage 恢复登录状态
      if (!this.token) {
        return
      }
      // 恢复菜单和权限
      this.menus = readJsonFromStorage<MenuItem[]>('menus', [])
      this.permissions = readJsonFromStorage<string[]>('permissions', [])

      try {
        const res = await authApi.getUserInfo()
        this.setUserInfo(res as UserInfo)
      } catch {
        // token 过期，清理登录状态
        this.resetSession()
      }
    },
  },
})