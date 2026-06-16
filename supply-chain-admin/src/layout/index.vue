<template>
  <div class="layout-container">
    <Sidebar />
    <div class="layout-main" :class="{ collapsed: appStore.sidebarCollapsed }">
      <Navbar />
      <TagsView />
      <div class="layout-content">
        <router-view />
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
}
.layout-main {
  flex: 1;
  margin-left: 220px;
  display: flex;
  flex-direction: column;
  transition: margin-left 0.3s;
  overflow: hidden;
}
.layout-main.collapsed {
  margin-left: 64px;
}
.layout-content {
  flex: 1;
  background: #f0f2f5;
  padding: 24px;
  overflow-y: auto;
}
</style>