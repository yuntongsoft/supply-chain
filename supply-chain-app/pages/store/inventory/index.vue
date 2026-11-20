<template>
  <view class="page">
    <!-- 顶部：搜索 + 汇总 + 分段 -->
    <view class="top-panel">
      <view class="search-section">
        <view class="search-input-wrap">
          <image class="search-icon" src="/static/icon/search.png" mode="aspectFit"></image>
          <input
              class="search-input"
              v-model="keyword"
              :placeholder="searchPlaceholder"
              confirm-type="search"
              @confirm="onSearch"
          />
          <image v-if="keyword" class="clear-icon" src="/static/icon/close.png" mode="aspectFit" @tap="clearSearch" />
        </view>
      </view>

      <!-- 在库种类数：商品单位不统一（斤/箱/罐），不做跨单位数量求和 -->
      <view v-if="currentTab === 'stock'" class="stock-count">
        <text class="stock-count-text">在库商品 {{ summary.productCount }} 种</text>
      </view>

      <view class="tabs-wrap">
        <view class="tabs">
          <view
              v-for="tab in tabs"
              :key="tab.value"
              class="tab"
              :class="{ active: currentTab === tab.value }"
              @tap="switchTab(tab.value)"
          >
            <text class="tab-label">{{ tab.label }}</text>
          </view>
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
      <!-- 库存列表 -->
      <template v-if="currentTab === 'stock'">
        <view v-for="item in inventories" :key="item.id" class="card" @tap="goLog(item)">
          <view class="card-main">
            <text class="goods-name">{{ item.productName }}</text>
            <view class="goods-meta">
              <text v-if="item.specification" class="goods-spec">{{ item.specification }}</text>
              <text class="goods-code">{{ item.productCode }}</text>
            </view>
            <text class="goods-time">{{ formatTime(item.updateTime) }} 更新</text>
          </view>
          <view class="card-side">
            <text class="qty-num">{{ formatQty(item.quantity) }}</text>
            <text class="qty-unit">{{ getUnitLabel(item.unit) }}</text>
          </view>
        </view>

        <EmptyState v-if="inventories.length === 0 && !loading" title="暂无库存" desc="确认收货后商品会自动入库" />
      </template>

      <!-- 入库单列表 -->
      <template v-else-if="currentTab === 'inbound'">
        <view v-for="order in inboundOrders" :key="order.id" class="card doc" @tap="goInboundDetail(order)">
          <view class="card-head">
            <text class="doc-no">{{ order.inboundNo }}</text>
            <view class="sc-tag" :class="order.status === '3' ? 'sc-tag-gray' : 'sc-tag-green'">
              {{ getWmsInboundStatusLabel(order.status) }}
            </view>
          </view>
          <view class="type-row">
            <view class="type-tag">{{ getWmsInboundTypeLabel(order.inboundType) }}</view>
            <text class="doc-time">{{ formatTime(order.inboundTime, true) }}</text>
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

        <EmptyState v-if="inboundOrders.length === 0 && !loading" title="暂无入库单" desc="确认收货后自动生成入库单" />
      </template>

      <!-- 出库单列表：报损/领用等由门店发起，总部审核后扣库存 -->
      <template v-else>
        <view class="create-bar">
          <text class="create-tip">审核通过后才会扣减库存</text>
          <view class="create-btn" @tap="goOutboundCreate">发起出库申请</view>
        </view>

        <view v-for="order in outboundOrders" :key="order.id" class="card doc" @tap="goOutboundDetail(order)">
          <view class="card-head">
            <text class="doc-no">{{ order.outboundNo }}</text>
            <view class="sc-tag" :class="outboundStatusClass(order.status)">
              {{ getWmsOutboundStatusLabel(order.status) }}
            </view>
          </view>
          <view class="type-row">
            <view class="type-tag">{{ getWmsOutboundTypeLabel(order.outboundType) }}</view>
            <text class="doc-time">{{ formatTime(order.outboundTime || order.createTime, true) }}</text>
          </view>
          <view class="meta-block">
            <view v-if="order.supplierName" class="meta-row">
              <text class="meta-label">供应商</text>
              <text class="meta-value">{{ order.supplierName }}</text>
            </view>
            <view class="meta-row">
              <text class="meta-label">出库金额</text>
              <text class="meta-value">¥{{ Number(order.totalAmount || 0).toFixed(2) }}</text>
            </view>
            <view v-if="order.remark" class="meta-row">
              <text class="meta-label">出库事由</text>
              <text class="meta-value">{{ order.remark }}</text>
            </view>
          </view>
        </view>

        <EmptyState v-if="outboundOrders.length === 0 && !loading" title="暂无出库单" desc="报损、领用等出库可在此发起申请" />
      </template>

      <view v-if="loadingMore" class="load-tip">加载中...</view>
      <view v-else-if="!hasMore && currentList.length > 0 && !loading" class="load-tip">没有更多数据了</view>
      <view class="bottom-space"></view>
    </scroll-view>
  </view>
</template>

<script setup>
import { computed, ref } from 'vue'
import { onLoad, onShow } from '@dcloudio/uni-app'
import EmptyState from '../../../components/EmptyState.vue'
import { getStoreInboundList, getStoreInventoryList, getStoreInventorySummary, getStoreOutboundList } from '../../../utils/store-api'
import { formatQty, getUnitLabel } from '../../../utils/dict'
import {
  getWmsInboundStatusLabel,
  getWmsInboundTypeLabel,
  getWmsOutboundStatusLabel,
  getWmsOutboundTypeLabel
} from '../../../utils/status.js'

const loading = ref(false)
const loadingMore = ref(false)
const isRefreshing = ref(false)
const currentTab = ref('stock')
const keyword = ref('')
const pageNum = ref(1)
const pageSize = 10
const hasMore = ref(true)
let listSeq = 0

const tabs = [
  { label: '库存', value: 'stock' },
  { label: '入库单', value: 'inbound' },
  { label: '出库单', value: 'outbound' }
]

const inventories = ref([])
const inboundOrders = ref([])
const outboundOrders = ref([])
const summary = ref({ productCount: 0 })

/** 每个页签的列表容器与接口，新增页签只需要在这里加一项 */
const tabConfigs = {
  stock: { list: inventories, api: getStoreInventoryList, placeholder: '请输入商品名称或编码' },
  inbound: { list: inboundOrders, api: getStoreInboundList, placeholder: '请输入入库单号或来源单号' },
  outbound: { list: outboundOrders, api: getStoreOutboundList, placeholder: '请输入出库单号或来源单号' }
}

const searchPlaceholder = computed(() => tabConfigs[currentTab.value].placeholder)

const currentList = computed(() => tabConfigs[currentTab.value].list.value)

/** 出库单状态 → 标签色，取值与 StatusEnum.WmsOutboundStatus 一致 */
function outboundStatusClass(value) {
  const map = { '0': 'sc-tag-orange', '1': 'sc-tag-green', '2': 'sc-tag-red', '3': 'sc-tag-gray' }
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
  const tabConfig = tabConfigs[currentTab.value]

  try {
    const params = { pageNum: requestPage, pageSize }
    if (keyword.value) {
      params.keyword = keyword.value.trim()
    }
    const res = await tabConfig.api(params)
    if (seq !== listSeq) return

    if (res.code === 200 && res.data) {
      const records = res.data.records || []
      const total = res.data.total || 0
      tabConfig.list.value = isLoadMore ? [...tabConfig.list.value, ...records] : records
      pageNum.value = requestPage
      hasMore.value = currentList.value.length < total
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
  const tasks = [fetchList(false)]
  if (currentTab.value === 'stock') {
    tasks.push(fetchSummary())
  }
  return Promise.all(tasks)
}

function switchTab(value) {
  if (currentTab.value === value) return
  currentTab.value = value
  // 三个页签的搜索对象不同，切换时清掉关键词避免带着商品名去查单号
  keyword.value = ''
  inventories.value = []
  inboundOrders.value = []
  outboundOrders.value = []
  refreshAll()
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

function goInboundDetail(order) {
  uni.navigateTo({ url: `/pages/store/inventory/inbound-detail?id=${order.id}` })
}

function goOutboundDetail(order) {
  uni.navigateTo({ url: `/pages/store/outbound/detail?id=${order.id}` })
}

function goOutboundCreate() {
  uni.navigateTo({ url: '/pages/store/outbound/create' })
}

onLoad((options) => {
  // 收货卡片带单号跳转时直接定位到入库单页签
  if (options?.tab === 'inbound') {
    currentTab.value = 'inbound'
    keyword.value = options.keyword ? decodeURIComponent(options.keyword) : ''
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

/* 在库种类数 */
.stock-count {
  padding: 6rpx 28rpx 0;
}

.stock-count-text {
  font-size: 22rpx;
  color: #8a94a6;
}

/* 分段 Tabs */
.tabs-wrap {
  padding: 8rpx 24rpx 0;
}

.tabs {
  display: flex;
  gap: 6rpx;
  padding: 6rpx;
  background: #eceff4;
  border-radius: 20rpx;
}

.tab {
  flex: 1;
  height: 64rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 16rpx;
  transition: background 0.2s;
}

.tab.active {
  background: #ffffff;
  box-shadow: 0 2rpx 10rpx rgba(17, 24, 39, 0.08);
}

.tab-label {
  font-size: 25rpx;
  color: #6b7280;
}

.tab.active .tab-label {
  color: #3b5bdb;
  font-weight: 600;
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

/* 入库单卡片是纵向多段结构 */
.card.doc {
  flex-direction: column;
  align-items: stretch;
  gap: 0;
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

.goods-time {
  display: block;
  margin-top: 10rpx;
  font-size: 21rpx;
  color: #b6bdc9;
}

.card-side {
  display: flex;
  align-items: baseline;
  gap: 6rpx;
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

/* 库存行整行横向排布 */
.list .card {
  flex-direction: row;
  align-items: center;
  justify-content: space-between;
}

/* 入库单卡片回到纵向排布 */
.list .card.doc {
  flex-direction: column;
  align-items: stretch;
}

/* 入库单卡片内的分段需要占满整行 */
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

/* 出库页签的申请入口 */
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
