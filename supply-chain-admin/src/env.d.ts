/// <reference types="vite/client" />

export {}

declare module 'vue-router' {
  interface RouteMeta {
    title?: string
    icon?: string
    menuId?: number
    menuCode?: string
    hidden?: boolean
    [key: string]: unknown
  }
}
