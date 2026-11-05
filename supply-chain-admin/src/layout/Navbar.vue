<template>
  <div class="navbar">
    <div class="navbar-left">
      <el-tooltip :content="appStore.sidebarCollapsed ? '展开菜单' : '收起菜单'" placement="bottom">
        <div class="icon-btn" @click="appStore.toggleSidebar">
          <el-icon :size="19">
            <Expand v-if="appStore.sidebarCollapsed" />
            <Fold v-else />
          </el-icon>
        </div>
      </el-tooltip>

      <div class="v-divider"></div>

      <el-breadcrumb separator="/">
        <el-breadcrumb-item :to="{ path: '/dashboard' }">首页</el-breadcrumb-item>
        <el-breadcrumb-item v-for="(item, idx) in breadcrumbTrail" :key="idx">
          {{ item }}
        </el-breadcrumb-item>
      </el-breadcrumb>
    </div>

    <div class="navbar-right">
      <el-tooltip content="刷新当前页" placement="bottom">
        <div class="icon-btn" @click="appStore.reload()">
          <el-icon :size="17"><Refresh /></el-icon>
        </div>
      </el-tooltip>

      <el-tooltip :content="isFullscreen ? '退出全屏' : '全屏显示'" placement="bottom">
        <div class="icon-btn" @click="toggleFullscreen">
          <el-icon :size="17"><FullScreen /></el-icon>
        </div>
      </el-tooltip>

      <div class="v-divider"></div>

      <el-dropdown trigger="click" @command="handleCommand">
        <span class="user-chip">
          <el-avatar :size="32" :src="userStore.avatar" class="user-avatar">
            {{ initial }}
          </el-avatar>
          <span class="user-name">{{ userStore.username || '管理员' }}</span>
          <el-icon :size="14" class="user-arrow"><ArrowDown /></el-icon>
        </span>
        <template #dropdown>
          <el-dropdown-menu>
            <el-dropdown-item command="profile">
              <el-icon><User /></el-icon>个人中心
            </el-dropdown-item>
            <el-dropdown-item command="logout" divided>
              <el-icon><SwitchButton /></el-icon>退出登录
            </el-dropdown-item>
          </el-dropdown-menu>
        </template>
      </el-dropdown>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, onMounted, onBeforeUnmount } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAppStore } from '@/store/app'
import { useUserStore } from '@/store/user'
import type { MenuItem } from '@/store/user'
import {
  ArrowDown,
  FullScreen,
  Refresh,
  SwitchButton,
  User
} from '@element-plus/icons-vue'
import { ElMessageBox } from 'element-plus'

const route = useRoute()
const router = useRouter()
const appStore = useAppStore()
const userStore = useUserStore()

// 当前页面标题：优先路由 meta，其次已访问标签
const pageTitle = computed(() => {
  const metaTitle = route.meta?.title as string | undefined
  if (metaTitle) return metaTitle
  const view = appStore.visitedViews.find(v => v.path === route.path)
  return view?.title || ''
})

// 在菜单树中递归查找路径，返回「一级域 → 子域 → 页面」的名称链
function findTrail(menus: MenuItem[], path: string, trail: string[]): string[] | null {
  for (const m of menus || []) {
    if (m.menuType === 'menu' && m.path && m.path === path) {
      return [...trail, m.menuName]
    }
    if (m.children?.length) {
      const nextTrail = m.menuType === 'directory' ? [...trail, m.menuName] : trail
      const hit = findTrail(m.children, path, nextTrail)
      if (hit) return hit
    }
  }
  return null
}

// 面包屑：首页 / 一级域 / … / 页面
const breadcrumbTrail = computed(() => {
  if (route.path === '/dashboard') return []
  const trail = findTrail(userStore.menus || [], route.path, [])
  if (trail && trail.length) return trail
  return pageTitle.value ? [pageTitle.value] : []
})

// 头像兜底：取姓名首字符
const initial = computed(() => (userStore.username || '管').slice(0, 1))

// 全屏切换
const isFullscreen = ref(false)

function syncFullscreenState() {
  isFullscreen.value = !!document.fullscreenElement
}

async function toggleFullscreen() {
  try {
    if (document.fullscreenElement) {
      await document.exitFullscreen()
    } else {
      await document.documentElement.requestFullscreen()
    }
  } catch {
    // 浏览器不允许全屏时静默失败
  }
}

onMounted(() => document.addEventListener('fullscreenchange', syncFullscreenState))
onBeforeUnmount(() => document.removeEventListener('fullscreenchange', syncFullscreenState))

const handleCommand = (cmd: string) => {
  if (cmd === 'profile') {
    router.push('/profile')
  } else if (cmd === 'logout') {
    ElMessageBox.confirm('确定要退出登录吗？', '退出确认', {
      confirmButtonText: '确认退出',
      cancelButtonText: '取消',
      type: 'warning'
    }).then(() => {
      userStore.logout()
    })
  }
}
</script>

<style scoped>
.navbar {
  height: 60px;
  background: #fff;
  border-bottom: 1px solid #e4e7ee;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 20px;
  flex-shrink: 0;
  position: relative;
  z-index: 20;
}

.navbar-left {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.icon-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  border-radius: 8px;
  cursor: pointer;
  color: #5c6679;
  transition: all 0.16s ease;
  flex-shrink: 0;
}

.icon-btn:hover {
  color: #006be6;
  background: #f4f5f7;
}

.icon-btn:active {
  transform: scale(0.96);
}

.v-divider {
  width: 1px;
  height: 18px;
  background: #e0e4eb;
  flex-shrink: 0;
}

:deep(.el-breadcrumb) {
  font-size: 13px;
}

:deep(.el-breadcrumb__inner) {
  color: #8a94a6;
  font-weight: 400;
}

:deep(.el-breadcrumb__inner.is-link:hover) {
  color: #006be6;
}

:deep(.el-breadcrumb__item:last-child .el-breadcrumb__inner) {
  color: #1b2233;
  font-weight: 600;
}

:deep(.el-breadcrumb__separator) {
  color: #c4cbd6;
  margin: 0 8px;
}

.navbar-right {
  display: flex;
  align-items: center;
  gap: 6px;
}

.user-chip {
  display: flex;
  align-items: center;
  gap: 9px;
  cursor: pointer;
  padding: 4px 8px 4px 4px;
  border-radius: 10px;
  transition: background 0.16s ease;
  outline: none;
}

.user-chip:hover {
  background: #f4f5f7;
}

.user-avatar {
  background: linear-gradient(135deg, #4d97ee, #006be6);
  color: #fff;
  font-size: 13px;
  font-weight: 600;
  flex-shrink: 0;
}

.user-name {
  font-size: 13px;
  font-weight: 400;
  color: #1b2233;
  max-width: 120px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.user-arrow {
  color: #8a94a6;
}
</style>
