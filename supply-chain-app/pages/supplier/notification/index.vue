<template>
  <view class="page">
    <!-- 顶部操作行 -->
    <view class="top-bar">
      <text class="top-hint">{{ messages.length > 0 ? '共 ' + messages.length + ' 条消息' : '消息中心' }}</text>
      <view class="read-all" @tap="markAllRead">
        <text>全部已读</text>
      </view>
    </view>

    <!-- 消息列表 -->
    <scroll-view class="msg-list" scroll-y refresher-enabled :refresher-triggered="isRefreshing"
      @refresherrefresh="onRefresh" @scrolltolower="loadMore" :lower-threshold="100">
      <view v-for="msg in messages" :key="msg.id" class="msg-card" @tap="handleMessageClick(msg)">
        <view class="msg-icon-wrap" :class="getIconTone(msg.notifyType)">
          <image :src="getMsgIcon(msg.notifyType)" mode="aspectFit" />
        </view>
        <view class="msg-body">
          <view class="msg-top">
            <text class="msg-title">{{ msg.title }}</text>
            <text class="msg-time">{{ formatTime(msg.createTime) }}</text>
          </view>
          <text class="msg-text">{{ msg.content }}</text>
        </view>
        <view v-if="msg.isRead === 0" class="unread-dot"></view>
      </view>

      <view v-if="loadingMore" class="list-end"><text>加载中...</text></view>
      <view v-else-if="!hasMore && messages.length > 0 && !loading" class="list-end"><text>没有更多消息了</text></view>
      <EmptyState v-if="messages.length === 0 && !loading" title="暂无消息通知" desc="新的业务消息会在这里提醒您" />

      <view class="bottom-space"></view>
    </scroll-view>

    <CustomTabBar ref="tabBarRef" />
  </view>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import CustomTabBar from '../../../components/CustomTabBar.vue'
import EmptyState from '../../../components/EmptyState.vue'
import { getNotificationList, markNotificationRead, markAllNotificationRead } from '../../../utils/supplier-api'

const tabBarRef = ref(null)
const isRefreshing = ref(false)
const loading = ref(false)
const loadingMore = ref(false)
const messages = ref([])
const pageNum = ref(1)
const pageSize = ref(10)
const hasMore = ref(true)
// 请求序号：切页/刷新时丢弃过期响应
let listSeq = 0

async function fetchMessages(isRefresh = false, isLoadMore = false) {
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

function refreshMessages() {
  fetchMessages(true, false)
}

function loadMore() {
  if (hasMore.value && !loadingMore.value && !loading.value) {
    fetchMessages(false, true)
  }
}

function onRefresh() {
  isRefreshing.value = true
  refreshMessages().finally(() => {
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
    confirmColor: '#3b5bdb'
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
  refreshMessages()
}

onShow(onPageShow)
</script>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  height: 100vh;
  background: #f5f6f8;
  overflow: hidden;
}

/* 顶部操作行 */
.top-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 24rpx 32rpx 20rpx;
}

.top-hint {
  font-size: 24rpx;
  color: #98a2b3;
}

.read-all {
  padding: 10rpx 24rpx;
  background: #ffffff;
  border-radius: 28rpx;
  box-shadow: 0 2rpx 12rpx rgba(17, 24, 39, 0.04);
}

.read-all text {
  font-size: 24rpx;
  color: #3b5bdb;
}

.read-all:active {
  background: #eef3ff;
}

/* 消息列表 */
.msg-list {
  flex: 1;
  height: 0;
  padding: 0 24rpx;
  box-sizing: border-box;
}

.msg-card {
  position: relative;
  display: flex;
  gap: 20rpx;
  background: #ffffff;
  border-radius: 20rpx;
  padding: 28rpx;
  margin-bottom: 20rpx;
  box-shadow: 0 2rpx 12rpx rgba(17, 24, 39, 0.04);
}

.msg-card:active {
  background: #fafbfc;
}

.msg-icon-wrap {
  width: 72rpx;
  height: 72rpx;
  border-radius: 18rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.msg-icon-wrap image {
  width: 38rpx;
  height: 38rpx;
}

.tone-blue { background: #f4f6fb; }
.tone-green { background: #f4f6fb; }
.tone-orange { background: #f4f6fb; }
.tone-gray { background: #f4f6fb; }

.msg-body {
  flex: 1;
  min-width: 0;
}

.msg-top {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 16rpx;
}

.msg-title {
  flex: 1;
  min-width: 0;
  font-size: 28rpx;
  font-weight: 600;
  color: #111827;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.msg-time {
  font-size: 22rpx;
  color: #98a2b3;
  flex-shrink: 0;
}

.msg-text {
  display: block;
  margin-top: 10rpx;
  font-size: 25rpx;
  color: #6b7280;
  line-height: 1.6;
  overflow: hidden;
  text-overflow: ellipsis;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

/* 未读红点 */
.unread-dot {
  position: absolute;
  top: 20rpx;
  right: 20rpx;
  width: 14rpx;
  height: 14rpx;
  border-radius: 50%;
  background: #e5484d;
}

.list-end {
  text-align: center;
  padding: 24rpx 0;
  font-size: 24rpx;
  color: #98a2b3;
}

.bottom-space {
  height: calc(140rpx + env(safe-area-inset-bottom));
}
</style>
