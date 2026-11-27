<template>
  <view class="page">
    <view class="top-panel">
      <view class="search-section">
        <view class="search-input-wrap">
          <image class="search-icon" src="/static/icon/search.png" mode="aspectFit"></image>
          <input
              class="search-input"
              v-model="keyword"
              placeholder="请输入盘点单号"
              confirm-type="search"
              @confirm="onSearch"
          />
          <image v-if="keyword" class="clear-icon" src="/static/icon/close.png" mode="aspectFit" @tap="clearSearch" />
        </view>
      </view>
    </view>

    <scroll-view
        class="list"
        scroll-y
        refresher-enabled
        :refresher-triggered="isRefreshing"
        @refresherrefresh="onRefresh"
        @scrolltolower="loadMore"
        :lower-threshold="100"
    >
      <view class="create-bar">
        <text class="create-tip">审核通过后才会按差异改账</text>
        <view class="create-btn" @tap="goCreate">发起盘点</view>
      </view>

      <view v-for="order in orders" :key="order.id" class="card" @tap="goDetail(order)">
        <view class="card-head">
          <text class="doc-no">{{ order.stocktakeNo }}</text>
          <view class="sc-tag" :class="statusClass(order.status)">
            {{ getWmsStocktakeStatusLabel(order.status) }}
          </view>
        </view>
        <view class="type-row">
          <view class="type-tag">{{ getWmsStocktakeTypeLabel(order.stocktakeType) }}</view>
          <text class="doc-time">{{ formatTime(order.effectiveTime || order.createTime, true) }}</text>
        </view>
        <view class="meta-block">
          <view class="meta-row">
            <text class="meta-label">清点日期</text>
            <text class="meta-value">{{ order.checkDate || '-' }}</text>
          </view>
          <view class="meta-row">
            <text class="meta-label">盘点项数</text>
            <text class="meta-value">{{ order.totalItems || 0 }} 项，差异 {{ order.diffItems || 0 }} 项</text>
          </view>
          <view v-if="order.missedItems > 0" class="meta-row">
            <text class="meta-label">未盘项数</text>
            <text class="meta-value">{{ order.missedItems }} 项，提交时按账面保留</text>
          </view>
          <view class="meta-row">
            <text class="meta-label">差异金额</text>
            <text class="meta-value" :class="diffClass(order.diffAmount)">{{ formatDiffMoney(order.diffAmount) }}</text>
          </view>
          <view v-if="order.remark" class="meta-row">
            <text class="meta-label">盘点备注</text>
            <text class="meta-value">{{ order.remark }}</text>
          </view>
        </view>

        <view v-if="order.status === '4'" class="card-action">
          <text class="continue-btn" @tap.stop="goCount(order)">继续盘点</text>
        </view>
      </view>

      <EmptyState v-if="orders.length === 0 && !loading" title="暂无盘点单" desc="抽盘临期、缺货等差异可在此登记" />

      <view v-if="loadingMore" class="load-tip">加载中...</view>
      <view v-else-if="!hasMore && orders.length > 0 && !loading" class="load-tip">没有更多数据了</view>
      <view class="bottom-space"></view>
    </scroll-view>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import EmptyState from '../../../components/EmptyState.vue'
import { getStoreStocktakeList } from '../../../utils/store-api'
import { getWmsStocktakeStatusLabel, getWmsStocktakeTypeLabel } from '../../../utils/status.js'

const loading = ref(false)
const loadingMore = ref(false)
const isRefreshing = ref(false)
const keyword = ref('')
const orders = ref([])
const pageNum = ref(1)
const pageSize = 10
const hasMore = ref(true)
let listSeq = 0

function formatTime(timeStr, withYear = false) {
  if (!timeStr) return ''
  // iOS WebView 不识别「YYYY-MM-DD HH:mm:ss」，统一转成斜杠格式再解析
  const date = new Date(String(timeStr).replace(/-/g, '/').replace('T', ' '))
  if (isNaN(date.getTime())) return String(timeStr).substring(0, 16)
  const year = date.getFullYear()
  const month = (date.getMonth() + 1).toString().padStart(2, '0')
  const day = date.getDate().toString().padStart(2, '0')
  const hours = date.getHours().toString().padStart(2, '0')
  const minutes = date.getMinutes().toString().padStart(2, '0')
  return withYear ? `${year}-${month}-${day} ${hours}:${minutes}` : `${month}-${day} ${hours}:${minutes}`
}

/** 差异净额带符号：正为盘盈、负为盘亏，0 不加符号 */
function formatDiffMoney(value) {
  const num = Number(value || 0)
  if (!num) return '¥0.00'
  return `${num > 0 ? '+' : '-'}¥${Math.abs(num).toFixed(2)}`
}

function diffClass(value) {
  const num = Number(value || 0)
  if (num > 0) return 'diff-profit'
  return num < 0 ? 'diff-loss' : ''
}

/** 盘点单状态 → 标签色，取值与 StatusEnum.WmsStocktakeStatus 一致 */
function statusClass(value) {
  const map = { '0': 'sc-tag-orange', '1': 'sc-tag-green', '2': 'sc-tag-red', '3': 'sc-tag-gray', '4': 'sc-tag-blue' }
  return map[String(value)] || 'sc-tag-gray'
}

async function fetchList(isLoadMore = false) {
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
    const params = { pageNum: requestPage, pageSize }
    if (keyword.value) {
      params.keyword = keyword.value.trim()
    }
    const res = await getStoreStocktakeList(params)
    if (seq !== listSeq) return

    if (res.code === 200 && res.data) {
      const records = res.data.records || []
      const total = res.data.total || 0
      orders.value = isLoadMore ? [...orders.value, ...records] : records
      pageNum.value = requestPage
      hasMore.value = orders.value.length < total
    }
  } catch (e) {
    if (seq !== listSeq) return
    console.error('获取盘点单列表失败', e)
    // request 层已弹后端 msg，这里只兜本地异常
    if (!e || !e.code) {
      uni.showToast({ title: '加载失败，请重试', icon: 'none' })
    }
  } finally {
    if (isLoadMore) {
      loadingMore.value = false
    } else if (seq === listSeq) {
      loading.value = false
    }
  }
}

function loadMore() {
  if (hasMore.value && !loadingMore.value && !loading.value) {
    fetchList(true)
  }
}

function refreshAll() {
  pageNum.value = 1
  hasMore.value = true
  return fetchList(false)
}

function onSearch() {
  refreshAll()
}

function clearSearch() {
  keyword.value = ''
  refreshAll()
}

async function onRefresh() {
  isRefreshing.value = true
  await refreshAll()
  isRefreshing.value = false
  uni.showToast({ title: '刷新成功', icon: 'success' })
}

function goCreate() {
  uni.navigateTo({ url: '/pages/store/stocktake/create' })
}

function goDetail(order) {
  uni.navigateTo({ url: `/pages/store/stocktake/detail?id=${order.id}` })
}

function goCount(order) {
  uni.navigateTo({ url: `/pages/store/stocktake/count?id=${order.id}` })
}

// 登记盘点后返回本页要能看到新单，所以由 onShow 拉取
onShow(() => {
  refreshAll()
})
</script>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  height: 100vh;
  background: #f5f6f8;
}

.top-panel {
  flex-shrink: 0;
  background: #ffffff;
  border-radius: 0 0 28rpx 28rpx;
  box-shadow: 0 6rpx 20rpx rgba(17, 24, 39, 0.04);
  padding-bottom: 16rpx;
}

.search-section {
  padding: 16rpx 24rpx 0;
  box-sizing: border-box;
  width: 100%;
}

.search-input-wrap {
  display: flex;
  align-items: center;
  background-color: #f2f4f8;
  border-radius: 999rpx;
  padding: 0 24rpx;
  height: 72rpx;
  box-sizing: border-box;
  width: 100%;
}

.search-icon {
  width: 34rpx;
  height: 34rpx;
  margin-right: 12rpx;
  flex-shrink: 0;
  opacity: 0.45;
}

.search-input {
  flex: 1;
  font-size: 25rpx;
  color: #1f2937;
  height: 72rpx;
  min-width: 0;
}

.clear-icon {
  width: 26rpx;
  height: 26rpx;
  padding: 8rpx;
  flex-shrink: 0;
}

.list {
  flex: 1;
  min-height: 0;
  padding: 16rpx 0 0;
  box-sizing: border-box;
}

/* 盘点发起入口 */
.create-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
  margin: 0 24rpx 20rpx;
  padding: 18rpx 22rpx;
  background: #ffffff;
  border-radius: 20rpx;
  box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.05);
}

.create-tip {
  flex: 1;
  min-width: 0;
  font-size: 22rpx;
  color: #8a94a6;
}

.create-btn {
  flex-shrink: 0;
  padding: 10rpx 26rpx;
  border-radius: 999rpx;
  background: #3b5bdb;
  color: #ffffff;
  font-size: 23rpx;
  font-weight: 600;
}

/* 盘点单卡片：纵向多段结构 */
.card {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  padding: 26rpx 28rpx;
  margin: 0 24rpx 20rpx;
  background: #ffffff;
  border-radius: 24rpx;
  box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.05);
}

.card-head,
.type-row,
.meta-block {
  width: 100%;
}

.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
  padding-bottom: 16rpx;
  border-bottom: 1rpx solid #f3f5f9;
}

.doc-no {
  font-size: 27rpx;
  font-weight: 600;
  color: #1f2937;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  letter-spacing: 0.5rpx;
}

.doc-time {
  margin-left: auto;
  font-size: 22rpx;
  color: #9aa3b2;
}

.sc-tag {
  font-size: 22rpx;
  font-weight: 500;
  padding: 6rpx 16rpx;
  border-radius: 999rpx;
  flex-shrink: 0;
}
.sc-tag-gray { background: #f3f4f6; color: #8a94a6; }
.sc-tag-green { background: #e9f9f1; color: #0e9f6e; }
.sc-tag-orange { background: #fff4e5; color: #b45309; }
.sc-tag-red { background: #fdecec; color: #d64545; }
.sc-tag-blue { background: #e8edff; color: #3b5bdb; }

.card-action {
  display: flex;
  justify-content: flex-end;
  margin-top: 16rpx;
}

.continue-btn {
  padding: 10rpx 28rpx;
  border-radius: 999rpx;
  background: #3b5bdb;
  color: #ffffff;
  font-size: 23rpx;
  font-weight: 600;
}

.type-row {
  display: flex;
  align-items: center;
  margin-top: 14rpx;
}

.type-tag {
  display: inline-flex;
  align-items: center;
  padding: 6rpx 16rpx;
  border-radius: 999rpx;
  font-size: 21rpx;
  font-weight: 500;
  background: #e8edff;
  color: #3b5bdb;
}

.meta-block {
  margin-top: 16rpx;
  padding: 16rpx 20rpx;
  background: #f8f9fb;
  border-radius: 16rpx;
}

.meta-row {
  display: flex;
  align-items: baseline;
  gap: 16rpx;
}

.meta-row + .meta-row { margin-top: 8rpx; }

.meta-label {
  flex-shrink: 0;
  width: 120rpx;
  font-size: 22rpx;
  color: #8a94a6;
}

.meta-value {
  flex: 1;
  font-size: 24rpx;
  color: #1f2937;
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.diff-profit { color: #0e9f6e; }
.diff-loss { color: #d64545; }

.load-tip {
  padding: 24rpx 0;
  text-align: center;
  font-size: 23rpx;
  color: #9aa3b2;
}

.bottom-space {
  height: calc(40rpx + env(safe-area-inset-bottom));
}
</style>
