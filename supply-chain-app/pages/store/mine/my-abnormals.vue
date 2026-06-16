<template>
  <view class="my-abnormals">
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

    <!-- 筛选栏 -->
    <view class="filter-bar">
      <picker :value="statusIndex" :range="statusOptions" range-key="label" @change="onStatusChange">
        <view class="picker">{{ currentStatus === null ? '全部状态' : statusOptions[statusIndex].label }}</view>
      </picker>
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
            <text class="value desc">{{ item.description }}</text>
          </view>
          <view class="info-row">
            <text class="label">提交时间：</text>
            <text class="value">{{ formatTime(item.createTime) }}</text>
          </view>

          <!-- 供应商响应 -->
          <view v-if="item.supplierResponse" class="response-section">
            <view class="response-label">供应商回复：</view>
            <view class="response-text">{{ item.supplierResponse }}</view>
          </view>
        </view>

        <view class="item-footer">
          <text class="action-hint">查看详情</text>
        </view>
      </view>

      <!-- 加载更多提示 -->
      <view v-if="loadingMore" class="load-more-tip">
        <text>加载中...</text>
      </view>
      <view v-else-if="!hasMore && abnormalList.length > 0" class="load-more-tip">
        <text>没有更多了</text>
      </view>
    </scroll-view>
  </view>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { getStoreAbnormalList, getStoreAbnormalStats } from '@/utils/store-api.js'
import { getDictItems, getDictLabel } from '../../../utils/dict'

const loading = ref(false)
const loadingMore = ref(false)
const abnormalList = ref([])
const pageNum = ref(1)
const pageSize = ref(10)
const total = ref(0)
const hasMore = ref(true)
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

const getDictLabelStr = (categoryCode, value) => {
  return getDictLabel(categoryCode, value, value)
}

const formatTime = (time) => {
  if (!time) return ''
  // iOS 兼容处理
  return time.replace('T', ' ').substring(0, 16)
}

/**
 * 加载异常列表
 * @param {boolean} isLoadMore - 是否为加载更多
 */
const loadData = async (isLoadMore = false) => {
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

    const res = await getStoreAbnormalList(params)

    if (res.code === 200 && res.data) {
      const records = res.data.records || []
      const totalCount = res.data.total || 0

      if (isLoadMore) {
        abnormalList.value = [...abnormalList.value, ...records]
      } else {
        abnormalList.value = records
      }

      total.value = totalCount
      hasMore.value = abnormalList.value.length < total.value

      // 只有在非加载更多模式下才递增页码（加载更多时已在调用前递增）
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
const loadMore = () => {
  if (hasMore.value && !loadingMore.value && !loading.value) {
    pageNum.value++
    loadData(true)
  }
}

/**
 * 加载统计数据
 */
const loadStats = async () => {
  try {
    const res = await getStoreAbnormalStats()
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
const filterByStatus = (status) => {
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
const onStatusChange = (e) => {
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
 * 跳转详情
 */
const goToDetail = (id) => {
  uni.navigateTo({
    url: `/pages/store/mine/abnormal-detail?id=${id}`
  })
}

// 页面加载时调用
onMounted(() => {
  loadData(false)
  loadStats()
})
</script>

<style scoped>
.my-abnormals {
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

.filter-bar {
  padding: 20rpx 24rpx;
  background: white;
  margin-top: 2rpx;
}

.picker {
  padding: 16rpx 24rpx;
  background: #f3f4f6;
  border-radius: 12rpx;
  font-size: 28rpx;
  color: #1f2937;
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

.value.desc {
  overflow: hidden;
  text-overflow: ellipsis;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

.response-section {
  margin-top: 20rpx;
  padding: 20rpx;
  background: #eff6ff;
  border-radius: 12rpx;
}

.response-label {
  font-size: 24rpx;
  color: #1a365d;
  margin-bottom: 10rpx;
}

.response-text {
  font-size: 26rpx;
  color: #1f2937;
  line-height: 1.6;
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