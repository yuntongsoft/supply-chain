import { createRouter, createWebHashHistory } from 'vue-router'
import type { RouteRecordRaw } from 'vue-router'
import { useUserStore } from '@/store/user'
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

/**
 * 重置动态路由标志（用于登出时）
 */
export function resetDynamicRoutes() {
  hasAddedDynamicRoutes = false
}

router.beforeEach(async (to, _from, next) => {
  const userStore = useUserStore()
  const appStore = useAppStore()
  const dictStore = useDictStore()
  
  document.title = to.meta.title ? `${to.meta.title} - 供应链协同采购平台` : '供应链协同采购平台'
  
  // ⭐ 字典数据加载（从本地存储恢复或从服务器获取）
  if (userStore.isLoggedIn && !dictStore.loaded) {
    dictStore.loadAllDict().catch(e => {
      console.error('[路由] 字典加载失败:', e)
    })
  }
  
  // ⭐ 重要：已登录且未添加动态路由，必须最先执行
  // 这必须在所有其他逻辑之前，包括登录检查，避免通配符路由匹配到 404
  if (userStore.isLoggedIn && !hasAddedDynamicRoutes && to.path !== '/login') {
    try {
      console.log('[路由] 检测到未添加动态路由，开始添加...')
      console.log('[路由] 当前访问路径:', to.path)
      
      // ⭐ 关键修复：如果当前是 /404，从 URL hash 中获取原始路径
      let targetPath = to.path
      if (to.path === '/404' || to.path === '/403') {
        // 从 window.location.hash 中提取原始路径
        const hash = window.location.hash
        const pathMatch = hash.match(/#\/(.+)$/)
        if (pathMatch && pathMatch[1]) {
          const originalPath = '/' + pathMatch[1]
          console.log('[路由] 从 URL hash 中恢复原始路径:', originalPath)
          targetPath = originalPath
        }
      }
      
      // 如果还没有菜单数据，先从 localStorage 恢复或获取
      if (!userStore.menus || userStore.menus.length === 0) {
        console.log('[路由] 菜单数据为空，从后端获取...')
        await userStore.fetchUserMenusAndPermissions()
      }
      
      console.log('[路由] 菜单数据已就绪，数量:', userStore.menus.length)
      
      // 生成动态路由
      const dynamicRoutes = getDynamicRoutes(userStore.menus)
      
      console.log('[路由] 开始添加动态路由:', dynamicRoutes.map(r => r.path))
      
      // ⭐ 重要：将动态路由添加到 layout 的 children 中
      // 使用 layout 路由的 name 'Layout'
      dynamicRoutes.forEach(route => {
        router.addRoute('Layout', route)
      })
      
      console.log('[路由] 动态路由已添加到 layout 的 children')
      
      hasAddedDynamicRoutes = true
      
      console.log('[路由] 动态路由添加完成，总数:', dynamicRoutes.length)
      console.log('[路由] 重新导航到目标路径:', targetPath)
      
      // 重要：使用 replace: true 重新导航到目标路径
      // 这样可以让 Vue Router 重新匹配刚添加的动态路由
      next({ path: targetPath, replace: true })
      return
    } catch (error) {
      console.error('[路由] 添加动态路由失败:', error)
      // 失败也继续，避免阻塞用户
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
  // 注意：必须在动态路由添加完成后才执行此检查
  // 排除不需要权限的页面：dashboard、profile、错误页面
  if (userStore.isLoggedIn && to.path !== '/dashboard' && to.path !== '/profile' && to.path !== '/403' && to.path !== '/404') {
    // 获取所有可访问的路由路径
    const accessiblePaths = getAllAccessiblePaths(userStore.menus)
    
    console.log('[权限检查] 当前路径:', to.path)
    console.log('[权限检查] 可访问路径:', accessiblePaths)
    
    // 检查当前路径是否在可访问列表中
    const hasAccess = accessiblePaths.some(path => {
      const cleanPath = path.startsWith('/') ? path : `/${path}`
      const toPath = to.path.startsWith('/') ? to.path : `/${to.path}`
      return toPath === cleanPath || toPath.startsWith(cleanPath + '/')
    })
    
    console.log('[权限检查] 是否有权限:', hasAccess)
    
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
function getAllAccessiblePaths(menus: any[]): string[] {
  const paths: string[] = []
  
  function traverse(items: any[]) {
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