<template>
  <view class="abnormal-list">
    <!-- 统计卡片：单卡三段，数字为主、色点区分状态，与列表的白色卡片保持同一套视觉 -->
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

    <!-- 筛选提示条（当有搜索关键词时显示） -->
    <view v-if="keyword" class="filter-tip">
      <text class="tip-text">正在筛选采购单：{{ keyword }}</text>
      <text class="tip-clear" @tap="clearFilter">清除</text>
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
        <image
            v-if="keyword"
            class="clear-icon"
            src="/static/icon/close.png"
            mode="aspectFit"
            @tap="clearSearch"
        />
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
import { ref } from 'vue'
import { onLoad, onShow, onPullDownRefresh } from '@dcloudio/uni-app'
import { getSupplierAbnormalList, getSupplierAbnormalStats } from '@/utils/supplier-api.js'
import { getDictItems, getDictLabel } from '../../../utils/dict'

const loading = ref(false)
const loadingMore = ref(false)
const abnormalList = ref([])
const pageNum = ref(1)
const pageSize = ref(10)
const total = ref(0)
const hasMore = ref(true)
let listSeq = 0
const keyword = ref('')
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

// 防抖定时器
let searchTimer = null

onLoad((options) => {
  if (options.orderNo) {
    keyword.value = options.orderNo
  }
})

// onShow 首次进入也会触发，同时覆盖从响应详情返回的刷新
onShow(() => {
  loadStats()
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

    // 如果有搜索关键词（包括 orderNo），也添加
    if (keyword.value) {
      params.keyword = keyword.value
    }

    const res = await getSupplierAbnormalList(params)

    // 忽略被覆盖的旧请求结果（如加载更多期间切换筛选）
    if (seq !== listSeq) return

    if (res.code === 200 && res.data) {
      const records = res.data.records || []
      const totalCount = res.data.total || 0
      // 统一成字符串状态码，模板按 '0'/'1' 判断响应入口
      const normalized = records.map(record => ({
        ...record,
        abnormalStatus: String(record.abnormalStatus ?? '')
      }))

      if (isLoadMore) {
        abnormalList.value = [...abnormalList.value, ...normalized]
      } else {
        abnormalList.value = normalized
      }

      total.value = totalCount
      pageNum.value = requestPage
      hasMore.value = abnormalList.value.length < totalCount
    }
  } catch (error) {
    if (seq !== listSeq) return
    console.error('加载异常列表失败:', error)
    // request 层已弹后端 msg，这里只兜本地异常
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
function loadMore() {
  if (hasMore.value && !loadingMore.value && !loading.value) {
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
  background-color: #f5f6f8;
}

/* 统计卡片 */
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

/* 筛选提示条 */
.filter-tip {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16rpx;
  margin: 16rpx 24rpx 0;
  padding: 16rpx 24rpx;
  background: #e8edff;
  border-radius: 16rpx;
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
  font-size: 24rpx;
  color: #3b5bdb;
  flex: 1;
  word-break: break-all;
}

.tip-clear {
  font-size: 22rpx;
  font-weight: 500;
  color: #3b5bdb;
  padding: 6rpx 22rpx;
  background: #ffffff;
  border-radius: 999rpx;
  transition: all 0.2s ease;
  flex-shrink: 0;
}

.tip-clear:active {
  transform: scale(0.95);
}

/* 筛选栏 */
.filter-bar {
  display: flex;
  padding: 16rpx 24rpx 8rpx;
  gap: 16rpx;
  align-items: center;
}

.picker {
  flex: 1;
  padding: 18rpx 20rpx;
  background: #f2f4f8;
  border-radius: 999rpx;
  font-size: 25rpx;
  color: #4b5563;
  font-weight: 500;
  transition: all 0.3s ease;
  text-align: center;
  line-height: 1.4;
}

.picker.has-value {
  background: #e8edff;
  color: #3b5bdb;
}

/* 搜索框容器 */
.search-wrapper {
  flex: 2;
  position: relative;
  display: flex;
  align-items: center;
  height: 72rpx;
}

.search-icon {
  position: absolute;
  left: 22rpx;
  pointer-events: none;
  z-index: 1;
  width: 32rpx;
  height: 32rpx;
}

.search-input {
  flex: 1;
  height: 72rpx;
  padding: 0 60rpx 0 62rpx;
  background: #f2f4f8;
  border-radius: 999rpx;
  font-size: 25rpx;
  color: #1f2937;
  transition: all 0.3s ease;
  line-height: 72rpx;
  text-align: left;
  vertical-align: middle;
  box-sizing: border-box;
}

.search-input:focus {
  background: #ffffff;
  box-shadow: 0 0 0 2rpx rgba(59, 91, 219, 0.2);
  outline: none;
}

/* 清空按钮 */
.clear-icon {
  position: absolute;
  right: 16rpx;
  background: #e2e6ee;
  border-radius: 50%;
  width: 36rpx;
  height: 36rpx;
  padding: 8rpx;
  box-sizing: border-box;
  cursor: pointer;
  transition: all 0.2s ease;
}

.clear-icon:active {
  background: #d5dbe6;
  transform: scale(0.95);
}

.list-scroll {
  height: calc(100vh - 290rpx);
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