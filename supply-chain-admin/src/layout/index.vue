<template>
  <div class="layout-container">
    <Sidebar />
    <div
      class="layout-main"
      :class="{ collapsed: appStore.sidebarCollapsed, 'has-sub': appStore.sidebarHasSub }"
    >
      <Navbar />
      <TagsView />
      <div class="layout-content">
        <router-view v-slot="{ Component }" :key="appStore.reloadKey">
          <keep-alive :include="['ProductIndex']">
            <component :is="Component" />
          </keep-alive>
        </router-view>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { useAppStore } from '@/store/app'
import Sidebar from './Sidebar.vue'
import Navbar from './Navbar.vue'
import TagsView from './TagsView.vue'

const appStore = useAppStore()
</script>

<style scoped>
.layout-container {
  display: flex;
  height: 100vh;
  overflow: hidden;
  background: #f1f3f6;
}
.layout-main {
  flex: 1;
  /* 默认只有一级图标列的宽度；二级面板出现时才加宽。
     宽度值需与 Sidebar.vue 的 .sidebar / .sidebar.has-sub 保持一致 */
  margin-left: 84px;
  display: flex;
  flex-direction: column;
  transition: margin-left 0.28s cubic-bezier(0.4, 0, 0.2, 1);
  overflow: hidden;
  min-width: 0;
}
.layout-main.has-sub {
  margin-left: 264px;
}
.layout-main.collapsed {
  margin-left: 72px;
}
.layout-content {
  flex: 1;
  width: 100%;
  /* 不设 max-width：后台表格列多，宽屏下应撑满主区，避免两侧出现大片留白 */
  padding: 20px 24px 28px;
  overflow-y: auto;
  position: relative;
}
</style>