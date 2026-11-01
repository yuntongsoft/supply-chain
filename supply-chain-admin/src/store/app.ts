import { defineStore } from 'pinia'

interface ViewItem {
  path: string
  title: string
}

export const useAppStore = defineStore('app', {
  state: () => ({
    sidebarCollapsed: false,
    // 一级菜单有没有二级面板。没有时侧栏要收窄到只剩图标列，
    // 否则右侧会空出一条 180px 的白色竖条，看起来像页面塌了一块
    sidebarHasSub: false,
    visitedViews: [
      { path: '/dashboard', title: '运营看板' }
    ] as ViewItem[],
    reloadKey: 0,
  }),
  actions: {
    toggleSidebar() {
      this.sidebarCollapsed = !this.sidebarCollapsed
    },
    setSidebarHasSub(has: boolean) {
      this.sidebarHasSub = has
    },
    addView(view: ViewItem) {
      if (!this.visitedViews.some(v => v.path === view.path)) {
        this.visitedViews.push(view)
      }
    },
    removeView(path: string) {
      this.visitedViews = this.visitedViews.filter(v => v.path !== path)
    },
    closeOtherViews(path: string) {
      this.visitedViews = this.visitedViews.filter(v => v.path === path || v.path === '/dashboard')
    },
    closeAllViews() {
      this.visitedViews = [{ path: '/dashboard', title: '运营看板' }]
    },
    closeLeftViews(path: string) {
      const idx = this.visitedViews.findIndex(v => v.path === path)
      if (idx > 0) {
        this.visitedViews = this.visitedViews.filter((v, i) => i >= idx || v.path === '/dashboard')
      }
    },
    closeRightViews(path: string) {
      const idx = this.visitedViews.findIndex(v => v.path === path)
      if (idx >= 0) {
        this.visitedViews = this.visitedViews.filter((v, i) => i <= idx)
      }
    },
    reload() {
      this.reloadKey++
    },
  },
})