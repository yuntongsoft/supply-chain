import { defineStore } from 'pinia'
import { authApi, systemApi } from '@/api'
import router,{ resetDynamicRoutes } from '@/router'
import { useDictStore } from './dict'
interface UserInfo {
  id?: number
  username: string
  realName?: string
  nickname?: string
  avatar?: string
  role?: string
  phone?: string
  email?: string
}

interface MenuItem {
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
      const res: any = await authApi.login(data)
      // 假设后端返回 { token: 'xxx', userInfo: { ... } }
      this.setToken(res.token || res)
      if (res.userInfo) {
        this.setUserInfo(res.userInfo)
      } else {
        this.setUserInfo({ username: data.username })
      }
      // 获取完整用户信息
      try {
        const userInfo: any = await authApi.getUserInfo()
        this.setUserInfo(userInfo)
      } catch {
        // 可选：获取失败不影响登录
      }
      
      // 获取用户菜单和权限
      await this.fetchUserMenusAndPermissions()
      
      return res
    },
    async fetchUserMenusAndPermissions() {
      try {
        // 并行请求菜单树和权限列表
        const [menuRes, permRes] = await Promise.all([
          systemApi.getUserMenuTree(),
          systemApi.getUserPermissions()
        ])
        
        this.setMenus(menuRes || [])
        this.setPermissions(permRes || [])
        
        console.log('[用户权限] 菜单树:', this.menus)
        console.log('[用户权限] 按钮权限:', this.permissions)
      } catch (error) {
        console.error('[用户权限] 获取菜单和权限失败:', error)
        // 不抛出错误，避免影响登录流程
      }
    },
    async logout() {
      try {
        await authApi.logout()
      } catch {
        // 忽略登出接口错误
      }
      this.token = ''
      this.userInfo = null
      this.menus = []
      this.permissions = []
      localStorage.removeItem('token')
      localStorage.removeItem('username')
      localStorage.removeItem('menus')
      localStorage.removeItem('permissions')
      
      // ⭐ 清空字典缓存
      const dictStore = useDictStore()
      dictStore.clearDictCache()
      
      // 重置动态路由标志，下次登录时重新添加
      resetDynamicRoutes()
      router.push({ path: '/login'})
    },
    restoreLogin() {
      // 页面刷新时从 localStorage 恢复登录状态
      if (this.token) {
        // 恢复菜单和权限
        const menusStr = localStorage.getItem('menus')
        const permissionsStr = localStorage.getItem('permissions')
        if (menusStr) {
          this.menus = JSON.parse(menusStr)
        }
        if (permissionsStr) {
          this.permissions = JSON.parse(permissionsStr)
        }
        
        authApi.getUserInfo().then((res: any) => {
          this.setUserInfo(res)
          
          // ⭐ 页面刷新后重新加载字典
          const dictStore = useDictStore()
          dictStore.loadAllDict().catch(err => {
            console.error('[恢复登录] 字典加载失败', err)
          })
        }).catch(() => {
          // token 过期，清理登录状态
          this.token = ''
          this.userInfo = null
          this.menus = []
          this.permissions = []
          localStorage.removeItem('token')
          localStorage.removeItem('username')
          localStorage.removeItem('menus')
          localStorage.removeItem('permissions')
          
          // 清空字典缓存
          const dictStore = useDictStore()
          dictStore.clearDictCache()
        })
      }
    },
  },
})