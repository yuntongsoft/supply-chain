<template>
  <view class="page">
    <view class="top-panel">
      <view class="search-section">
        <view class="search-input-wrap">
          <image class="search-icon" src="/static/icon/search.png" mode="aspectFit"></image>
          <input
              class="search-input"
              v-model="keyword"
              placeholder="请输入入库单号或来源单号"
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
      <view v-for="order in orders" :key="order.id" class="card" @tap="goDetail(order)">
        <view class="card-head">
          <text class="doc-no">{{ order.inboundNo }}</text>
          <view class="sc-tag" :class="statusClass(order.status)">
            {{ getWmsInboundStatusLabel(order.status) }}
          </view>
        </view>
        <view class="type-row">
          <view class="type-tag">{{ getWmsInboundTypeLabel(order.inboundType) }}</view>
          <text class="doc-time">{{ formatTime(order.inboundTime || order.createTime, true) }}</text>
        </view>
        <view class="meta-block">
          <view v-if="order.supplierName" class="meta-row">
            <text class="meta-label">供应商</text>
            <text class="meta-value">{{ order.supplierName }}</text>
          </view>
          <view class="meta-row">
            <text class="meta-label">来源单号</text>
            <text class="meta-value">{{ order.sourceNo || '-' }}</text>
          </view>
          <view class="meta-row">
            <text class="meta-label">入库金额</text>
            <text class="meta-value">¥{{ Number(order.totalAmount || 0).toFixed(2) }}</text>
          </view>
        </view>
      </view>

      <EmptyState v-if="orders.length === 0 && !loading" title="暂无入库单" desc="采购收货或调拨审核后自动生成入库单" />

      <view v-if="loadingMore" class="load-tip">加载中...</view>
      <view v-else-if="!hasMore && orders.length > 0 && !loading" class="load-tip">没有更多数据了</view>
      <view class="bottom-space"></view>
    </scroll-view>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onLoad, onShow } from '@dcloudio/uni-app'
import EmptyState from '../../../components/EmptyState.vue'
import { getStoreInboundList } from '../../../utils/store-api'
import { getWmsInboundStatusLabel, getWmsInboundTypeLabel } from '../../../utils/status.js'

const loading = ref(false)
const loadingMore = ref(false)
const isRefreshing = ref(false)
const keyword = ref('')
const orders = ref([])
const pageNum = ref(1)
const pageSize = 10
const hasMore = ref(true)
let listSeq = 0

/** 入库单状态 → 标签色，取值与 StatusEnum.WmsInboundStatus 一致，待收货仅调拨入库单使用 */
function statusClass(value) {
  const map = { '0': 'sc-tag-orange', '2': 'sc-tag-green', '3': 'sc-tag-gray' }
  return map[String(value)] || 'sc-tag-gray'
}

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
    const res = await getStoreInboundList(params)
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
    console.error('获取入库单列表失败', e)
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

function goDetail(order) {
  uni.navigateTo({ url: `/pages/store/inbound/detail?id=${order.id}` })
}

// 收货卡片按采购单号跳转过来时，带上关键词直接定位那张入库单
onLoad((options) => {
  if (options?.keyword) {
    keyword.value = decodeURIComponent(options.keyword)
  }
})

// 首次进入与每次回到本页都由 onShow 拉取，onLoad 不再单独请求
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

/* 入库单卡片：纵向多段结构 */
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
