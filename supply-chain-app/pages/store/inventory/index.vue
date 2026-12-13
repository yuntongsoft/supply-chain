<template>
  <view class="page">
    <!-- 顶部：搜索 + 在库汇总 -->
    <view class="top-panel">
      <view class="search-section">
        <view class="search-input-wrap">
          <ScIcon class="search-icon" name="search" :size="32" color="#9aa3b2" :stroke="2" />
          <input
              class="search-input"
              v-model="keyword"
              placeholder="请输入商品名称或编码"
              confirm-type="search"
              @confirm="onSearch"
          />
          <view v-if="keyword" class="clear-icon" @tap="clearSearch">
            <ScIcon name="x-circle" :size="26" color="#a9b2c1" :stroke="2" />
          </view>
        </view>
      </view>

      <!-- 在库种类数：商品单位不统一（斤/箱/罐），不做跨单位数量求和 -->
      <view class="stock-count">
        <text class="stock-count-text">在库商品 {{ summary.productCount }} 种</text>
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
      <view v-for="item in inventories" :key="item.id" class="card" @tap="goLog(item)">
        <view class="card-main">
          <text class="goods-name">{{ item.productName }}</text>
          <view class="goods-meta">
            <text v-if="item.specification" class="goods-spec">{{ item.specification }}</text>
            <text class="goods-code">{{ item.productCode }}</text>
          </view>
          <view v-if="item.batchNo || item.expiryDate" class="goods-batch-row">
            <text v-if="item.batchNo" class="goods-batch">批次 {{ item.batchNo }}</text>
            <text v-if="item.expiryDate" class="goods-expiry" :class="expiryClass(item)">效期至 {{ item.expiryDate }}</text>
          </view>
          <text class="goods-time">{{ formatTime(item.updateTime) }} 更新</text>
        </view>
        <view class="card-side">
          <view class="qty-main">
            <text class="qty-num">{{ formatQty(item.quantity) }}</text>
            <text class="qty-unit">{{ getUnitLabel(item.unit) }}</text>
          </view>
          <!-- 调拨在途占用只影响可用量，不为 0 时才提示，避免常态信息干扰 -->
          <text v-if="Number(item.lockedQty) > 0" class="qty-locked">占用 {{ formatQty(item.lockedQty) }}</text>
        </view>
      </view>

      <EmptyState v-if="inventories.length === 0 && !loading" title="暂无库存" desc="确认收货后商品会自动入库" />

      <view v-if="loadingMore" class="load-tip">加载中...</view>
      <view v-else-if="!hasMore && inventories.length > 0 && !loading" class="load-tip">没有更多数据了</view>
      <view class="bottom-space"></view>
    </scroll-view>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import ScIcon from '../../../components/ScIcon.vue'
import EmptyState from '../../../components/EmptyState.vue'
import { getStoreInventoryList, getStoreInventorySummary } from '../../../utils/store-api'
import { formatQty, getUnitLabel } from '../../../utils/dict'

const loading = ref(false)
const loadingMore = ref(false)
const isRefreshing = ref(false)
const keyword = ref('')
const inventories = ref([])
const summary = ref({ productCount: 0 })
const pageNum = ref(1)
const pageSize = 10
const hasMore = ref(true)
let listSeq = 0

function expiryClass(item) {
  if (item.expiryStatus === 'expired') return 'is-expired'
  if (item.expiryStatus === 'expiring') return 'is-expiring'
  return ''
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

async function fetchSummary() {
  try {
    const res = await getStoreInventorySummary()
    if (res.code === 200 && res.data) {
      summary.value = { productCount: res.data.productCount || 0 }
    }
  } catch (e) {
    console.error('获取库存汇总失败', e)
  }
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
    const res = await getStoreInventoryList(params)
    if (seq !== listSeq) return

    if (res.code === 200 && res.data) {
      const records = res.data.records || []
      const total = res.data.total || 0
      inventories.value = isLoadMore ? [...inventories.value, ...records] : records
      pageNum.value = requestPage
      hasMore.value = inventories.value.length < total
    }
  } catch (e) {
    if (seq !== listSeq) return
    console.error('获取库存列表失败', e)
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
  return Promise.all([fetchList(false), fetchSummary()])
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

function goLog(item) {
  uni.navigateTo({
    url: `/pages/store/inventory/log?productId=${item.productId}`
        + `&productName=${encodeURIComponent(item.productName || '')}`
  })
}

// 出入库与收货都会改动库存，每次回到本页重新拉取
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

/* ========== 顶部面板 ========== */
.top-panel {
  flex-shrink: 0;
  background: #ffffff;
  border-radius: 0 0 28rpx 28rpx;
  box-shadow: 0 6rpx 20rpx rgba(17, 24, 39, 0.04);
  padding-bottom: 14rpx;
}

.search-section {
  padding: 16rpx 24rpx 8rpx;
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
  margin-right: 12rpx;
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

/* 在库种类数 */
.stock-count {
  padding: 6rpx 28rpx 0;
}

.stock-count-text {
  font-size: 22rpx;
  color: #8a94a6;
}

/* ========== 列表 ========== */
.list {
  flex: 1;
  min-height: 0;
  padding: 16rpx 0 0;
  box-sizing: border-box;
}

.card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20rpx;
  padding: 26rpx 28rpx;
  margin: 0 24rpx 20rpx;
  background: #ffffff;
  border-radius: 24rpx;
  box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.05);
}

/* 库存行：左侧商品，右侧数量 */
.card-main {
  flex: 1;
  min-width: 0;
}

.goods-name {
  display: block;
  font-size: 28rpx;
  font-weight: 600;
  color: #1f2937;
  line-height: 1.4;
}

.goods-meta {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12rpx;
  margin-top: 8rpx;
}

.goods-spec,
.goods-code {
  font-size: 22rpx;
  color: #9aa3b2;
}

.goods-batch-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12rpx;
  margin-top: 6rpx;
}

.goods-batch,
.goods-expiry {
  font-size: 21rpx;
  color: #8a94a6;
}

.goods-expiry.is-expiring {
  color: #b45309;
}

.goods-expiry.is-expired {
  color: #dc2626;
  font-weight: 600;
}

.goods-time {
  display: block;
  margin-top: 10rpx;
  font-size: 21rpx;
  color: #b6bdc9;
}

.card-side {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  flex-shrink: 0;
}

.qty-main {
  display: flex;
  align-items: baseline;
  gap: 6rpx;
}

.qty-locked {
  margin-top: 6rpx;
  font-size: 21rpx;
  color: #b45309;
}

.qty-num {
  font-size: 40rpx;
  font-weight: 700;
  color: #3b5bdb;
  line-height: 1.1;
}

.qty-unit {
  font-size: 22rpx;
  color: #8a94a6;
}

/* 加载提示 */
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
