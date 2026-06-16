<template>
  <view class="inquiry-page">
    <!-- 顶部统计卡片 -->
    <view class="stats-header">
      <view class="header-decoration"></view>
      <view class="header-content">
        <text class="page-title">询价中心</text>
        <text class="page-subtitle">实时掌握询价动态</text>
      </view>
      <view class="stats-row">
        <view class="stat-card stat-pending">
          <view class="stat-icon">⏰</view>
          <text class="stat-num">{{ stats.pending }}</text>
          <text class="stat-label">待报价</text>
        </view>
        <view class="stat-card stat-quoted">
          <view class="stat-icon">📋</view>
          <text class="stat-num">{{ stats.quoted }}</text>
          <text class="stat-label">已报价</text>
        </view>
        <view class="stat-card stat-won">
          <view class="stat-icon">🏆</view>
          <text class="stat-num">{{ stats.won }}</text>
          <text class="stat-label">已中标</text>
        </view>
      </view>
    </view>

    <!-- 询价单列表 -->
    <scroll-view 
      class="inquiry-list" 
      scroll-y 
      enhanced 
      show-scrollbar="false"
      refresher-enabled
      :refresher-triggered="isRefreshing"
      @refresherrefresh="onRefresh"
      @scrolltolower="loadMore"
      :lower-threshold="100"
    >
      <block v-if="list && list.length > 0">
        <view
            v-for="(item, index) in list"
            :key="index"
            class="inquiry-card"
            :class="{ 'card-disabled': !item.canQuote }"
            @click="item.canQuote && goQuote(item.id)"
        >
          <!-- 倒计时（仅可报价时显示） -->
          <view v-if="item.canQuote && item.countdown" class="countdown-badge">
            <text class="countdown-icon">⏱️</text>
            <text class="countdown-text">{{ item.countdown }}</text>
          </view>

          <!-- 已关闭标记 -->
          <view v-if="item.quoteStatus === '7'" class="closed-badge">
            <text class="closed-icon">🔒</text>
            <text class="closed-text">已关闭</text>
          </view>

          <!-- 已报价标记 -->
          <view v-if="item.quoteSubmitTime && item.quoteStatus === '1'" class="quoted-badge">
            <text class="quoted-icon">✓</text>
            <text class="quoted-text">已报价</text>
          </view>

          <!-- 标题区域 -->
          <view class="card-header-section">
            <view class="icon-wrapper" :class="getIconClass(item)">
              <text class="icon-text">{{ getIconText(item) }}</text>
            </view>
            <view class="header-info">
              <text class="card-title">{{ item.title }}</text>
              <text class="order-no">{{ item.orderNo }}</text>
            </view>
          </view>

          <!-- 需求信息 -->
          <view class="info-section">
            <view class="info-row">
              <view class="info-item">
                <text class="info-icon">📦</text>
                <view class="info-text">
                  <text class="info-label">需求商品</text>
                  <text class="info-value">{{ item.productSummary }}</text>
                </view>
              </view>
            </view>
            <view class="info-row" v-if="item.totalQuantity">
              <view class="info-item">
                <text class="info-icon">📊</text>
                <view class="info-text">
                  <text class="info-label">需求总量</text>
                  <text class="info-value highlight">{{ item.totalQuantity }}</text>
                </view>
              </view>
            </view>
          </view>

          <!-- 报价信息（已报价时显示） -->
          <view class="quote-section" v-if="item.quotedPrice">
            <view class="quote-info">
              <text class="quote-label">我的报价</text>
              <text class="quote-price">¥{{ item.quotedPrice }}</text>
            </view>
          </view>

          <!-- 底部操作 -->
          <view class="card-footer">
            <view class="deadline-wrapper">
              <text class="deadline-icon">📅</text>
              <text class="deadline">{{ item.deadline }}</text>
            </view>
            <button
                v-if="item.canQuote"
                class="btn-primary"
                @click.stop="goQuote(item.id)"
            >
              立即报价
            </button>
            <view v-else class="status-info">
              <view class="status-chip" :class="'chip-' + getChipClass(item.displayStatus)">
                {{ item.displayStatus }}
              </view>
            </view>
          </view>
        </view>
      </block>

      <!-- 加载更多提示 -->
      <view v-if="loadingMore" class="load-more-tip">
        <text>加载中...</text>
      </view>
      <view v-else-if="!hasMore && list.length > 0 && !loading" class="load-more-tip">
        <text>没有更多询价单了</text>
      </view>

      <!-- 空状态 -->
      <view v-else-if="list.length === 0 && !loading" class="empty-state">
        <view class="empty-icon-wrapper">
          <text class="empty-icon">📋</text>
        </view>
        <text class="empty-title">暂无询价单</text>
        <text class="empty-desc">有新的询价单时会在这里显示</text>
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
import { getSupplierInquiryList, getSupplierInquiryStats } from '../../../utils/supplier-api'

const tabBarRef = ref(null)
const stats = ref({ pending: 0, quoted: 0, won: 0 })
const list = ref([])
const loading = ref(false)
const loadingMore = ref(false)
const pageNum = ref(1)
const pageSize = ref(10)
const hasMore = ref(true)
const isRefreshing = ref(false)

// 询价单状态映射
const INQUIRY_STATUS = {
  PENDING: '0',    // 待报价
  QUOTED: '1',     // 已报价
  EVALUATING: '2', // 评标中
  COMPLETED: '3',  // 已完成
  CLOSED: '4',     // 已关闭
  EXPIRED: '5'     // 已过期
}

// 报价状态映射（供应商维度）
const QUOTE_STATUS = {
  PENDING: '0',      // 待报价
  QUOTED: '1',       // 已报价
  BIDDING: '2',      // 平台比价中
  WON: '3',          // 已中标
  LOST: '4',         // 未中标
  EXPIRED: '5',      // 已过期
  PARTIAL_WON: '6',  // 部分中标
  CLOSED: '7'        // 已关闭
}

// 判断是否可以报价
function canSubmitQuote(inquiryStatus, quoteStatus, quoteSubmitTime) {
  const canQuoteStatus = [
    INQUIRY_STATUS.PENDING,
    INQUIRY_STATUS.QUOTED,
    INQUIRY_STATUS.EVALUATING
  ].includes(inquiryStatus)
  const notQuoted = quoteStatus === QUOTE_STATUS.PENDING && !quoteSubmitTime
  return canQuoteStatus && notQuoted
}

// 获取显示状态文字
function getDisplayStatus(item) {
  const { inquiryStatus, quoteStatus, quoteSubmitTime } = item

  if (quoteSubmitTime) {
    switch (quoteStatus) {
      case QUOTE_STATUS.QUOTED:
        return '比价中'
      case QUOTE_STATUS.BIDDING:
        return '平台比价中'
      case QUOTE_STATUS.WON:
        return '已中标'
      case QUOTE_STATUS.LOST:
        return '未中标'
      case QUOTE_STATUS.EXPIRED:
        return '已过期'
      case QUOTE_STATUS.PARTIAL_WON:
        return '部分中标'
      case QUOTE_STATUS.CLOSED:
        return '已关闭'
      default:
        return '已报价'
    }
  }

  switch (inquiryStatus) {
    case INQUIRY_STATUS.PENDING:
      return '待报价'
    case INQUIRY_STATUS.QUOTED:
      return '询价中'
    case INQUIRY_STATUS.EVALUATING:
      return '评标中'
    case INQUIRY_STATUS.COMPLETED:
      return '已完成'
    case INQUIRY_STATUS.CLOSED:
      return '已关闭'
    case INQUIRY_STATUS.EXPIRED:
      return '已过期'
    default:
      return '未知'
  }
}

// 获取图标样式类
function getIconClass(item) {
  if (item.canQuote) return 'icon-pending'
  if (item.quoteSubmitTime) {
    if (item.quoteStatus === QUOTE_STATUS.WON || item.quoteStatus === QUOTE_STATUS.PARTIAL_WON) {
      return 'icon-won'
    }
    if (item.quoteStatus === QUOTE_STATUS.LOST) {
      return 'icon-lost'
    }
    return 'icon-submitted'
  }
  return 'icon-completed'
}

// 获取图标文字
function getIconText(item) {
  if (item.canQuote) return '🔨'
  if (item.quoteSubmitTime) {
    if (item.quoteStatus === QUOTE_STATUS.WON) return '🏆'
    if (item.quoteStatus === QUOTE_STATUS.PARTIAL_WON) return '⭐'
    if (item.quoteStatus === QUOTE_STATUS.LOST) return '😔'
    return '📝'
  }
  return '✓'
}

// 获取状态标签样式
function getChipClass(status) {
  if (status.includes('中标')) return 'green'
  if (status.includes('部分中标')) return 'cyan'
  if (status.includes('比价')) return 'blue'
  if (status.includes('未中标')) return 'gray'
  if (status.includes('关闭') || status.includes('过期')) return 'dark-gray'
  if (status.includes('待报价')) return 'orange'
  return 'gray'
}

/**
 * 加载统计数据
 */
async function loadStats() {
  try {
    const statsRes = await getSupplierInquiryStats()
    if (statsRes.code === 200) {
      stats.value = {
        pending: statsRes.data.pending || 0,
        quoted: statsRes.data.quoted || 0,
        won: statsRes.data.won || 0
      }
    }
  } catch (e) {
    console.error('加载统计数据失败', e)
  }
}

/**
 * 加载询价单列表
 * @param {boolean} isLoadMore - 是否为加载更多
 */
async function loadList(isLoadMore = false) {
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
    const res = await getSupplierInquiryList({ 
      pageNum: pageNum.value, 
      pageSize: pageSize.value 
    })

    if (res.code === 200) {
      const rawList = res.data.records || []
      const total = res.data.total || 0

      const formattedList = rawList.map(item => {
        const inquiryStatus = item.status?.toString() || ''
        const quoteStatus = item.quoteStatus?.toString() || ''
        const quoteSubmitTime = item.quoteSubmitTime
        const canQuote = canSubmitQuote(inquiryStatus, quoteStatus, quoteSubmitTime)

        return {
          ...item,
          inquiryStatus,
          quoteStatus,
          canQuote,
          displayStatus: getDisplayStatus({
            inquiryStatus,
            quoteStatus,
            quoteSubmitTime
          }),
          title: item.title || '采购询价单',
          productSummary: item.productSummary || '',
          totalQuantity: item.totalQuantity ? item.totalQuantity.toString() : '',
          deadline: item.deadlineText || item.deadline,
          countdown: item.countdown,
          quotedPrice: item.quotedPrice ? item.quotedPrice.toLocaleString() : null
        }
      })

      if (isLoadMore) {
        list.value = [...list.value, ...formattedList]
      } else {
        list.value = formattedList
      }

      hasMore.value = list.value.length < total

      // 只有在非加载更多模式下才递增页码（加载更多时已在调用前递增）
      if (hasMore.value && !isLoadMore) {
        pageNum.value++
      }
    }
  } catch (e) {
    console.error('加载询价数据失败', e)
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
    loadList(true)
  }
}

/**
 * 下拉刷新
 */
async function onRefresh() {
  isRefreshing.value = true
  await Promise.all([loadList(false), loadStats()])
  isRefreshing.value = false
  uni.showToast({ title: '刷新成功', icon: 'success' })
}

/**
 * 加载所有数据
 */
async function loadData() {
  await Promise.all([loadList(false), loadStats()])
}

function goQuote(id) {
  uni.navigateTo({ url: '/pages/supplier/quote/index?id=' + id })
}

// 页面显示时刷新
function onPageShow() {
  // 重置分页
  pageNum.value = 1
  hasMore.value = true
  loadData()
  if (tabBarRef.value) {
    tabBarRef.value.onPageShow()
  }
}

onMounted(() => {
  loadData()
  if (tabBarRef.value) {
    tabBarRef.value.onPageShow()
  }
})

onShow(onPageShow)
</script>

<style scoped>
.inquiry-page {
  height: 100vh;
  background: linear-gradient(180deg, #f0f4ff 0%, #f9fafb 100%);
  padding-bottom: 160rpx;
  box-sizing: border-box;
  width: 100%;
}

/* 顶部统计区域 */
.stats-header {
  background: linear-gradient(135deg, #1a365d 0%, #2c5282 50%, #1e40af 100%);
  padding: 48rpx 24rpx 32rpx;
  position: relative;
  overflow: hidden;
  box-sizing: border-box;
  width: 100%;
}

.header-decoration {
  position: absolute;
  top: -100rpx;
  right: -100rpx;
  width: 400rpx;
  height: 400rpx;
  background: radial-gradient(circle, rgba(255, 255, 255, 0.1) 0%, transparent 70%);
  border-radius: 50%;
}

.header-content {
  position: relative;
  z-index: 1;
  margin-bottom: 32rpx;
}

.page-title {
  display: block;
  font-size: 48rpx;
  font-weight: bold;
  color: #ffffff;
  margin-bottom: 8rpx;
}

.page-subtitle {
  display: block;
  font-size: 24rpx;
  color: rgba(255, 255, 255, 0.8);
}

.stats-row {
  display: flex;
  gap: 16rpx;
  position: relative;
  z-index: 1;
}

.stat-card {
  flex: 1;
  border-radius: 24rpx;
  padding: 24rpx 16rpx;
  text-align: center;
  background: rgba(255, 255, 255, 0.15);
  backdrop-filter: blur(10rpx);
  border: 1rpx solid rgba(255, 255, 255, 0.2);
  transition: all 0.3s ease;
}

.stat-card:active {
  transform: scale(0.95);
  background: rgba(255, 255, 255, 0.25);
}

.stat-icon {
  font-size: 40rpx;
  margin-bottom: 8rpx;
  display: block;
}

.stat-num {
  display: block;
  font-size: 56rpx;
  font-weight: bold;
  color: #ffffff;
  line-height: 1;
  margin-bottom: 8rpx;
}

.stat-label {
  display: block;
  font-size: 22rpx;
  color: rgba(255, 255, 255, 0.9);
}

/* 列表区域 */
.inquiry-list {
  height: calc(100vh - 500rpx);
  padding: 24rpx;
  box-sizing: border-box;
  width: 100%;
}

.inquiry-card {
  background-color: #ffffff;
  border-radius: 32rpx;
  padding: 32rpx;
  margin-bottom: 24rpx;
  box-shadow: 0 4rpx 16rpx rgba(0, 0, 0, 0.06), 0 2rpx 8rpx rgba(0, 0, 0, 0.04);
  border: 2rpx solid transparent;
  position: relative;
  overflow: hidden;
  box-sizing: border-box;
  transition: all 0.3s ease;
}

.inquiry-card::before {
  content: '';
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  height: 4rpx;
  background: linear-gradient(90deg, #3b82f6 0%, #1a365d 100%);
  opacity: 0;
  transition: opacity 0.3s ease;
}

.inquiry-card:active::before {
  opacity: 1;
}

.card-disabled {
  opacity: 0.7;
}

/* 倒计时标记 */
.countdown-badge {
  position: absolute;
  top: 0;
  right: 0;
  background: linear-gradient(135deg, #f97316 0%, #ea580c 100%);
  color: #ffffff;
  padding: 12rpx 24rpx;
  border-radius: 0 32rpx 0 24rpx;
  font-size: 22rpx;
  font-weight: bold;
  display: flex;
  align-items: center;
  gap: 8rpx;
  box-shadow: 0 4rpx 12rpx rgba(249, 115, 22, 0.3);
  z-index: 10;
}

.countdown-icon {
  font-size: 28rpx;
}

/* 已关闭标记 */
.closed-badge {
  position: absolute;
  top: 0;
  right: 0;
  background: linear-gradient(135deg, #6b7280 0%, #4b5563 100%);
  color: #ffffff;
  padding: 12rpx 24rpx;
  border-radius: 0 32rpx 0 24rpx;
  font-size: 22rpx;
  font-weight: bold;
  display: flex;
  align-items: center;
  gap: 8rpx;
  z-index: 10;
}

/* 已报价标记 */
.quoted-badge {
  position: absolute;
  top: 0;
  right: 0;
  background: linear-gradient(135deg, #10b981 0%, #059669 100%);
  color: #ffffff;
  padding: 12rpx 24rpx;
  border-radius: 0 32rpx 0 24rpx;
  font-size: 22rpx;
  font-weight: bold;
  display: flex;
  align-items: center;
  gap: 8rpx;
  z-index: 10;
}

.card-header-section {
  display: flex;
  align-items: center;
  gap: 20rpx;
  margin-bottom: 24rpx;
}

.icon-wrapper {
  width: 96rpx;
  height: 96rpx;
  border-radius: 48rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 48rpx;
  flex-shrink: 0;
  box-shadow: 0 4rpx 12rpx rgba(0, 0, 0, 0.1);
}

.icon-pending {
  background: linear-gradient(135deg, #dbeafe 0%, #bfdbfe 100%);
}

.icon-submitted {
  background: linear-gradient(135deg, #dcfce7 0%, #bbf7d0 100%);
}

.icon-won {
  background: linear-gradient(135deg, #fef3c7 0%, #fde68a 100%);
}

.icon-lost {
  background: linear-gradient(135deg, #fee2e2 0%, #fecaca 100%);
}

.icon-completed {
  background: linear-gradient(135deg, #f3f4f6 0%, #e5e7eb 100%);
}

.header-info {
  flex: 1;
  min-width: 0;
}

.card-title {
  display: block;
  font-size: 32rpx;
  font-weight: bold;
  color: #1f2937;
  margin-bottom: 8rpx;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  line-height: 1.4;
}

.order-no {
  display: block;
  font-size: 22rpx;
  color: #9ca3af;
  font-family: 'Courier New', monospace;
}

.info-section {
  margin-bottom: 24rpx;
  display: flex;
  flex-direction: column;
  gap: 16rpx;
}

.info-row {
  background: linear-gradient(135deg, #f9fafb 0%, #f3f4f6 100%);
  border-radius: 20rpx;
  padding: 20rpx;
}

.info-item {
  display: flex;
  align-items: center;
  gap: 16rpx;
}

.info-icon {
  font-size: 36rpx;
  flex-shrink: 0;
}

.info-text {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 4rpx;
  min-width: 0;
}

.info-label {
  font-size: 22rpx;
  color: #9ca3af;
}

.info-value {
  font-size: 26rpx;
  color: #374151;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.info-value.highlight {
  color: #3b82f6;
}

/* 报价信息区域 */
.quote-section {
  background: linear-gradient(135deg, #f0fdf4 0%, #dcfce7 100%);
  border-radius: 20rpx;
  padding: 20rpx;
  margin-bottom: 24rpx;
}

.quote-info {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
}

.quote-label {
  font-size: 24rpx;
  color: #166534;
}

.quote-price {
  font-size: 36rpx;
  font-weight: bold;
  color: #16a34a;
}

.card-footer {
  border-top: 2rpx solid #f3f4f6;
  padding-top: 24rpx;
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.deadline-wrapper {
  display: flex;
  align-items: center;
  gap: 8rpx;
  flex: 1;
}

.deadline-icon {
  font-size: 28rpx;
}

.deadline {
  font-size: 22rpx;
  color: #6b7280;
}

.btn-primary {
  background: linear-gradient(135deg, #3b82f6 0%, #1a365d 100%);
  color: #ffffff;
  border: none;
  border-radius: 48rpx;
  padding: 16rpx 32rpx;
  font-size: 26rpx;
  font-weight: 600;
  box-shadow: 0 8rpx 20rpx rgba(59, 130, 246, 0.3);
  display: flex;
  align-items: center;
  gap: 8rpx;
  flex-shrink: 0;
  transition: all 0.2s ease;
}

.btn-primary:active {
  transform: scale(0.95);
  box-shadow: 0 4rpx 12rpx rgba(59, 130, 246, 0.4);
}

/* 状态信息区域 */
.status-info {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  flex: 1;
}

.status-chip {
  font-size: 22rpx;
  padding: 8rpx 20rpx;
  border-radius: 24rpx;
  font-weight: 600;
}

.chip-orange {
  background-color: #ffedd5;
  color: #ea580c;
}

.chip-blue {
  background-color: #dbeafe;
  color: #2563eb;
}

.chip-green {
  background-color: #dcfce7;
  color: #16a34a;
}

.chip-cyan {
  background-color: #cffafe;
  color: #0891b2;
}

.chip-gray {
  background-color: #f3f4f6;
  color: #6b7280;
}

.chip-dark-gray {
  background-color: #e5e7eb;
  color: #374151;
}

/* 加载更多提示 */
.load-more-tip {
  text-align: center;
  padding: 24rpx 0;
  font-size: 24rpx;
  color: #9ca3af;
}

/* 空状态 */
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 200rpx 0;
}

.empty-icon-wrapper {
  width: 200rpx;
  height: 200rpx;
  border-radius: 100rpx;
  background: linear-gradient(135deg, #f3f4f6 0%, #e5e7eb 100%);
  display: flex;
  align-items: center;
  justify-content: center;
  margin-bottom: 32rpx;
  box-shadow: 0 8rpx 24rpx rgba(0, 0, 0, 0.08);
}

.empty-icon {
  font-size: 160rpx;
}

.empty-title {
  font-size: 32rpx;
  font-weight: bold;
  color: #374151;
  margin-bottom: 12rpx;
}

.empty-desc {
  font-size: 24rpx;
  color: #9ca3af;
}
</style>