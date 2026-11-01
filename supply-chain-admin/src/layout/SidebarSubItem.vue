<template>
  <!-- 目录类型（有子菜单）→ 渲染为分组标题 + 子项 -->
  <div v-if="menu.menuType === 'directory' && menu.children && menu.children.length > 0" class="sub-menu-group">
    <div class="sub-menu-group-title">
      <span>{{ menu.menuName }}</span>
    </div>
    <sidebar-sub-item
      v-for="child in menu.children"
      :key="child.id"
      :menu="child"
      :depth="depth + 1"
    />
  </div>

  <!-- 菜单类型（叶子节点）→ 渲染为可点击项 -->
  <div
    v-else-if="menu.menuType === 'menu'"
    class="sub-menu-item"
    :class="{ active: route.path === menu.path }"
    @click="navigateTo(menu.path)"
  >
    <el-icon v-if="menu.icon"><component :is="menu.icon" /></el-icon>
    <span>{{ menu.menuName }}</span>
  </div>
</template>

<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router'

const props = defineProps<{
  menu: {
    id: number
    menuName: string
    menuCode: string
    menuType: string
    path?: string
    icon?: string
    parentId: number
    children?: any[]
  }
  depth: number
}>()

const route = useRoute()
const router = useRouter()

function navigateTo(path?: string) {
  if (path) {
    router.push(path)
  }
}
</script>
