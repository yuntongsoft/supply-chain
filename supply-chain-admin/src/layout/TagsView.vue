<template>
  <div class="tags-view-container">
    <!-- 左滚动按钮 -->
    <div v-show="showScroll" class="scroll-btn scroll-left" @click="scrollByDir(-1)">
      <el-icon size="14"><ArrowLeft /></el-icon>
    </div>

    <!-- 标签滚动区域 -->
    <div ref="scrollRef" class="tags-scroll" @scroll="checkScroll">
      <div
        v-for="view in appStore.visitedViews"
        :key="view.path"
        class="tag-item"
        :class="{ active: route.path === view.path }"
        @click="router.push(view.path)"
        @contextmenu.prevent="openContextMenu($event, view)"
      >
        <span v-if="route.path === view.path" class="tag-dot" />
        <span class="tag-text">{{ view.title }}</span>
        <el-icon
          v-if="view.path !== '/dashboard'"
          class="tag-close"
          size="12"
          @click.stop="handleClose(view)"
        >
          <Close />
        </el-icon>
      </div>
    </div>

    <!-- 右滚动按钮 -->
    <div v-show="showScroll" class="scroll-btn scroll-right" @click="scrollByDir(1)">
      <el-icon size="14"><ArrowRight /></el-icon>
    </div>

    <!-- 更多操作 -->
    <el-dropdown trigger="click" placement="bottom-end" @command="handleCommand">
      <div class="more-btn">
        <el-icon size="16"><ArrowDown /></el-icon>
      </div>
      <template #dropdown>
        <el-dropdown-menu>
          <el-dropdown-item command="refresh">
            <el-icon><Refresh /></el-icon> 刷新当前
          </el-dropdown-item>
          <el-dropdown-item command="closeOthers" :disabled="appStore.visitedViews.length <= 1">
            <el-icon><CircleClose /></el-icon> 关闭其他
          </el-dropdown-item>
          <el-dropdown-item command="closeLeft" :disabled="isFirst">
            <el-icon><Back /></el-icon> 关闭左侧
          </el-dropdown-item>
          <el-dropdown-item command="closeRight" :disabled="isLast">
            <el-icon><Right /></el-icon> 关闭右侧
          </el-dropdown-item>
          <el-dropdown-item command="closeAll" divided>
            <el-icon><Delete /></el-icon> 关闭全部
          </el-dropdown-item>
        </el-dropdown-menu>
      </template>
    </el-dropdown>

    <!-- 右键上下文菜单 -->
    <transition name="ctx-fade">
      <ul
        v-show="ctxMenu.visible"
        class="context-menu"
        :style="{ left: ctxMenu.x + 'px', top: ctxMenu.y + 'px' }"
        @click.stop
      >
        <li @click="handleCtxAction('refresh')">
          <el-icon><Refresh /></el-icon><span>刷新</span>
        </li>
        <li @click="handleCtxAction('closeOthers')">
          <el-icon><CircleClose /></el-icon><span>关闭其他</span>
        </li>
        <li @click="handleCtxAction('closeLeft')">
          <el-icon><Back /></el-icon><span>关闭左侧</span>
        </li>
        <li @click="handleCtxAction('closeRight')">
          <el-icon><Right /></el-icon><span>关闭右侧</span>
        </li>
        <li class="danger" @click="handleCtxAction('closeAll')">
          <el-icon><Delete /></el-icon><span>关闭全部</span>
        </li>
      </ul>
    </transition>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, onBeforeUnmount, nextTick, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { useAppStore } from '@/store/app'
import {
  ArrowLeft, ArrowRight, ArrowDown, Close, Refresh,
  CircleClose, Back, Right, Delete
} from '@element-plus/icons-vue'

const router = useRouter()
const route = useRoute()
const appStore = useAppStore()

// ---- 滚动控制 ----
const scrollRef = ref<HTMLElement>()
const showScroll = ref(false)
const scrollStep = 200

function checkScroll() {
  const el = scrollRef.value
  if (!el) return
  showScroll.value = el.scrollWidth > el.clientWidth
}

function scrollByDir(dir: number) {
  const el = scrollRef.value
  if (!el) return
  el.scrollBy({ left: dir * scrollStep, behavior: 'smooth' })
}

/** 滚动到当前激活标签 */
function scrollToActive() {
  const el = scrollRef.value
  if (!el) return
  const active = el.querySelector('.tag-item.active') as HTMLElement
  if (active) {
    const left = active.offsetLeft - el.clientWidth / 2 + active.offsetWidth / 2
    el.scrollTo({ left: Math.max(0, left), behavior: 'smooth' })
  }
}

// ---- 关闭标签 ----
function handleClose(view: { path: string; title: string }) {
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

// ---- 更多操作下拉 ----
const isFirst = computed(() => appStore.visitedViews[0]?.path === route.path)
const isLast = computed(() => appStore.visitedViews[appStore.visitedViews.length - 1]?.path === route.path)

function handleCommand(cmd: string) {
  const currentPath = route.path
  switch (cmd) {
    case 'refresh':
      appStore.reload()
      break
    case 'closeOthers':
      appStore.closeOtherViews(currentPath)
      break
    case 'closeLeft':
      appStore.closeLeftViews(currentPath)
      break
    case 'closeRight':
      appStore.closeRightViews(currentPath)
      if (!appStore.visitedViews.some(v => v.path === currentPath)) {
        router.push(currentPath)
      }
      break
    case 'closeAll':
      appStore.closeAllViews()
      router.push('/dashboard')
      break
  }
}

// ---- 右键上下文菜单 ----
const ctxMenu = ref({ visible: false, x: 0, y: 0, path: '' })

function openContextMenu(e: MouseEvent, view: { path: string; title: string }) {
  ctxMenu.value = {
    visible: true,
    x: e.clientX,
    y: e.clientY,
    path: view.path
  }
}

function closeContextMenu() {
  ctxMenu.value.visible = false
}

function handleCtxAction(action: string) {
  const path = ctxMenu.value.path
  closeContextMenu()
  switch (action) {
    case 'refresh':
      router.push(path)
      nextTick(() => appStore.reload())
      break
    case 'closeOthers':
      appStore.closeOtherViews(path)
      router.push(path)
      break
    case 'closeLeft':
      appStore.closeLeftViews(path)
      break
    case 'closeRight':
      appStore.closeRightViews(path)
      if (!appStore.visitedViews.some(v => v.path === route.path)) {
        router.push(path)
      }
      break
    case 'closeAll':
      appStore.closeAllViews()
      router.push('/dashboard')
      break
  }
}

// 点击空白处关闭右键菜单
onMounted(() => {
  document.addEventListener('click', closeContextMenu)
  window.addEventListener('resize', checkScroll)
  nextTick(() => {
    checkScroll()
    scrollToActive()
  })
})

onBeforeUnmount(() => {
  document.removeEventListener('click', closeContextMenu)
  window.removeEventListener('resize', checkScroll)
})

// 路由变化时滚动到激活标签
watch(() => route.path, () => {
  nextTick(() => {
    checkScroll()
    scrollToActive()
  })
})
</script>

<style scoped>
.tags-view-container {
  height: 38px;
  background: #fff;
  border-bottom: 1px solid #e4e7ee;
  display: flex;
  align-items: center;
  flex-shrink: 0;
  position: relative;
  z-index: 10;
}

/* 滚动按钮 */
.scroll-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 26px;
  height: 26px;
  margin: 0 2px;
  border-radius: 6px;
  cursor: pointer;
  color: #8a94a6;
  flex-shrink: 0;
  transition: all 0.16s ease;
}
.scroll-btn:hover {
  color: #006be6;
  background: #f4f5f7;
}
.scroll-left {
  margin-left: 8px;
}
.scroll-right {
  margin-right: 2px;
}

/* 标签滚动区 */
.tags-scroll {
  flex: 1;
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 0 12px;
  overflow-x: auto;
  overflow-y: hidden;
  height: 100%;
  scrollbar-width: none;
}
.tags-scroll::-webkit-scrollbar {
  display: none;
}

/* 单个标签 */
.tag-item {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 30px;
  padding: 0 11px;
  border-radius: 6px;
  font-size: 13px;
  cursor: pointer;
  white-space: nowrap;
  border: 1px solid transparent;
  background: transparent;
  color: #5c6679;
  transition: all 0.16s ease;
  user-select: none;
}
.tag-item:hover {
  color: #5c6679;
  background: #f4f5f7;
}
/* 激活态对齐 Vben：主色 10% 浅底 + 主色文字，不用实色块压视线 */
.tag-item.active {
  background: rgba(0, 107, 230, 0.1);
  color: #006be6;
  font-weight: 600;
}
.tag-item.active:hover {
  background: rgba(0, 107, 230, 0.14);
}

/* 激活小圆点 */
.tag-dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: #006be6;
  flex-shrink: 0;
}

/* 关闭按钮：非激活标签悬停时才显示，减少视觉噪音 */
.tag-close {
  border-radius: 4px;
  padding: 1px;
  transition: all 0.15s;
  flex-shrink: 0;
  opacity: 0;
}
.tag-item:hover .tag-close,
.tag-item.active .tag-close {
  opacity: 0.55;
}
.tag-close:hover {
  opacity: 1;
}
.tag-item.active .tag-close:hover {
  background: rgba(0, 107, 230, 0.16);
}
.tag-item:not(.active) .tag-close:hover {
  background: #e0e4eb;
  color: #f04438;
}

/* 更多按钮 */
.more-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  margin-right: 10px;
  border-radius: 8px;
  cursor: pointer;
  color: #8a94a6;
  flex-shrink: 0;
  transition: all 0.16s ease;
}
.more-btn:hover {
  color: #5c6679;
  background: #f2f4f8;
}

/* 右键上下文菜单 */
.context-menu {
  position: fixed;
  margin: 0;
  padding: 5px;
  list-style: none;
  background: #fff;
  border-radius: 10px;
  box-shadow: 0 16px 32px -8px rgba(16, 24, 40, 0.12), 0 4px 12px -4px rgba(16, 24, 40, 0.06);
  border: 1px solid #e4e7ee;
  z-index: 9999;
  min-width: 136px;
}
.context-menu li {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 7px 11px;
  font-size: 13px;
  color: #5c6679;
  cursor: pointer;
  border-radius: 6px;
  transition: all 0.15s;
}
.context-menu li:hover {
  background: #e8f2fd;
  color: #006be6;
}
.context-menu li.danger:hover {
  background: #feedec;
  color: #f04438;
}
.context-menu li .el-icon {
  font-size: 13px;
}

/* 过渡动画 */
.ctx-fade-enter-active,
.ctx-fade-leave-active {
  transition: opacity 0.15s, transform 0.15s;
}
.ctx-fade-enter-from,
.ctx-fade-leave-to {
  opacity: 0;
  transform: translateY(-4px);
}
</style>
