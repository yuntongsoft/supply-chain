import type { App, Directive } from 'vue'
import { useUserStore } from '@/store/user'

/**
 * 按钮权限指令
 * 支持 v-permission（任一）与 v-permission.all（全部）。
 * 一次点击会连续调用多个接口的按钮用 .all，否则缺少后续权限时按钮仍显示，点击后中途 403。
 */
const permissionDirective: Directive = {
  mounted(el, binding) {
    const userStore = useUserStore()
    const { value } = binding

    if (!value) {
      return
    }

    const requiredPermissions = Array.isArray(value) ? value : [value]

    const hasPermission = binding.modifiers.all
      ? requiredPermissions.every((perm: string) => userStore.hasPermission(perm))
      : requiredPermissions.some((perm: string) => userStore.hasPermission(perm))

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
