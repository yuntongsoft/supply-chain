<template>
  <view class="message-page">
    <!-- 顶部导航 -->
    <view class="nav-header">
      <text class="nav-title">消息通知</text>
      <text class="read-all" @tap="markAllRead">全部已读</text>
    </view>

    <!-- 消息列表 -->
    <scroll-view
        class="message-list"
        scroll-y
        refresher-enabled
        :refresher-triggered="isRefreshing"
        @refresherrefresh="onRefresh"
        @scrolltolower="loadMore"
        :lower-threshold="100"
    >
      <view
          v-for="msg in messages"
          :key="msg.id"
          class="message-card"
          :class="{ unread: msg.isRead === 0 }"
          @tap="handleMessageClick(msg)"
      >
        <!-- 图标 -->
        <view class="msg-icon-wrap" :style="getMsgIconBg(msg.notifyType)">
          <text class="msg-icon">{{ getMsgIcon(msg.notifyType) }}</text>
        </view>

        <!-- 内容 -->
        <view class="msg-content">
          <view class="msg-header">
            <text class="msg-title">{{ msg.title }}</text>
            <text class="msg-time">{{ formatTime(msg.createTime) }}</text>
          </view>
          <text class="msg-body">{{ msg.content }}</text>
        </view>

        <!-- 未读红点 -->
        <view v-if="msg.isRead === 0" class="unread-dot"></view>
      </view>

      <!-- 加载更多提示 -->
      <view v-if="loadingMore" class="load-more-tip">
        <text>加载中...</text>
      </view>
      <view v-else-if="!hasMore && messages.length > 0 && !loading" class="load-more-tip">
        <text>没有更多消息了</text>
      </view>

      <!-- 空状态 -->
      <view v-if="messages.length === 0 && !loading" class="empty-state">
        <text class="empty-icon">🔔</text>
        <text class="empty-text">暂无消息通知</text>
      </view>
    </scroll-view>

    <!-- 自定义 TabBar -->
    <CustomTabBar ref="tabBarRef" />
  </view>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import CustomTabBar from '../../../components/CustomTabBar.vue'
import { getNotificationList, markNotificationRead, markAllNotificationRead } from '../../../utils/supplier-api'

const tabBarRef = ref(null)
const isRefreshing = ref(false)
const loading = ref(false)
const loadingMore = ref(false)
const messages = ref([])
const pageNum = ref(1)
const pageSize = ref(10)
const hasMore = ref(true)

/**
 * 获取消息列表
 * @param {boolean} isRefresh - 是否为刷新
 * @param {boolean} isLoadMore - 是否为加载更多
 */
async function fetchMessages(isRefresh = false, isLoadMore = false) {
  if (isRefresh) {
    if (loading.value) return
    loading.value = true
    pageNum.value = 1
    hasMore.value = true
  } else if (isLoadMore) {
    if (loadingMore.value || !hasMore.value) return
    loadingMore.value = true
  }

  try {
    const params = {
      pageNum: pageNum.value,
      pageSize: pageSize.value
    }
    const res = await getNotificationList(params)
    
    if (res.code === 200 && res.data) {
      const records = res.data.records || []
      const total = res.data.total || 0
      
      if (isLoadMore) {
        messages.value = [...messages.value, ...records]
      } else {
        messages.value = records
      }
      
      hasMore.value = messages.value.length < total
      
      // 只有在非加载更多模式下才递增页码
      if (hasMore.value && !isLoadMore && !isRefresh) {
        pageNum.value++
      }
    } else {
      if (!isLoadMore) messages.value = []
      hasMore.value = false
    }
  } catch (e) {
    console.error('获取消息失败', e)
    hasMore.value = false
    uni.showToast({ title: '加载失败', icon: 'none' })
  } finally {
    if (isRefresh) {
      loading.value = false
    } else if (isLoadMore) {
      loadingMore.value = false
    }
  }
}

/**
 * 刷新列表
 */
function refreshMessages() {
  fetchMessages(true, false)
}

/**
 * 加载更多
 */
function loadMore() {
  if (hasMore.value && !loadingMore.value && !loading.value) {
    pageNum.value++
    fetchMessages(false, true)
  }
}

/**
 * 下拉刷新
 */
function onRefresh() {
  isRefreshing.value = true
  refreshMessages().finally(() => {
    isRefreshing.value = false
    uni.showToast({ title: '刷新成功', icon: 'success' })
  })
}

function getMsgIcon(type) {
  const map = {
    PURCHASE_REQUEST: '📝',
    INQUIRY: '💰',
    PURCHASE_ORDER: '📦',
    SYSTEM: '📢'
  }
  return map[type] || '🔔'
}

function getMsgIconBg(type) {
  const map = {
    PURCHASE_REQUEST: 'background-color: #eff6ff; color: #3b82f6;',
    INQUIRY: 'background-color: #ecfdf5; color: #059669;',
    PURCHASE_ORDER: 'background-color: #fef3c7; color: #d97706;',
    SYSTEM: 'background-color: #f3f4f6; color: #6b7280;'
  }
  return map[type] || 'background-color: #f3f4f6; color: #6b7280;'
}

async function handleMessageClick(msg) {
  try {
    await markNotificationRead(msg.id)
    msg.isRead = 1
  } catch (e) {
    console.error('标记已读失败', e)
  }

  uni.showModal({
    title: msg.title,
    content: msg.content,
    showCancel: false,
    confirmText: '知道了',
    confirmColor: '#3b82f6'
  })
}

async function markAllRead() {
  try {
    await markAllNotificationRead()
    messages.value.forEach(msg => {
      msg.isRead = '1'
    })
    uni.showToast({ title: '全部已读', icon: 'success' })
  } catch (e) {
    console.error('全部已读失败', e)
    uni.showToast({ title: '操作失败', icon: 'none' })
  }
}

// iOS 兼容的日期格式化
function formatTime(dateStr) {
  if (!dateStr) return ''
  
  // iOS 兼容：将 "yyyy-MM-dd HH:mm:ss" 转换为 "yyyy/MM/dd HH:mm:ss"
  let str = dateStr
  if (str.includes('-')) {
    str = str.replace(/-/g, '/')
  }
  const date = new Date(str)
  
  // 检查日期是否有效
  if (isNaN(date.getTime())) {
    console.error('无效日期格式:', dateStr)
    return dateStr
  }
  
  const now = new Date()
  const diff = now.getTime() - date.getTime()
  const days = Math.floor(diff / (1000 * 60 * 60 * 24))

  if (days === 0) {
    const hours = date.getHours().toString().padStart(2, '0')
    const minutes = date.getMinutes().toString().padStart(2, '0')
    return `${hours}:${minutes}`
  } else if (days === 1) {
    return '昨天'
  } else if (days < 7) {
    return days + '天前'
  } else {
    const month = (date.getMonth() + 1).toString().padStart(2, '0')
    const day = date.getDate().toString().padStart(2, '0')
    return `${month}-${day}`
  }
}

onMounted(() => {
  if (tabBarRef.value) {
    tabBarRef.value.onPageShow()
  }
  refreshMessages()
})

function onPageShow() {
  if (tabBarRef.value) {
    tabBarRef.value.onPageShow()
  }
  // 页面显示时刷新列表
  refreshMessages()
}

onShow(onPageShow)
</script>

<style scoped>
.message-page {
  min-height: 100vh;
  background-color: #f9fafb;
  padding-bottom: 40rpx;
  box-sizing: border-box;
  width: 100%;
}

.nav-header {
  background-color: #ffffff;
  padding: 24rpx 32rpx;
  display: flex;
  justify-content: space-between;
  align-items: center;
  box-shadow: 0 2rpx 8rpx rgba(0, 0, 0, 0.05);
  box-sizing: border-box;
  width: 100%;
}

.nav-title {
  font-size: 36rpx;
  font-weight: bold;
  color: #1f2937;
}

.read-all {
  font-size: 26rpx;
  color: #3b82f6;
  font-weight: 500;
  flex-shrink: 0;
}

.message-list {
  height: calc(100vh - 200rpx);
  padding: 24rpx 32rpx;
  box-sizing: border-box;
  width: 100%;
}

.message-card {
  background-color: #ffffff;
  border-radius: 32rpx;
  padding: 32rpx;
  margin-bottom: 24rpx;
  display: flex;
  gap: 24rpx;
  align-items: flex-start;
  box-shadow: 0 2rpx 8rpx rgba(0, 0, 0, 0.04);
  position: relative;
  box-sizing: border-box;
  width: 100%;
}

.message-card.unread {
  background-color: #ffffff;
  border: 1rpx solid #dbeafe;
}

.msg-icon-wrap {
  width: 80rpx;
  height: 80rpx;
  border-radius: 40rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.msg-icon {
  font-size: 40rpx;
}

.msg-content {
  flex: 1;
  min-width: 0;
}

.msg-header {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  margin-bottom: 12rpx;
}

.msg-title {
  font-size: 28rpx;
  font-weight: bold;
  color: #1f2937;
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.msg-time {
  font-size: 22rpx;
  color: #9ca3af;
  flex-shrink: 0;
  margin-left: 16rpx;
}

.msg-body {
  font-size: 26rpx;
  color: #6b7280;
  line-height: 1.6;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.unread-dot {
  position: absolute;
  top: 32rpx;
  right: 32rpx;
  width: 16rpx;
  height: 16rpx;
  border-radius: 8rpx;
  background-color: #ef4444;
  flex-shrink: 0;
}

/* 加载更多提示 */
.load-more-tip {
  text-align: center;
  padding: 24rpx 0;
  font-size: 24rpx;
  color: #9ca3af;
}

.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 200rpx 0;
}

.empty-icon {
  font-size: 120rpx;
  margin-bottom: 24rpx;
}

.empty-text {
  font-size: 28rpx;
  color: #9ca3af;
}
</style>