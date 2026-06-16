<template>
  <div class="tags-view">
    <div
      v-for="view in appStore.visitedViews"
      :key="view.path"
      class="tag-item"
      :class="{ active: route.path === view.path }"
      @click="router.push(view.path)"
    >
      <span>{{ view.title }}</span>
      <el-icon
        v-if="view.path !== '/dashboard'"
        class="close-icon"
        size="12"
        @click.stop="handleClose(view)"
      >
        <Close />
      </el-icon>
    </div>
  </div>
</template>

<script setup lang="ts">
import { useRouter, useRoute } from 'vue-router'
import { useAppStore } from '@/store/app'

const router = useRouter()
const route = useRoute()
const appStore = useAppStore()

const handleClose = (view: { path: string; title: string }) => {
  const currentIndex = appStore.visitedViews.findIndex(v => v.path === view.path)
  appStore.removeView(view.path)
  
  if (route.path === view.path) {
    const remaining = appStore.visitedViews
    if (remaining.length > 0) {
      const nextIndex = Math.min(currentIndex, remaining.length - 1)
      router.push(remaining[nextIndex].path)
    } else {
      router.push('/dashboard')
    }
  }
}
</script>

<style scoped>
.tags-view {
  height: 40px;
  background: #fff;
  border-bottom: 1px solid #e5e7eb;
  display: flex;
  align-items: center;
  padding: 0 12px;
  gap: 2px;
  overflow-x: auto;
  flex-shrink: 0;
}
.tag-item {
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 4px 12px;
  border-radius: 4px;
  font-size: 13px;
  cursor: pointer;
  white-space: nowrap;
  &.active {
    background: #1a365d;
    color: #fff;
  }
  &:not(.active) {
    background: transparent;
    color: #1f2937;
    &:hover { background: #f3f4f6; }
  }
}
.close-icon:hover {
  opacity: 0.7;
}
</style>