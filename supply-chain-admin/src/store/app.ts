import { defineStore } from 'pinia'

interface ViewItem {
  path: string
  title: string
}

export const useAppStore = defineStore('app', {
  state: () => ({
    sidebarCollapsed: false,
    visitedViews: [
      { path: '/dashboard', title: '数据看板' }
    ] as ViewItem[],
  }),
  actions: {
    toggleSidebar() {
      this.sidebarCollapsed = !this.sidebarCollapsed
    },
    addView(view: ViewItem) {
      if (!this.visitedViews.some(v => v.path === view.path)) {
        this.visitedViews.push(view)
      }
    },
    removeView(path: string) {
      this.visitedViews = this.visitedViews.filter(v => v.path !== path)
    },
  },
})