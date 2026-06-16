<template>
  <div class="sidebar" :class="{ collapsed: appStore.sidebarCollapsed }">
    <div class="logo">
      <span class="logo-icon">SCM</span>
      <span v-show="!appStore.sidebarCollapsed" class="logo-text">供应链协同平台</span>
    </div>
    <el-menu
      :default-active="route.path"
      :collapse="appStore.sidebarCollapsed"
      background-color="#1a365d"
      text-color="#ffffff"
      active-text-color="#ffffff"
      router
      unique-opened
      @select="handleSelect"
    >
      <!-- 数据看板 - 始终显示 -->
      <el-menu-item index="/dashboard">
        <el-icon><DataAnalysis /></el-icon>
        <template #title>数据看板</template>
      </el-menu-item>
      
      <!-- 动态菜单 -->
      <template v-for="menu in userStore.menus" :key="menu.id">
        <!-- 目录类型（有子菜单） -->
        <el-sub-menu v-if="menu.menuType === 'directory' && menu.children && menu.children.length > 0" :index="menu.path">
          <template #title>
            <el-icon v-if="menu.icon"><component :is="menu.icon" /></el-icon>
            <span>{{ menu.menuName }}</span>
          </template>
          <el-menu-item 
            v-for="child in menu.children" 
            :key="child.id"
            :index="child.path"
          >
            <el-icon v-if="child.icon"><component :is="child.icon" /></el-icon>
            <template #title>{{ child.menuName }}</template>
          </el-menu-item>
        </el-sub-menu>
        
        <!-- 菜单类型（无子菜单） -->
        <el-menu-item v-else-if="menu.menuType === 'menu'" :index="menu.path">
          <el-icon v-if="menu.icon"><component :is="menu.icon" /></el-icon>
          <template #title>{{ menu.menuName }}</template>
        </el-menu-item>
      </template>
    </el-menu>
  </div>
</template>

<script setup lang="ts">
import { useRoute } from 'vue-router'
import { useAppStore } from '@/store/app'
import { useUserStore } from '@/store/user'

const route = useRoute()
const appStore = useAppStore()
const userStore = useUserStore()

const handleSelect = () => {
  // handled by router
}
</script>

<style scoped>
.sidebar {
  position: fixed;
  left: 0;
  top: 0;
  bottom: 0;
  width: 220px;
  background: #1a365d;
  z-index: 100;
  transition: width 0.3s;
  overflow-y: auto;
  overflow-x: hidden;
}
.sidebar.collapsed {
  width: 64px;
}
.sidebar::-webkit-scrollbar {
  width: 4px;
}
.sidebar::-webkit-scrollbar-thumb {
  background: rgba(255,255,255,0.2);
  border-radius: 2px;
}
.logo {
  height: 60px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  border-bottom: 1px solid #153057;
}
.logo-icon {
  width: 36px;
  height: 36px;
  background: #2b6cb0;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  font-weight: 700;
  font-size: 12px;
  flex-shrink: 0;
}
.logo-text {
  color: #fff;
  font-size: 16px;
  font-weight: 600;
  white-space: nowrap;
}
.el-menu {
  border-right: none;
}
.el-menu-item:hover, .el-sub-menu__title:hover {
  background-color: #2c5282 !important;
}
.el-menu-item.is-active {
  background-color: #2b6cb0 !important;
}
:deep(.el-sub-menu .el-menu) {
  background-color: #153057 !important;
}
:deep(.el-sub-menu .el-menu .el-menu-item) {
  background-color: #153057 !important;
}
:deep(.el-sub-menu .el-menu .el-menu-item:hover) {
  background-color: #2c5282 !important;
}
:deep(.el-sub-menu .el-menu .el-menu-item.is-active) {
  background-color: #2b6cb0 !important;
}
</style>