import type { RouteRecordRaw } from 'vue-router'

/**
 * 菜单项接口
 */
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

/**
 * 静态路由（不需要权限控制的路由）
 */
export const staticRoutes: RouteRecordRaw[] = [
  {
    path: '/login',
    component: () => import('@/views/login/index.vue'),
    meta: { title: '登录', hidden: true },
  },
  {
    path: '/',
    name: 'Layout',  // ⭐ 添加 name，方便后续添加子路由
    component: () => import('@/layout/index.vue'),
    redirect: '/dashboard',
    children: [
      // 数据看板 - 始终保留，不需要权限
      { 
        path: 'dashboard', 
        component: () => import('@/views/dashboard/index.vue'), 
        meta: { title: '数据看板', icon: 'DataAnalysis' } 
      },
      // 个人中心 - 不需要权限
      {
        path: 'profile',
        component: () => import('@/views/profile/index.vue'),
        meta: { title: '个人中心', hidden: true },
      },
      // 门店详情
      {
        path: 'store/detail/:id',
        component: () => import('@/views/store/detail.vue'),
        meta: { title: '门店详情', hidden: true },
      },
      //供应商详情
      {
        path: 'supplier/detail/:id',
        component: () => import('@/views/supplier/detail.vue'),
        meta: { title: '供应商详情', hidden: true },
      },
      // 403 错误页面
      {
        path: '403',
        component: () => import('@/views/error/403.vue'),
        meta: { title: '无权限', hidden: true },
      },
      // 404 错误页面
      {
        path: '404',
        component: () => import('@/views/error/404.vue'),
        meta: { title: '页面不存在', hidden: true },
      },
    ],
  },
  // 通配符路由 - 必须放在最后
  {
    path: '/:pathMatch(.*)*',
    redirect: '/404',
    meta: { hidden: true },
  },
]

/**
 * 预加载所有视图组件（Vite 要求在编译时确定导入范围）
 */
const modules = import.meta.glob('@/views/**/*.vue')

/**
 * 动态加载组件
 * 根据后端返回的 component 字段动态导入组件
 * @param componentPath 组件路径（如：purchase-request/index）
 * @returns 组件或 null
 */
function loadComponent(componentPath: string) {
  if (!componentPath) {
    return null
  }
  
  // 构建完整路径（Vite 使用 /src 作为根路径）
  const fullPath = `/src/views/${componentPath}.vue`
  
  // 查找匹配的模块
  const module = modules[fullPath]
  
  if (module) {
    return module
  } else {
    console.warn(`[路由] 组件不存在: ${componentPath}，完整路径: ${fullPath}`)
    return null
  }
}

/**
 * 根据菜单树动态生成路由
 * @param menus 用户菜单树
 * @returns 动态路由数组
 */
export function generateDynamicRoutes(menus: MenuItem[]): RouteRecordRaw[] {
  const routes: RouteRecordRaw[] = []
  
  // 遍历菜单树，生成路由
  menus.forEach(menu => {
    // 只处理菜单类型（directory 和 menu），按钮类型不生成路由
    if (menu.menuType === 'button') {
      return
    }
    
    const route = convertMenuToRoute(menu)
    if (route) {
      routes.push(route)
    }
  })
  
  return routes
}

/**
 * 将单个菜单项转换为路由配置
 * @param menu 菜单项
 * @returns 路由配置
 */
function convertMenuToRoute(menu: MenuItem): RouteRecordRaw | null {
  // 如果没有 path，跳过
  if (!menu.path) {
    console.warn(`[路由生成] 菜单 "${menu.menuName}" 没有配置 path`)
    return null
  }
  
  // 构建路由（保持绝对路径）
  const route: RouteRecordRaw = {
    path: menu.path.startsWith('/') ? menu.path : `/${menu.path}`,
    meta: {
      title: menu.menuName,
      icon: menu.icon,
      menuId: menu.id,
      menuCode: menu.menuCode,
    },
  }
  
  // 如果有子菜单，递归处理
  if (menu.children && menu.children.length > 0) {
    route.redirect = menu.children[0].path?.startsWith('/') 
      ? menu.children[0].path 
      : `/${menu.children[0].path}`
    
    route.children = menu.children
      .map(child => convertMenuToRoute(child))
      .filter((r): r is RouteRecordRaw => r !== null)
  } else {
    // 叶子节点，动态加载组件
    const component = loadComponent(menu.component)
    if (component) {
      route.component = component
    } else {
      console.warn(`[路由生成] 菜单 "${menu.menuName}" (${menu.path}) 没有配置 component 或加载失败`)
      return null
    }
  }
  
  return route
}

/**
 * 获取所有需要添加的动态路由
 * @param menus 用户菜单树
 * @returns 完整的路由配置（包含在 layout 的 children 中）
 */
export function getDynamicRoutes(menus: MenuItem[]): RouteRecordRaw[] {
  const dynamicRoutes = generateDynamicRoutes(menus)
  
  // 将所有动态路由添加到 layout 的 children 中
  return dynamicRoutes
}

/**
 * 判断是否有某个按钮权限
 * @param permission 权限标识
 * @param permissions 用户权限列表
 * @returns 是否有权限
 */
export function hasPermission(permission: string, permissions: string[]): boolean {
  return permissions.includes(permission)
}

/**
 * 判断是否有任意一个权限
 * @param perms 权限标识数组
 * @param permissions 用户权限列表
 * @returns 是否有权限
 */
export function hasAnyPermission(perms: string[], permissions: string[]): boolean {
  return perms.some(p => permissions.includes(p))
}

/**
 * 判断是否有所有权限
 * @param perms 权限标识数组
 * @param permissions 用户权限列表
 * @returns 是否有权限
 */
export function hasAllPermissions(perms: string[], permissions: string[]): boolean {
  return perms.every(p => permissions.includes(p))
}
