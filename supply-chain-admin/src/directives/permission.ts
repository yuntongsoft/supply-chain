import type { App, Directive } from 'vue'
import { useUserStore } from '@/store/user'

/**
 * 按钮权限指令
 * 用法: v-permission="'system:user:add'"
 *      v-permission="['system:user:add', 'system:user:edit']" (任意一个权限即可)
 */
const permissionDirective: Directive = {
  mounted(el, binding) {
    const userStore = useUserStore()
    const { value } = binding
    
    if (!value) {
      return
    }
    
    // 支持单个权限字符串或权限数组
    const requiredPermissions = Array.isArray(value) ? value : [value]
    
    // 检查是否有任意一个权限
    const hasPermission = requiredPermissions.some((perm: string) => 
      userStore.hasPermission(perm)
    )
    
    // 没有权限则移除元素
    if (!hasPermission) {
      el.parentNode?.removeChild(el)
    }
  },
}

/**
 * 注册权限指令
 */
export function setupPermissionDirective(app: App) {
  app.directive('permission', permissionDirective)
}

export default permissionDirective
