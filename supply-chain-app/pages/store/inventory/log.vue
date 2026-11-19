<template>
  <view class="page">
    <!-- 商品头部：有商品时展示当前商品与结余 -->
    <view v-if="productName" class="goods-head">
      <text class="goods-name">{{ productName }}</text>
      <text v-if="logs.length > 0" class="goods-balance">当前结余 {{ formatQty(lastAfterQty) }}{{ unitText }}</text>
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
      <view v-for="log in logs" :key="log.id" class="row">
        <view class="row-main">
          <view class="title-line">
            <text class="change-label">{{ getWmsChangeTypeLabel(log.changeType) }}</text>
            <text class="qty" :class="isWmsInboundChange(log.changeType) ? 'qty-in' : 'qty-out'">
              {{ formatChangeQty(log.changeQty) }}
            </text>
          </view>
          <view class="meta-line">
            <text class="meta-text">结余 {{ formatQty(log.afterQty) }}</text>
            <text class="meta-dot">·</text>
            <text class="meta-text">变动前 {{ formatQty(log.beforeQty) }}</text>
          </view>
          <view class="meta-line">
            <text class="meta-text">{{ formatTime(log.operateTime, true) }}</text>
            <text v-if="log.operatorName" class="meta-text">{{ log.operatorName }}</text>
          </view>
          <view v-if="log.sourceNo" class="source-line">
            <text class="source-text">来源单号 {{ log.sourceNo }}</text>
          </view>
        </view>
        <view class="row-side">
          <text class="unit-text">{{ getUnitLabel(log.unit) }}</text>
        </view>
      </view>

      <view v-if="loadingMore" class="load-tip">加载中...</view>
      <view v-else-if="!hasMore && logs.length > 0 && !loading" class="load-tip">没有更多数据了</view>

      <EmptyState v-if="logs.length === 0 && !loading" title="暂无库存流水" desc="库存发生变动后会自动记录" />
      <view class="bottom-space"></view>
    </scroll-view>
  </view>
</template>

<script setup>
import { computed, ref } from 'vue'
import { onLoad, onShow } from '@dcloudio/uni-app'
import EmptyState from '../../../components/EmptyState.vue'
import { getStoreInventoryLogList } from '../../../utils/store-api'
import { formatQty, getUnitLabel } from '../../../utils/dict'
import { getWmsChangeTypeLabel, isWmsInboundChange } from '../../../utils/status.js'

const loading = ref(false)
const loadingMore = ref(false)
const isRefreshing = ref(false)
const pageNum = ref(1)
const pageSize = 20
const hasMore = ref(true)
let listSeq = 0

const logs = ref([])
const productId = ref('')
const productName = ref('')

// 列表按时间倒序，首条的变动后数量即当前结余
const lastAfterQty = computed(() => (logs.value.length > 0 ? logs.value[0].afterQty : 0))

// 单商品流水，单位取首条
const unitText = computed(() => getUnitLabel(logs.value[0]?.unit))

/** 变动数量带符号：入库为正、出库为负，出库本身已是负数不再重复取反 */
function formatChangeQty(value) {
  const num = Number(value)
  if (!Number.isFinite(num)) return '0'
  return `${num < 0 ? '-' : '+'}${formatQty(Math.abs(num))}`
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
    if (productId.value) {
      params.productId = productId.value
    }
    const res = await getStoreInventoryLogList(params)
    if (seq !== listSeq) return

    if (res.code === 200 && res.data) {
      const records = res.data.records || []
      const total = res.data.total || 0
      logs.value = isLoadMore ? [...logs.value, ...records] : records
      pageNum.value = requestPage
      hasMore.value = logs.value.length < total
    }
  } catch (e) {
    if (seq !== listSeq) return
    console.error('获取库存流水失败', e)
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

function onRefresh() {
  isRefreshing.value = true
  fetchList(false).finally(() => {
    isRefreshing.value = false
    uni.showToast({ title: '刷新成功', icon: 'success' })
  })
}

onLoad((options) => {
  productId.value = options?.productId || ''
  productName.value = decodeURIComponent(options?.productName || '')
  if (productName.value) {
    uni.setNavigationBarTitle({ title: `${productName.value} 流水` })
  }
})

onShow(() => {
  pageNum.value = 1
  hasMore.value = true
  fetchList(false)
})
</script>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  height: 100vh;
  background: #f5f6f8;
}

.goods-head {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
  padding: 22rpx 28rpx;
  background: #ffffff;
  box-shadow: 0 6rpx 20rpx rgba(17, 24, 39, 0.04);
}

.goods-name {
  flex: 1;
  min-width: 0;
  font-size: 28rpx;
  font-weight: 600;
  color: #1f2937;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.goods-balance {
  flex-shrink: 0;
  font-size: 24rpx;
  font-weight: 600;
  color: #3b5bdb;
}

.list {
  flex: 1;
  min-height: 0;
  padding: 16rpx 0 0;
  box-sizing: border-box;
}

.row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 20rpx;
  padding: 24rpx 28rpx;
  margin: 0 24rpx 16rpx;
  background: #ffffff;
  border-radius: 20rpx;
  box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.05);
}

.row-main {
  flex: 1;
  min-width: 0;
}

.title-line {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 16rpx;
}

.change-label {
  font-size: 27rpx;
  font-weight: 600;
  color: #1f2937;
}

.qty {
  font-size: 30rpx;
  font-weight: 700;
}

.qty-in { color: #0e9f6e; }
.qty-out { color: #d64545; }

.meta-line {
  display: flex;
  align-items: center;
  gap: 10rpx;
  margin-top: 8rpx;
}

.meta-text {
  font-size: 22rpx;
  color: #8a94a6;
}

.meta-dot {
  font-size: 22rpx;
  color: #c7ccd6;
}

.source-line {
  margin-top: 10rpx;
}

.source-text {
  font-size: 21rpx;
  color: #9aa3b2;
  letter-spacing: 0.4rpx;
}

.row-side {
  flex-shrink: 0;
  padding-top: 6rpx;
}

.unit-text {
  font-size: 22rpx;
  color: #9aa3b2;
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
