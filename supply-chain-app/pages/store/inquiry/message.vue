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
        <view class="msg-icon-wrap" :class="getIconTone(msg.notifyType)">
          <image class="msg-icon-img" :src="getMsgIcon(msg.notifyType)" mode="aspectFit" />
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
      <EmptyState v-if="messages.length === 0 && !loading" title="暂无消息通知" />
    </scroll-view>

    <!-- 自定义 TabBar -->
    <CustomTabBar ref="tabBarRef" />
  </view>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import CustomTabBar from '../../../components/CustomTabBar.vue'
import EmptyState from '../../../components/EmptyState.vue'
import { getNotificationList, markNotificationRead, markAllNotificationRead } from '../../../utils/store-api'

const tabBarRef = ref(null)
const isRefreshing = ref(false)
const loading = ref(false)
const loadingMore = ref(false)
const messages = ref([])
const pageNum = ref(1)
const pageSize = ref(10)
const hasMore = ref(true)
// 请求序号：刷新/加载更多并发时丢弃过期响应
let listSeq = 0

/**
 * 获取消息列表
 * @param {boolean} isLoadMore - 是否为加载更多
 */
async function fetchMessages(isLoadMore = false) {
  if (isLoadMore) {
    if (loadingMore.value || !hasMore.value) return
    loadingMore.value = true
  } else {
    loading.value = true
    hasMore.value = true
  }

  const seq = ++listSeq
  const requestPage = isLoadMore ? pageNum.value + 1 : 1

  try {
    const params = {
      pageNum: requestPage,
      pageSize: pageSize.value
    }
    const res = await getNotificationList(params)

    if (seq !== listSeq) return

    if (res.code === 200 && res.data) {
      const records = res.data.records || []
      const total = res.data.total || 0
      
      if (isLoadMore) {
        messages.value = [...messages.value, ...records]
      } else {
        messages.value = records
      }
      
      pageNum.value = requestPage
      hasMore.value = messages.value.length < total
    } else {
      if (!isLoadMore) messages.value = []
      hasMore.value = false
    }
  } catch (e) {
    if (seq !== listSeq) return
    console.error('获取消息失败', e)
    // request 层已弹后端 msg，这里只兜本地异常；保留 hasMore 以便重试
    if (!e || !e.code) uni.showToast({ title: '加载失败', icon: 'none' })
  } finally {
    if (isLoadMore) {
      loadingMore.value = false
    } else if (seq === listSeq) {
      loading.value = false
    }
  }
}

/**
 * 加载更多
 */
function loadMore() {
  if (hasMore.value && !loadingMore.value && !loading.value) {
    fetchMessages(true)
  }
}

/**
 * 下拉刷新
 */
function onRefresh() {
  isRefreshing.value = true
  fetchMessages(false).finally(() => {
    isRefreshing.value = false
    uni.showToast({ title: '刷新成功', icon: 'success' })
  })
}

function getMsgIcon(type) {
  const map = {
    PURCHASE_REQUEST: '/static/icon/fenjian.png',
    INQUIRY: '/static/icon/daibaojia.png',
    PURCHASE_ORDER: '/static/icon/peihuowancheng.png',
    SYSTEM: '/static/icon/xiaoxitongzhi_1.png'
  }
  return map[type] || '/static/icon/xiaoxitongzhi_1.png'
}

function getIconTone(type) {
  const map = {
    PURCHASE_REQUEST: 'tone-blue',
    INQUIRY: 'tone-green',
    PURCHASE_ORDER: 'tone-orange',
    SYSTEM: 'tone-gray'
  }
  return map[type] || 'tone-gray'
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
      msg.isRead = 1
    })
    uni.showToast({ title: '全部已读', icon: 'success' })
  } catch (e) {
    console.error('全部已读失败', e)
    // request 层已弹后端 msg，这里只兜本地异常
    if (!e || !e.code) uni.showToast({ title: '操作失败', icon: 'none' })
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
  fetchMessages(false)
})

function onPageShow() {
  if (tabBarRef.value) {
    tabBarRef.value.onPageShow()
  }
  // 页面显示时刷新列表
  fetchMessages(false)
}

onShow(onPageShow)
</script>

<style scoped>
.message-page {
  min-height: 100vh;
  background-color: #f5f6f8;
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
  box-sizing: border-box;
  width: 100%;
}

.nav-title {
  font-size: 32rpx;
  font-weight: 700;
  color: #1f2937;
}

.read-all {
  font-size: 25rpx;
  color: #3b5bdb;
  font-weight: 500;
  flex-shrink: 0;
}

.message-list {
  height: calc(100vh - 132rpx);
  padding: 20rpx 24rpx;
  box-sizing: border-box;
  width: 100%;
}

.message-card {
  background-color: #ffffff;
  border-radius: 24rpx;
  padding: 26rpx 28rpx;
  margin-bottom: 20rpx;
  display: flex;
  gap: 20rpx;
  align-items: flex-start;
  box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.05);
  position: relative;
  box-sizing: border-box;
  width: 100%;
}

.message-card.unread {
  background-color: #fdfdff;
}

.msg-icon-wrap {
  width: 72rpx;
  height: 72rpx;
  border-radius: 20rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.msg-icon-img {
  width: 36rpx;
  height: 36rpx;
}

.tone-blue { background: #e8edff; }
.tone-green { background: #e9f9f1; }
.tone-orange { background: #fff4e5; }
.tone-gray { background: #f2f4f8; }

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
  font-size: 27rpx;
  font-weight: 600;
  color: #1f2937;
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.msg-time {
  font-size: 22rpx;
  color: #9aa3b2;
  flex-shrink: 0;
  margin-left: 16rpx;
}

.msg-body {
  font-size: 25rpx;
  color: #4b5563;
  line-height: 1.6;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.unread-dot {
  position: absolute;
  top: 30rpx;
  right: 28rpx;
  width: 14rpx;
  height: 14rpx;
  border-radius: 50%;
  background-color: #e5484d;
  flex-shrink: 0;
}

/* 加载更多提示 */
.load-more-tip {
  text-align: center;
  padding: 24rpx 0;
  font-size: 24rpx;
  color: #9aa3b2;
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
  font-size: 27rpx;
  color: #8a94a6;
}
</style>