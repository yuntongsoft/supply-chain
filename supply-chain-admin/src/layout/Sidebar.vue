<template>
  <div class="sidebar" :class="{ collapsed: appStore.sidebarCollapsed, 'has-sub': showSubPanel }">
    <!-- Brand -->
    <div class="logo">
      <div class="logo-mark">
        <img src="@/assets/logo.svg" alt="Logo" class="logo-img" />
      </div>
      <div v-show="showSubPanel" class="logo-text-group">
        <span class="logo-text">采购协同</span>
        <span class="logo-sub">PROCUREMENT OS</span>
      </div>
    </div>

    <div class="menu-container">
      <!-- 一级导航图标列 -->
      <div class="nav-rail">
        <el-tooltip
          v-for="menu in topMenus"
          :key="menu.id"
          :content="menu.menuName"
          placement="right"
          :disabled="!appStore.sidebarCollapsed"
        >
          <div
            class="nav-item"
            :class="{ active: activeTopId === menu.id }"
            @click="handleTopClick(menu)"
          >
            <el-icon :size="20"><component :is="menu.icon" /></el-icon>
            <span v-show="!appStore.sidebarCollapsed" class="nav-label">{{ menu.menuName }}</span>
          </div>
        </el-tooltip>
      </div>

      <!-- 二级菜单面板 -->
      <div class="sub-panel" v-if="showSubPanel">
        <div class="sub-header">{{ activeTopMenu?.menuName }}</div>
        <div class="sub-list">
          <sidebar-sub-item
            v-for="child in activeTopMenu?.children || []"
            :key="child.id"
            :menu="child"
            :depth="0"
          />
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAppStore } from '@/store/app'
import { useUserStore } from '@/store/user'
import type { MenuItem } from '@/store/user'
import SidebarSubItem from './SidebarSubItem.vue'

const route = useRoute()
const router = useRouter()
const appStore = useAppStore()
const userStore = useUserStore()

// ===== 菜单（完全由后端 sys_menu 驱动，按角色过滤，前端不硬编码） =====
const topMenus = computed(() => userStore.menus || [])
const allTopMenus = topMenus

// 当前选中的一级菜单 ID（null = 不显示右栏）
const activeTopId = ref<number | null>(null)

// 当前选中的一级菜单对象（从固定+动态中查找）
const activeTopMenu = computed(() => {
  if (activeTopId.value == null) return null
  return allTopMenus.value.find(m => m.id === activeTopId.value) ?? null
})

// 是否显示右栏。收起态下即使一级菜单有子项也不展开二级面板，
// 所以这里一并判断，让「面板是否可见」只有这一个出口，宽度、主区偏移都跟着它走
const showSubPanel = computed(() => {
  return !appStore.sidebarCollapsed
    && activeTopMenu.value != null
    && activeTopMenu.value.children != null
    && activeTopMenu.value.children.length > 0
})

// 根据路径查找对应的一级菜单（固定 + 动态）
function findTopMenuByPath(path: string): MenuItem | null {
  for (const menu of allTopMenus.value) {
    if (menu.path && path.startsWith(menu.path)) return menu
    if (menu.children && hasPathInChildren(menu, path)) return menu
  }
  return null
}

function hasPathInChildren(item: MenuItem, path: string): boolean {
  if (item.path && item.path === path) return true
  if (item.children) {
    for (const c of item.children) {
      if (hasPathInChildren(c, path)) return true
    }
  }
  return false
}

// 同步当前路由到菜单选中状态
function syncRouteToMenu() {
  const path = route.path
  // 登录/个人中心等独立页面不关联任何菜单
  if (!path || path === '/profile' || path === '/login') {
    activeTopId.value = null
    return
  }
  const matched = findTopMenuByPath(path)
  activeTopId.value = matched ? matched.id : null
}

// 监听路由变化 + 菜单数据加载
watch(() => route.path, syncRouteToMenu, { immediate: true })
watch(() => userStore.menus.length, () => {
  // 菜单数据异步加载完成后，重新同步
  syncRouteToMenu()
})

// 把「有没有二级面板」同步给 layout：主内容区的左偏移要跟侧栏实际宽度对齐，
// 否则没有二级菜单时主区还留着 180px 的空档
watch(showSubPanel, (visible) => appStore.setSidebarHasSub(visible), { immediate: true })

// 点击动态一级菜单
function handleTopClick(menu: MenuItem) {
  if (!menu.children || menu.children.length === 0) {
    // 叶子菜单：不显示右栏，直接跳转
    activeTopId.value = null
    if (menu.path) router.push(menu.path)
  } else if (appStore.sidebarCollapsed) {
    // 收缩模式：直接跳转到第一个叶子菜单
    activeTopId.value = null
    const firstLeaf = findFirstLeaf(menu)
    if (firstLeaf?.path) router.push(firstLeaf.path)
  } else {
    // 展开模式：显示右栏，跳转到第一个子菜单
    activeTopId.value = menu.id
    const firstLeaf = findFirstLeaf(menu)
    if (firstLeaf?.path) router.push(firstLeaf.path)
  }
}

// 查找第一个叶子菜单项
function findFirstLeaf(item: MenuItem): MenuItem {
  if (!item.children || item.children.length === 0) return item
  return findFirstLeaf(item.children[0])
}
</script>

<style scoped>
.sidebar {
  position: fixed;
  left: 0;
  top: 0;
  bottom: 0;
  /* 默认只占一级图标列的宽度；有二级面板时才加宽到 264px。
     一级菜单没有子项时若仍按 264px 排，右侧会空出一条白色竖条 */
  width: 84px;
  background: #fff;
  z-index: 100;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  transition: width 0.28s cubic-bezier(0.4, 0, 0.2, 1);
  border-right: 1px solid #e4e7ee;
}

.sidebar.has-sub {
  width: 264px;
}

.sidebar.collapsed {
  width: 72px;
}

/* ===== Brand ===== */
.logo {
  height: 60px;
  display: flex;
  align-items: center;
  gap: 11px;
  padding: 0 16px;
  flex-shrink: 0;
  position: relative;
  z-index: 1;
  border-bottom: 1px solid #e4e7ee;
}

.logo-mark {
  width: 36px;
  height: 36px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.logo-img {
  width: 36px;
  height: 36px;
  object-fit: contain;
  display: block;
}

.logo-text-group {
  display: flex;
  flex-direction: column;
  gap: 1px;
  overflow: hidden;
}

.logo-text {
  color: #1b2233;
  font-size: 16px;
  font-weight: 600;
  white-space: nowrap;
  letter-spacing: 0.3px;
}

.logo-sub {
  color: #8a94a6;
  font-size: 12px;
  font-weight: 400;
  letter-spacing: 1.4px;
  white-space: nowrap;
}

.collapsed .logo {
  justify-content: center;
  padding: 0;
}

/* 没有二级面板时侧栏只剩图标列宽，标题文字放不下，只居中放 logo */
.sidebar:not(.has-sub) .logo {
  justify-content: center;
  padding: 0;
}

/* ===== 菜单容器 ===== */
.menu-container {
  flex: 1;
  display: flex;
  overflow: hidden;
  position: relative;
  z-index: 1;
}

/* ===== 一级导航列 ===== */
.nav-rail {
  width: 84px;
  flex-shrink: 0;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 12px 8px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 5px;
  background: #f7f8fa;
  /* 与二级面板一条极细分界：浅色下靠色差+细线建立两级层次 */
  border-right: 1px solid #eef0f5;
  /* 底部渐隐，提示可继续滚动 */
  -webkit-mask-image: linear-gradient(180deg, #000 0%, #000 calc(100% - 22px), transparent 100%);
  mask-image: linear-gradient(180deg, #000 0%, #000 calc(100% - 22px), transparent 100%);
}

.collapsed .nav-rail {
  width: 72px;
  padding: 10px 6px;
}

.nav-rail::-webkit-scrollbar {
  width: 0;
}

.nav-item {
  width: 68px;
  padding: 10px 0 9px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  cursor: pointer;
  border-radius: 8px;
  transition: all 0.18s ease;
  color: #5c6679;
  position: relative;
  user-select: none;
}

.collapsed .nav-item {
  width: 60px;
}

.nav-item:hover {
  color: #5c6679;
  background: #f2f4f8;
}

.nav-item.active {
  color: #006be6;
  background: rgba(0, 107, 230, 0.1);
}

.nav-item.active .nav-label {
  font-weight: 600;
}

.nav-label {
  /* 与二级、三级菜单项统一 13px：菜单内不按层级改字号，层级靠缩进与颜色区分 */
  font-size: 13px;
  line-height: 1.4;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 66px;
  text-align: center;
}

/* ===== 二级菜单面板 ===== */
.sub-panel {
  flex: 1;
  overflow-y: auto;
  overflow-x: hidden;
  display: flex;
  flex-direction: column;
  background: #fff;
}

.sub-panel::-webkit-scrollbar {
  width: 3px;
}

.sub-panel::-webkit-scrollbar-thumb {
  background: rgba(16, 24, 40, 0.14);
  border-radius: 2px;
}

.sub-header {
  padding: 16px 16px 8px;
  font-size: 12px;
  font-weight: 600;
  color: #8a94a6;
  letter-spacing: 0.2px;
  flex-shrink: 0;
}

.sub-list {
  flex: 1;
  padding: 0 10px 16px;
}

/* 子菜单项 */
:deep(.sub-menu-item) {
  display: flex;
  align-items: center;
  padding: 8px 10px;
  margin: 1px 0;
  border-radius: 6px;
  cursor: pointer;
  transition: all 0.16s ease;
  color: #5c6679;
  font-size: 13px;
  gap: 9px;
  position: relative;
}

:deep(.sub-menu-item:hover) {
  background: #f2f4f8;
  color: #5c6679;
}

:deep(.sub-menu-item.active) {
  background: rgba(0, 107, 230, 0.1);
  color: #006be6;
  font-weight: 600;
}

:deep(.sub-menu-item .el-icon) {
  font-size: 16px;
  flex-shrink: 0;
  opacity: 0.85;
}

:deep(.sub-menu-group-title) {
  padding: 12px 11px 4px;
  font-size: 12px;
  color: #8a94a6;
  font-weight: 400;
  letter-spacing: 0.2px;
}

:deep(.sub-menu-group .sub-menu-item) {
  padding-left: 28px;
  font-size: 13px;
}

:deep(.sub-menu-group .sub-menu-group .sub-menu-item) {
  padding-left: 42px;
  font-size: 13px;
}
</style>
