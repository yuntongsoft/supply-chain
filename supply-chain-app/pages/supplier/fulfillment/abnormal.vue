<template>
  <view class="abnormal-list">
    <!-- 统计卡片 -->
    <view class="stats-container">
      <view class="stat-card stat-pending" @click="filterByStatus(0)">
        <text class="stat-value">{{ stats.pending }}</text>
        <text class="stat-label">待处理</text>
      </view>
      <view class="stat-card stat-processing" @click="filterByStatus(1)">
        <text class="stat-value">{{ stats.processing }}</text>
        <text class="stat-label">处理中</text>
      </view>
      <view class="stat-card stat-resolved" @click="filterByStatus(2)">
        <text class="stat-value">{{ stats.resolved }}</text>
        <text class="stat-label">已解决</text>
      </view>
    </view>

    <!-- 筛选提示条（当有搜索关键词时显示） -->
    <view v-if="keyword" class="filter-tip">
      <text class="tip-text">正在筛选采购单：{{ keyword }}</text>
      <text class="tip-clear" @click="clearFilter">清除</text>
    </view>

    <!-- 筛选栏 -->
    <view class="filter-bar">
      <picker :value="statusIndex" :range="statusOptions" range-key="label" @change="onStatusChange">
        <view class="picker" :class="{ 'has-value': currentStatus !== null }">
          {{ currentStatus === null ? '全部状态' : statusOptions[statusIndex].label }}
        </view>
      </picker>
      <view class="search-wrapper">
        <image class="search-icon" src="/static/icon/search.png" mode="aspectFill"></image>
        <input
            class="search-input"
            placeholder="搜索采购单号"
            v-model="keyword"
            @confirm="handleSearch"
            @input="handleInput"
            confirm-type="search"
        />
        <text
            v-if="keyword"
            class="clear-icon"
            @click="clearSearch"
        >✕</text>
      </view>
    </view>

    <!-- 异常列表 -->
    <scroll-view scroll-y class="list-scroll" @scrolltolower="loadMore" :lower-threshold="100">
      <view v-if="loading && abnormalList.length === 0" class="loading">加载中...</view>

      <view v-if="!loading && abnormalList.length === 0" class="empty">暂无异常记录</view>

      <view
          v-for="item in abnormalList"
          :key="item.id"
          class="abnormal-item"
          @click="goToDetail(item.id)"
      >
        <view class="item-header">
          <text class="order-no">{{ item.orderNo }}</text>
          <text class="status-tag" :class="'status-' + item.abnormalStatus">
            {{ getDictLabelStr('abnormal_status', item.abnormalStatus) }}
          </text>
        </view>

        <view class="item-body">
          <view class="info-row">
            <text class="label">异常类型：</text>
            <text class="value">{{ getDictLabelStr('abnormal_type', item.abnormalType) }}</text>
          </view>
          <view class="info-row">
            <text class="label">描述：</text>
            <text class="value">{{ item.description }}</text>
          </view>
          <view class="info-row">
            <text class="label">提交时间：</text>
            <text class="value">{{ formatTime(item.createTime) }}</text>
          </view>
        </view>

        <view class="item-footer">
          <text v-if="item.abnormalStatus === '0'" class="action-hint">点击响应</text>
          <text v-else-if="item.abnormalStatus === '1'" class="action-hint">查看详情</text>
        </view>
      </view>

      <!-- 加载更多提示 -->
      <view v-if="loadingMore" class="load-more-tip">
        <text>加载中...</text>
      </view>
      <view v-else-if="!hasMore && abnormalList.length > 0 && !loading" class="load-more-tip">
        <text>没有更多了</text>
      </view>
    </scroll-view>
  </view>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { onLoad, onPullDownRefresh } from '@dcloudio/uni-app'
import { getSupplierAbnormalList, getSupplierAbnormalStats } from '@/utils/supplier-api.js'
import { getDictItems, getDictLabel } from '../../../utils/dict'

const loading = ref(false)
const loadingMore = ref(false)
const abnormalList = ref([])
const pageNum = ref(1)
const pageSize = ref(10)
const total = ref(0)
const hasMore = ref(true)
const keyword = ref('')
const currentStatus = ref(null)
const statusIndex = ref(0)

const statusOptions = [
  { value: null, label: '全部状态' },
  ...getDictItems('abnormal_status').map(item => ({
    value: item.itemValue,
    label: item.itemLabel
  }))
]

const stats = ref({
  pending: 0,
  processing: 0,
  resolved: 0
})

// 防抖定时器
let searchTimer = null

onLoad((options) => {
  if (options.orderNo) {
    keyword.value = options.orderNo
  }

  // 先加载统计数据
  loadStats()

  // 再加载列表数据
  loadData(false)
})

onPullDownRefresh(() => {
  pageNum.value = 1
  hasMore.value = true
  loadData(false).then(() => {
    uni.stopPullDownRefresh()
    uni.showToast({ title: '刷新成功', icon: 'success' })
  })
})

function getDictLabelStr(categoryCode, value) {
  return getDictLabel(categoryCode, value, value)
}

/**
 * 加载异常列表
 * @param {boolean} isLoadMore - 是否为加载更多
 */
async function loadData(isLoadMore = false) {
  if (!isLoadMore) {
    if (loading.value) return
    loading.value = true
    pageNum.value = 1
    hasMore.value = true
  } else {
    if (loadingMore.value || !hasMore.value) return
    loadingMore.value = true
  }

  try {
    // 构建请求参数，过滤掉 null 值
    const params = {
      pageNum: pageNum.value,
      pageSize: pageSize.value
    }

    // 只有当 currentStatus 不为 null 时才添加该参数
    if (currentStatus.value !== null) {
      params.abnormalStatus = currentStatus.value
    }

    // 如果有搜索关键词（包括 orderNo），也添加
    if (keyword.value) {
      params.keyword = keyword.value
    }

    const res = await getSupplierAbnormalList(params)

    if (res.code === 200 && res.data) {
      const records = res.data.records || []
      const totalCount = res.data.total || 0

      if (isLoadMore) {
        abnormalList.value = [...abnormalList.value, ...records]
      } else {
        abnormalList.value = records
      }

      total.value = totalCount
      hasMore.value = abnormalList.value.length < totalCount

      // 只有在非加载更多模式下才递增页码
      if (hasMore.value && !isLoadMore) {
        pageNum.value++
      }
    }
  } catch (error) {
    console.error('加载异常列表失败:', error)
    uni.showToast({ title: '加载失败', icon: 'none' })
  } finally {
    if (!isLoadMore) {
      loading.value = false
    } else {
      loadingMore.value = false
    }
  }
}

/**
 * 加载更多
 */
function loadMore() {
  if (hasMore.value && !loadingMore.value && !loading.value) {
    pageNum.value++
    loadData(true)
  }
}

/**
 * 加载统计数据
 */
async function loadStats() {
  try {
    const res = await getSupplierAbnormalStats()
    if (res.code === 200 && res.data) {
      stats.value = {
        pending: res.data.pending || 0,
        processing: res.data.processing || 0,
        resolved: res.data.resolved || 0
      }
    }
  } catch (error) {
    console.error('加载统计数据失败:', error)
  }
}

/**
 * 按状态筛选（点击统计卡片）
 */
function filterByStatus(status) {
  if (currentStatus.value === status) return
  currentStatus.value = status
  statusIndex.value = statusOptions.findIndex(opt => opt.value === status)
  pageNum.value = 1
  hasMore.value = true
  loadData(false)
}

/**
 * 筛选器变化
 */
function onStatusChange(e) {
  const newIndex = e.detail.value
  const newStatus = statusOptions[newIndex].value
  if (currentStatus.value === newStatus) return
  statusIndex.value = newIndex
  currentStatus.value = newStatus
  pageNum.value = 1
  hasMore.value = true
  loadData(false)
}

/**
 * 输入框输入事件（带防抖）
 */
function handleInput() {
  if (searchTimer) {
    clearTimeout(searchTimer)
  }

  searchTimer = setTimeout(() => {
    if (keyword.value.trim() === '') {
      clearSearch()
    } else {
      handleSearch()
    }
  }, 500)
}

/**
 * 搜索处理
 */
function handleSearch() {
  const trimmedKeyword = keyword.value.trim()
  if (trimmedKeyword === '') {
    clearSearch()
    return
  }
  keyword.value = trimmedKeyword
  pageNum.value = 1
  hasMore.value = true
  loadData(false)
}

/**
 * 清空搜索框
 */
function clearSearch() {
  keyword.value = ''
  if (searchTimer) {
    clearTimeout(searchTimer)
    searchTimer = null
  }
  pageNum.value = 1
  hasMore.value = true
  loadData(false)
}

/**
 * 清除筛选（给提示条的清除按钮使用）
 */
function clearFilter() {
  clearSearch()
}

/**
 * 跳转详情
 */
function goToDetail(id) {
  uni.navigateTo({
    url: `/pages/supplier/fulfillment/abnormal-detail?id=${id}`
  })
}

/**
 * 格式化时间
 */
function formatTime(time) {
  if (!time) return ''
  // iOS 兼容：将 "yyyy-MM-dd HH:mm:ss" 转换为 "yyyy/MM/dd HH:mm:ss"
  let str = time
  if (str.includes('-')) {
    str = str.replace(/-/g, '/')
  }
  return str.substring(0, 16)
}
</script>

<style scoped>
.abnormal-list {
  min-height: 100vh;
  background-color: #f9fafb;
}

.stats-container {
  display: flex;
  padding: 24rpx;
  background: white;
  gap: 20rpx;
}

.stat-card {
  flex: 1;
  text-align: center;
  padding: 32rpx 20rpx;
  border-radius: 24rpx;
  color: white;
}

/* 统一使用主题色 */
.stat-pending {
  background: linear-gradient(135deg, #1a365d 0%, #2c5282 100%);
}

.stat-processing {
  background: linear-gradient(135deg, #2563eb 0%, #3b82f6 100%);
}

.stat-resolved {
  background: linear-gradient(135deg, #059669 0%, #10b981 100%);
}

.stat-value {
  display: block;
  font-size: 48rpx;
  font-weight: bold;
  margin-bottom: 10rpx;
}

.stat-label {
  display: block;
  font-size: 24rpx;
  opacity: 0.9;
}

/* 筛选提示条 */
.filter-tip {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 16rpx 24rpx;
  background: #eff6ff;
  border-bottom: 1rpx solid #dbeafe;
  animation: slideDown 0.3s ease;
}

@keyframes slideDown {
  from {
    opacity: 0;
    transform: translateY(-10rpx);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

.tip-text {
  font-size: 26rpx;
  color: #1a365d;
  flex: 1;
  word-break: break-all;
}

.tip-clear {
  font-size: 26rpx;
  color: #2563eb;
  padding: 8rpx 16rpx;
  background: white;
  border-radius: 8rpx;
  transition: all 0.2s ease;
}

.tip-clear:active {
  background: #f0f0f0;
  transform: scale(0.95);
}

/* 筛选栏 */
.filter-bar {
  display: flex;
  padding: 20rpx 24rpx;
  background: white;
  margin-top: 2rpx;
  gap: 20rpx;
  align-items: center;
}

.picker {
  flex: 1;
  padding: 16rpx 24rpx;
  background: #f3f4f6;
  border-radius: 12rpx;
  font-size: 28rpx;
  color: #1f2937;
  transition: all 0.3s ease;
  text-align: center;
  line-height: 1.4;
}

.picker.has-value {
  background: #dbeafe;
  color: #1a365d;
  font-weight: 500;
}

/* 搜索框容器 */
.search-wrapper {
  flex: 2;
  position: relative;
  display: flex;
  align-items: center;
  height: 76rpx;
}

.search-icon {
  position: absolute;
  left: 20rpx;
  pointer-events: none;
  z-index: 1;
  width: 35rpx;
  height: 35rpx;
}

.search-input {
  flex: 1;
  height: 76rpx;
  padding: 0 60rpx 0 60rpx;
  background: #f3f4f6;
  border-radius: 12rpx;
  font-size: 28rpx;
  color: #1f2937;
  transition: all 0.3s ease;
  line-height: 76rpx;
  text-align: left;
  vertical-align: middle;
  box-sizing: border-box;
}

.search-input:focus {
  background: #ffffff;
  box-shadow: 0 0 0 2rpx #1a365d20;
  outline: none;
}

/* 清空按钮 */
.clear-icon {
  position: absolute;
  right: 16rpx;
  font-size: 24rpx;
  color: #9ca3af;
  background: #e5e7eb;
  border-radius: 50%;
  width: 40rpx;
  height: 40rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
  cursor: pointer;
  transition: all 0.2s ease;
  text-align: center;
}

.clear-icon:active {
  background: #d1d5db;
  transform: scale(0.95);
}

.list-scroll {
  height: calc(100vh - 340rpx);
  padding: 24rpx;
  box-sizing: border-box;
}

.loading, .empty {
  text-align: center;
  padding: 100rpx 0;
  color: #6b7280;
  font-size: 28rpx;
}

.abnormal-item {
  background: white;
  border-radius: 24rpx;
  padding: 32rpx;
  margin-bottom: 20rpx;
  box-shadow: 0 2rpx 8rpx rgba(0,0,0,0.04);
}

.item-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 20rpx;
  padding-bottom: 20rpx;
  border-bottom: 1rpx solid #f3f4f6;
}

.order-no {
  font-size: 32rpx;
  font-weight: bold;
  color: #1f2937;
}

.status-tag {
  padding: 8rpx 20rpx;
  border-radius: 20rpx;
  font-size: 24rpx;
}

.status-0 {
  background: #fff3e0;
  color: #ff9800;
}

.status-1 {
  background: #dbeafe;
  color: #1a365d;
}

.status-2 {
  background: #d1fae5;
  color: #065f46;
}

.status-3 {
  background: #f3f4f6;
  color: #6b7280;
}

.status-4 {
  background: #fce4ec;
  color: #e91e63;
}

.item-body {
  margin-bottom: 20rpx;
}

.info-row {
  display: flex;
  margin-bottom: 16rpx;
  font-size: 28rpx;
}

.label {
  color: #6b7280;
  min-width: 160rpx;
}

.value {
  color: #1f2937;
  flex: 1;
}

.item-footer {
  text-align: right;
}

.action-hint {
  color: #1a365d;
  font-size: 26rpx;
}

/* 加载更多提示 */
.load-more-tip {
  text-align: center;
  padding: 30rpx 0;
  color: #6b7280;
  font-size: 26rpx;
}
</style>