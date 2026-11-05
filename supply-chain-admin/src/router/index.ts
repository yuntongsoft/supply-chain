import { createRouter, createWebHashHistory } from 'vue-router'
import type { RouteRecordRaw } from 'vue-router'
import { useUserStore } from '@/store/user'
import type { MenuItem } from '@/store/user'
import { useAppStore } from '@/store/app'
import { useDictStore } from '@/store/dict'
import { staticRoutes, getDynamicRoutes } from '@/utils/router'

const routes: RouteRecordRaw[] = staticRoutes

const router = createRouter({
  history: createWebHashHistory(),
  routes,
})

// 标记是否已经添加过动态路由
let hasAddedDynamicRoutes = false

// 记录动态路由的移除函数，换账号时要把上一个账号的路由摘掉
const dynamicRouteRemovers: Array<() => void> = []

/**
 * 重置动态路由（用于登出时）
 */
export function resetDynamicRoutes() {
  dynamicRouteRemovers.forEach(remove => remove())
  dynamicRouteRemovers.length = 0
  hasAddedDynamicRoutes = false
}

router.beforeEach(async (to, _from, next) => {
  const userStore = useUserStore()
  const appStore = useAppStore()
  const dictStore = useDictStore()
  
  document.title = to.meta.title ? `${to.meta.title} - 供应链协同采购平台` : '供应链协同采购平台'
  
  // 字典数据加载（从本地存储恢复或从服务器获取）；store 内部按 TTL 判断是否需要重新拉取
  if (userStore.isLoggedIn) {
    dictStore.loadAllDict().catch(e => {
      console.error('[路由] 字典加载失败:', e)
    })
  }
  
  // 刷新后内存里的用户信息为空，先从 token 恢复，避免顶栏回退成默认显示
  if (userStore.isLoggedIn && !userStore.userInfo) {
    await userStore.restoreLogin()
  }

  // 动态路由要先于权限判断注册，否则通配符会先把地址匹配成 404
  if (userStore.isLoggedIn && !hasAddedDynamicRoutes && to.path !== '/login') {
    try {
      // 刷新时路由尚未注册，浏览器先落到 /404；从 hash 还原用户原本要访问的地址
      let targetPath = to.path
      if (to.path === '/404' || to.path === '/403') {
        const hash = window.location.hash
        const pathMatch = hash.match(/#\/(.+)$/)
        if (pathMatch && pathMatch[1]) {
          const originalPath = '/' + pathMatch[1]
          targetPath = originalPath
        }
      }
      
      // 如果还没有菜单数据，先从 localStorage 恢复或获取
      if (!userStore.menus || userStore.menus.length === 0) {
        const loaded = await userStore.fetchUserMenusAndPermissions()
        if (!loaded) {
          throw new Error('获取用户菜单失败')
        }
      }
      
      
      // 生成动态路由
      const dynamicRoutes = getDynamicRoutes(userStore.menus)
      
      
      // 动态路由挂在 Layout 下，页面才共用侧边栏与顶栏
      dynamicRoutes.forEach(route => {
        dynamicRouteRemovers.push(router.addRoute('Layout', route))
      })
      
      
      hasAddedDynamicRoutes = true
      
      
      // 用 replace 重新导航：让 Router 按新注册的路由重新匹配，且不把 404 留在历史里
      next({ path: targetPath, replace: true })
      return
    } catch (error) {
      // 菜单拉取失败时若仍标记已添加，本会话后续导航会一直落到 404，只能清理登录态重来
      console.error('[路由] 添加动态路由失败:', error)
      userStore.resetSession()
      resetDynamicRoutes()
      next('/login')
      return
    }
  }
  
  // 未登录，跳转到登录页
  if (to.path !== '/login' && !userStore.isLoggedIn) {
    next('/login')
    return
  }
  
  // 已登录访问登录页，跳转到首页
  if (to.path === '/login' && userStore.isLoggedIn) {
    next('/dashboard')
    return
  }
  
  // 检查是否有权限访问该路由（仅针对动态路由）
  // 动态路由注册完成后才能做权限判断
  // 排除不需要权限的页面：固定看板(/dashboard/*)、profile、详情页、错误页面
  if (userStore.isLoggedIn && !to.path.startsWith('/dashboard') && to.path !== '/profile' && to.path !== '/403' && to.path !== '/404'
      && !to.path.startsWith('/store/detail') && !to.path.startsWith('/supplier/detail')) {
    // 获取所有可访问的菜单路径
    const accessiblePaths = getAllAccessiblePaths(userStore.menus)
    const normalize = (p: string) => (p.startsWith('/') ? p : `/${p}`)

    // 检查当前路径是否可访问：
    // 1) 精确命中已分配给当前用户的菜单路径；
    // 2) 或确实命中已注册路由（动态路由只注册已分配菜单，静态详情页在上方白名单单独放行）。
    // 只放行精确命中的菜单路径，或已注册的非通配路由；
    // 父菜单不自动放行其下未分配给当前用户的页面
    const inMenus = accessiblePaths.some(path => normalize(path) === normalize(to.path))
    const isRealRoute = to.matched.some(record => record.path !== '/:pathMatch(.*)*')
    const hasAccess = inMenus || isRealRoute
    
    if (!hasAccess) {
      console.warn('[路由] 无权限访问:', to.path)
      next('/403')
      return
    }
  }
  
  // 添加标签页
  if (to.meta.title && !to.meta.hidden) {
    appStore.addView({ path: to.path, title: to.meta.title as string })
  }
  
  next()
})

/**
 * 获取所有可访问的路径
 * @param menus 用户菜单树
 * @returns 路径数组
 */
function getAllAccessiblePaths(menus: MenuItem[]): string[] {
  const paths: string[] = []
  
  function traverse(items: MenuItem[]) {
    items.forEach(item => {
      if (item.path) {
        paths.push(item.path)
      }
      if (item.children && item.children.length > 0) {
        traverse(item.children)
      }
    })
  }
  
  traverse(menus)
  return paths
}

export default router