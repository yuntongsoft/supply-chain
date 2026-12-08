<template>
  <view class="my-abnormals">
    <!-- 统计卡片：单卡三段，数字为主、色点区分状态，与供应商端异常列表同构 -->
    <view class="stats-bar">
      <view class="stat-item" hover-class="stat-hover" :hover-stay-time="60" @tap="filterByStatus(0)">
        <view class="stat-value-row">
          <text class="stat-dot dot-pending"></text>
          <text class="stat-value">{{ stats.pending }}</text>
        </view>
        <text class="stat-label">待处理</text>
      </view>
      <view class="stat-divider"></view>
      <view class="stat-item" hover-class="stat-hover" :hover-stay-time="60" @tap="filterByStatus(1)">
        <view class="stat-value-row">
          <text class="stat-dot dot-processing"></text>
          <text class="stat-value">{{ stats.processing }}</text>
        </view>
        <text class="stat-label">处理中</text>
      </view>
      <view class="stat-divider"></view>
      <view class="stat-item" hover-class="stat-hover" :hover-stay-time="60" @tap="filterByStatus(2)">
        <view class="stat-value-row">
          <text class="stat-dot dot-resolved"></text>
          <text class="stat-value">{{ stats.resolved }}</text>
        </view>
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
          @tap="goToDetail(item.id)"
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
            <text class="value">{{ getAbnormalTypeLabel(item.abnormalType) }}</text>
          </view>
          <view class="info-row">
            <text class="label">描述：</text>
            <text class="value desc">{{ item.description || '—' }}</text>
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
import { ref } from 'vue'
import { onLoad, onShow } from '@dcloudio/uni-app'
import { getStoreAbnormalList, getStoreAbnormalStats } from '@/utils/store-api.js'
import { getDictItems, getDictLabel } from '../../../utils/dict'
import { getAbnormalTypeLabel } from '../../../utils/abnormal'

const loading = ref(false)
const loadingMore = ref(false)
const abnormalList = ref([])
const pageNum = ref(1)
const pageSize = ref(10)
const total = ref(0)
const hasMore = ref(true)
let listSeq = 0
const currentStatus = ref(null)
const statusIndex = ref(0)

// 与统计卡片、后端分桶一致：0 待处理 / 1 处理中（含已升级）/ 2 已解决（含已关闭）
const statusOptions = [
  { value: null, label: '全部状态' },
  ...getDictItems('abnormal_status')
    .filter(item => ['0', '1', '2'].includes(String(item.itemValue)))
    .map(item => ({
      value: String(item.itemValue),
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
    // 构建请求参数，过滤掉 null 值
    const params = {
      pageNum: requestPage,
      pageSize: pageSize.value
    }

    // 只有当 currentStatus 不为 null 时才添加该参数
    if (currentStatus.value !== null) {
      params.abnormalStatus = currentStatus.value
    }

    const res = await getStoreAbnormalList(params)

    // 忽略被覆盖的旧请求结果（如加载更多期间切换筛选）
    if (seq !== listSeq) return

    if (res.code === 200 && res.data) {
      const records = res.data.records || []
      const totalCount = res.data.total || 0

      if (isLoadMore) {
        abnormalList.value = [...abnormalList.value, ...records]
      } else {
        abnormalList.value = records
      }

      total.value = totalCount
      pageNum.value = requestPage
      hasMore.value = abnormalList.value.length < total.value
    }
  } catch (error) {
    if (seq !== listSeq) return
    console.error('加载异常列表失败:', error)
    // 业务错误已由 request.js 统一 toast，这里只兜网络异常
    if (!error || !error.code) uni.showToast({ title: '加载失败', icon: 'none' })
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
const loadMore = () => {
  if (hasMore.value && !loadingMore.value && !loading.value) {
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
  const target = String(status)
  if (currentStatus.value === target) return
  currentStatus.value = target
  const index = statusOptions.findIndex(opt => opt.value === target)
  statusIndex.value = index >= 0 ? index : 0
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

// 首页「待处理异常」指标落到对应状态：这里只置筛选，列表与统计交给紧随的 onShow
onLoad((options) => {
  const target = options && options.status
  if (target === undefined || target === null || target === '') return
  const index = statusOptions.findIndex(opt => opt.value === String(target))
  if (index < 0) return
  statusIndex.value = index
  currentStatus.value = statusOptions[index].value
})

// 从异常详情返回时也可能有新状态，每次显示都刷新
onShow(() => {
  loadData(false)
  loadStats()
})
</script>

<style scoped>
.my-abnormals {
  min-height: 100vh;
  background-color: #f5f6f8;
}

/* 统计卡片：单卡三段，与供应商端异常列表同构 */
.stats-bar {
  display: flex;
  align-items: center;
  margin: 24rpx 24rpx 0;
  padding: 26rpx 8rpx;
  background-color: #ffffff;
  border-radius: 24rpx;
  box-shadow: 0 4rpx 20rpx rgba(16, 24, 40, 0.05);
}

.stat-item {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 2rpx 0;
}

/* 小程序不支持 :active 伪类，改用 hover-class 才能三端都有按压反馈 */
.stat-hover {
  opacity: 0.6;
}

.stat-divider {
  width: 1rpx;
  height: 56rpx;
  background-color: #eef1f6;
}

.stat-value-row {
  display: flex;
  align-items: center;
  margin-bottom: 8rpx;
}

.stat-value {
  font-size: 44rpx;
  font-weight: 600;
  line-height: 1.1;
  color: #1b2233;
  font-variant-numeric: tabular-nums;
}

.stat-label {
  font-size: 22rpx;
  color: #8a94a6;
}

/* 色点：待处理橙 / 处理中蓝 / 已解决绿，只保留状态语义，不再用渐变底块 */
.stat-dot {
  width: 10rpx;
  height: 10rpx;
  border-radius: 50%;
  flex-shrink: 0;
  /* 用 margin 代替 flex gap：旧版安卓 WebView 不支持 gap */
  margin-right: 10rpx;
}

.dot-pending { background-color: #e6a23c; }
.dot-processing { background-color: #3b5bdb; }
.dot-resolved { background-color: #12b981; }

/* 筛选栏 */
.filter-bar {
  padding: 16rpx 24rpx 8rpx;
}

.picker {
  position: relative;
  display: inline-flex;
  align-items: center;
  padding: 14rpx 56rpx 14rpx 28rpx;
  background: #f2f4f8;
  border-radius: 999rpx;
  font-size: 26rpx;
  font-weight: 500;
  color: #4b5563;
}

.picker::after {
  content: '';
  position: absolute;
  right: 28rpx;
  top: 50%;
  width: 10rpx;
  height: 10rpx;
  border-right: 3rpx solid #8a94a6;
  border-bottom: 3rpx solid #8a94a6;
  transform: translateY(-70%) rotate(45deg);
}

.list-scroll {
  height: calc(100vh - 280rpx);
  padding: 16rpx 24rpx 24rpx;
  box-sizing: border-box;
}

.loading, .empty {
  text-align: center;
  padding: 120rpx 0;
  color: #9aa3b2;
  font-size: 26rpx;
}

.abnormal-item {
  background: #ffffff;
  border-radius: 24rpx;
  padding: 28rpx;
  margin-bottom: 20rpx;
  box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.05);
}

.item-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 18rpx;
  padding-bottom: 18rpx;
  border-bottom: 1rpx solid #f3f5f9;
}

.order-no {
  font-size: 27rpx;
  font-weight: 600;
  color: #1f2937;
  letter-spacing: 0.5rpx;
}

.status-tag {
  padding: 6rpx 20rpx;
  border-radius: 999rpx;
  font-size: 22rpx;
  font-weight: 500;
}

.status-0 {
  background: #fff4e5;
  color: #b45309;
}

.status-1 {
  background: #e8edff;
  color: #3b5bdb;
}

.status-2 {
  background: #e9f9f1;
  color: #0e9f6e;
}

.status-3 {
  background: #f3f4f6;
  color: #8a94a6;
}

.status-4 {
  background: #fdeceb;
  color: #e5484d;
}

.item-body {
  margin-bottom: 18rpx;
}

.info-row {
  display: flex;
  margin-bottom: 14rpx;
  font-size: 25rpx;
  line-height: 1.5;
}

.label {
  color: #8a94a6;
  min-width: 150rpx;
}

.value {
  color: #1f2937;
  flex: 1;
  word-break: break-all;
}

.value.desc {
  overflow: hidden;
  text-overflow: ellipsis;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

.response-section {
  margin-top: 18rpx;
  padding: 20rpx 24rpx;
  background: #f5f7fb;
  border-radius: 18rpx;
}

.response-label {
  font-size: 22rpx;
  color: #8a94a6;
  margin-bottom: 8rpx;
}

.response-text {
  font-size: 25rpx;
  color: #4b5563;
  line-height: 1.6;
}

.item-footer {
  text-align: right;
}

.action-hint {
  display: inline-block;
  padding: 8rpx 26rpx;
  background: #e8edff;
  color: #3b5bdb;
  font-size: 24rpx;
  font-weight: 500;
  border-radius: 999rpx;
}

/* 加载更多提示 */
.load-more-tip {
  text-align: center;
  padding: 30rpx 0;
  color: #9aa3b2;
  font-size: 24rpx;
}
</style>