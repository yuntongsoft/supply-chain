<template>
  <view class="page">
    <!-- 状态筛选 -->
    <scroll-view class="tabs-scroll" scroll-x :show-scrollbar="false">
      <view class="tabs">
        <view
            v-for="tab in tabs"
            :key="tab"
            class="tab-chip"
            :class="{ active: currentTab === tab }"
            @tap="handleTabChange(tab)"
        >
          {{ tab }}
        </view>
      </view>
    </scroll-view>

    <!-- 履约单列表 -->
    <scroll-view class="list" scroll-y
                 refresher-enabled
                 :refresher-triggered="isRefreshing"
                 @refresherrefresh="onPullDownRefresh"
                 @scrolltolower="onReachBottom"
                 :lower-threshold="100">
      <view v-for="order in filteredOrders" :key="order.id" class="card">
        <!-- 卡头：单号 + 状态 -->
        <view class="card-head">
          <view class="head-left">
            <text class="order-no">{{ order.orderNo }}</text>
            <text class="order-date">{{ formatOrderTime(order) }}</text>
          </view>
          <view class="sc-tag" :class="statusTagClass(order.status)">{{ order.statusLabel }}</view>
        </view>

        <!-- 商品 + 金额 -->
        <view class="product-row">
          <view class="product-info">
            <text class="product-name">{{ order.productName }}</text>
            <view class="store-tags">
              <text v-for="(store, idx) in (order.stores || []).slice(0, 2)" :key="idx" class="store-tag">{{ store }}</text>
              <text v-if="order.stores && order.stores.length > 2" class="store-tag store-tag-more">+{{ order.stores.length - 2 }}</text>
            </view>
          </view>
          <view class="amount-box">
            <text class="amount-label">总金额</text>
            <text class="amount">¥{{ formatAmount(order.amount) }}</text>
          </view>
        </view>

        <!-- 配送明细 -->
        <view class="detail-block">
          <view class="detail-head">
            <text class="detail-title">配送明细</text>
            <text class="detail-count">共 {{ (order.storeDetails || []).length }} 家门店</text>
          </view>
          <view v-for="(store, idx) in order.storeDetails" :key="store.storeId || idx" class="store-block">
            <view class="store-line">
              <text class="store-bullet"></text>
              <text class="store-name">{{ store.name }}</text>
              <text class="store-qty">共 {{ store.quantity }} 件</text>
            </view>
            <view v-for="(product, pIdx) in store.products" :key="product.productId || pIdx" class="prod-line">
              <view class="prod-name-box">
                <text class="prod-name">{{ product.productName }}</text>
                <text class="prod-spec" v-if="product.specification">（{{ product.specification }}）</text>
              </view>
              <text class="prod-qty">{{ product.quantity }}{{ getDictLabelStr('product_unit', product.unit) }}</text>
            </view>
          </view>
        </view>

        <!-- 操作区 -->
        <view class="card-foot">
          <!-- 待配送/待配货：开始配货 -->
          <view v-if="order.status === '0' || order.status === '1'" class="foot-btn btn-primary" @tap="goPicking(order.id)">
            开始配货
          </view>
          <!-- 配货完成：查看配货 + 登记发货 -->
          <template v-if="order.status === '2'">
            <view class="foot-btn btn-line" @tap="goPickingDetail(order.id)">查看配货</view>
            <view class="foot-btn btn-primary" @tap="goShip(order.id)">登记发货</view>
          </template>
          <!-- 已发货 -->
          <template v-if="order.status === '3'">
            <view class="foot-btn btn-line" @tap="goPickingDetail(order.id)">查看配货</view>
            <view class="state-pill state-blue">已发货</view>
          </template>
          <!-- 门店待收货 -->
          <template v-if="order.status === '4' || order.status === '7'">
            <view class="foot-btn btn-line" @tap="goPickingDetail(order.id)">查看配货</view>
            <view class="state-pill state-orange">门店签收中</view>
          </template>
          <!-- 已完结 -->
          <template v-if="order.status === '5'">
            <view class="foot-btn btn-line" @tap="goPickingDetail(order.id)">查看配货</view>
            <view class="state-pill state-green">已完成</view>
          </template>
          <!-- 履约异常 -->
          <view v-if="order.status === '6' || order.status === '8'" class="foot-btn btn-danger" @tap="goAbnormalDetail(order.orderNo)">
            查看异常
          </view>
        </view>
      </view>

      <!-- 加载提示 -->
      <view v-if="loadingMore" class="load-tip">加载中...</view>
      <view v-else-if="!hasMore && filteredOrders.length > 0 && !loading" class="load-tip">没有更多履约单了</view>

      <!-- 空状态 -->
      <EmptyState v-if="filteredOrders.length === 0 && !loading" title="暂无履约单" desc="中标后会自动生成履约单" />
      <view class="bottom-space"></view>
    </scroll-view>

    <!-- 自定义 TabBar -->
    <CustomTabBar ref="tabBarRef" />
  </view>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { onLoad, onShow } from '@dcloudio/uni-app'
import CustomTabBar from '../../../components/CustomTabBar.vue'
import EmptyState from '../../../components/EmptyState.vue'
import { getSupplierFulfillmentList, submitPicking } from '../../../utils/supplier-api.js'
import { getDictLabel } from "../../../utils/dict"

const tabBarRef = ref(null)
const tabs = ref(['全部', '待配货', '待发货', '已发货', '已完结'])
const currentTab = ref('全部')
const orders = ref([])
const loading = ref(false)
const loadingMore = ref(false)
const isRefreshing = ref(false)
const pageNum = ref(1)
const pageSize = ref(10)
const total = ref(0)
const hasMore = ref(true)

// 状态映射：value -> label（与后端 StatusEnum 保持一致）
// 状态流转: 0待配送 -> 1待配货 -> 2配货完成 -> 3已发货 -> 4门店待收货 -> 5已完结 -> 6履约异常
const statusMap = {
  '0': { label: '待配送', class: 'pending' },
  '1': { label: '待配货', class: 'pending' },
  '2': { label: '配货完成', class: 'shipping' },
  '3': { label: '已发货', class: 'transit' },
  '4': { label: '门店待收货', class: 'transit' },
  '5': { label: '已完结', class: 'completed' },
  '6': { label: '履约异常', class: 'exception' },
  '7': { label: '部分待收货', class: 'transit' },
  '8': { label: '部分异常', class: 'exception' }
}

function getDictLabelStr(categoryCode, value) {
  return getDictLabel(categoryCode, value, value)
}

// 获取状态显示文本
function getStatusLabel(status) {
  return statusMap[status]?.label || status
}

const filteredOrders = computed(() => {
  // 将后端返回的 status value 转换为 label 显示
  return orders.value.map(order => ({
    ...order,
    statusLabel: getStatusLabel(order.status)
  }))
})

function getStatusClass(status) {
  return statusMap[status]?.class || 'default'
}

// 状态 → 标签配色
function statusTagClass(status) {
  const cls = getStatusClass(status)
  if (cls === 'completed') return 'sc-tag-green'
  if (cls === 'exception') return 'sc-tag-red'
  if (cls === 'shipping') return 'sc-tag-blue'
  if (cls === 'transit') return 'sc-tag-purple'
  return 'sc-tag-orange'
}
// 单据时间：优先显示后端返回的创建时间，无数据时回退到从单号解析日期
function formatOrderTime(order) {
  if (order.createTime) {
    return order.createTime.replace('T', ' ').substring(0, 16)
  }
  return getOrderDate(order.orderNo)
}
function formatAmount(amount) {
  return amount.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

function goShip(id) {
  uni.navigateTo({ url: '/pages/supplier/shipping/index?id=' + id })
}

function goPicking(id) {
  uni.navigateTo({
    url: `/pages/supplier/fulfillment/picking?id=${id}`
  })
}

function goPickingDetail(id) {
  uni.navigateTo({
    url: `/pages/supplier/fulfillment/picking-detail?orderId=${id}`
  })
}

/**
 * 加载履约单列表
 * @param {boolean} isRefresh - 是否为刷新
 * @param {boolean} isLoadMore - 是否为加载更多
 */
async function loadOrders(isRefresh = false, isLoadMore = false) {
  if (isRefresh) {
    if (loading.value) return
    loading.value = true
    pageNum.value = 1
    hasMore.value = true
  } else if (isLoadMore) {
    if (loadingMore.value || !hasMore.value) return
    loadingMore.value = true
  }

  try {
    const params = {
      pageNum: pageNum.value,
      pageSize: pageSize.value
    }
    
    // 如果选择了非全部状态，添加 status 参数
    if (currentTab.value !== '全部') {
      const tabStatusMap = {
        // 待配货 = 待配送(0) + 待配货(1)：采购单创建后的初始状态是 0，
        // 系统不会单独写入 1，只查 1 会得到空列表
        '待配货': '0,1',
        '待发货': '2',
        '已发货': '3',
        '已完结': '5'
      }
      params.status = tabStatusMap[currentTab.value]
    }
    
    const res = await getSupplierFulfillmentList(params)
    
    if (res && res.code === 200 && res.data && res.data.records) {
      const records = res.data.records || []
      const totalCount = res.data.total || 0
      
      if (isLoadMore) {
        orders.value = [...orders.value, ...records]
      } else {
        orders.value = records
      }
      
      total.value = totalCount
      hasMore.value = orders.value.length < totalCount
      
      // 只有在非加载更多模式下才递增页码
      if (hasMore.value && !isLoadMore && !isRefresh) {
        pageNum.value++
      }
    }
  } catch (error) {
    console.error('加载履约单列表失败:', error)
    // request 层已弹后端 msg，这里只兜本地异常
    if (!error || !error.code) {
      uni.showToast({
        title: '加载失败',
        icon: 'none'
      })
    }
  } finally {
    if (isRefresh) {
      loading.value = false
    } else if (isLoadMore) {
      loadingMore.value = false
    }
  }
}

/**
 * 刷新列表（用于Tab切换和刷新）
 */
function refreshOrders() {
  // 必须把 Promise 返回出去：下拉刷新里调用了 refreshOrders().finally(...)，
  // 返回 undefined 会抛 TypeError，刷新状态卡住不恢复
  return loadOrders(true, false)
}

/**
 * Tab 切换时重新加载
 */
function handleTabChange(tab) {
  if (currentTab.value === tab) return
  currentTab.value = tab
  refreshOrders()
}

/**
 * 跳转到异常详情页面
 */
function goAbnormalDetail(orderNo) {
  uni.navigateTo({
    url: `/pages/supplier/fulfillment/abnormal?orderNo=${orderNo}`
  })
}

/**
 * 下拉刷新
 */
function onPullDownRefresh() {
  isRefreshing.value = true
  refreshOrders().finally(() => {
    isRefreshing.value = false
    uni.showToast({ title: '刷新成功', icon: 'success' })
  })
}

/**
 * 上拉加载更多
 */
function onReachBottom() {
  if (!hasMore.value || loadingMore.value || loading.value) return
  pageNum.value++
  loadOrders(false, true)
}

// 支持按 tab 参数预筛：tab=picking（待配货）/ tab=shipping（待发货）
onLoad((options) => {
  const tab = options?.tab
  if (tab === 'picking') currentTab.value = '待配货'
  else if (tab === 'shipping') currentTab.value = '待发货'
})

onMounted(() => {
  if (tabBarRef.value) {
    tabBarRef.value.onPageShow()
  }
  refreshOrders()
})

function onPageShow() {
  if (tabBarRef.value) {
    tabBarRef.value.onPageShow()
  }
  refreshOrders()
}

onShow(onPageShow)
</script>
<style scoped>
.page {
  display: flex;
  flex-direction: column;
  height: 100vh;
  background: #f5f6f8;
}

/* ========== 状态筛选 ========== */
.tabs-scroll {
  flex-shrink: 0;
  white-space: nowrap;
  padding: 16rpx 24rpx 0;
  box-sizing: border-box;
}

.tabs {
  display: inline-flex;
  gap: 16rpx;
}

.tab-chip {
  padding: 10rpx 28rpx;
  background: #ffffff;
  border-radius: 32rpx;
  font-size: 26rpx;
  color: #6b7280;
  box-shadow: 0 2rpx 8rpx rgba(17, 24, 39, 0.03);
  transition: all 0.2s;
}

.tab-chip.active {
  background: #eef3ff;
  color: #3b5bdb;
  font-weight: 600;
}

/* ========== 列表 ========== */
.list {
  flex: 1;
  min-height: 0;
  padding: 20rpx 24rpx 0;
  box-sizing: border-box;
}

.card {
  padding: 28rpx;
  margin-bottom: 24rpx;
  background: #ffffff;
  border-radius: 20rpx;
  box-shadow: 0 2rpx 12rpx rgba(17, 24, 39, 0.04);
}

/* 卡头 */
.card-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16rpx;
}

.head-left {
  flex: 1;
  min-width: 0;
}

.order-no {
  display: block;
  font-size: 30rpx;
  font-weight: 600;
  color: #111827;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.order-date {
  display: block;
  margin-top: 6rpx;
  font-size: 22rpx;
  color: #98a2b3;
}

/* 商品 + 金额 */
.product-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 20rpx;
  margin-top: 20rpx;
}

.product-info {
  flex: 1;
  min-width: 0;
}

.product-name {
  font-size: 28rpx;
  color: #1f2937;
  line-height: 1.4;
}

.store-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 10rpx;
  margin-top: 10rpx;
}

.store-tag {
  padding: 4rpx 14rpx;
  background: #f3f4f6;
  border-radius: 8rpx;
  font-size: 22rpx;
  color: #6b7280;
}

.store-tag-more {
  background: #eef3ff;
  color: #3b5bdb;
}

.amount-box {
  flex-shrink: 0;
  text-align: right;
}

.amount-label {
  display: block;
  font-size: 22rpx;
  color: #98a2b3;
}

.amount {
  display: block;
  margin-top: 4rpx;
  font-size: 32rpx;
  font-weight: 700;
  color: #3b5bdb;
}

/* 配送明细 */
.detail-block {
  margin-top: 20rpx;
  padding: 20rpx;
  background: #f8f9fb;
  border-radius: 12rpx;
}

.detail-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.detail-title {
  font-size: 24rpx;
  font-weight: 600;
  color: #5b6472;
}

.detail-count {
  font-size: 22rpx;
  color: #98a2b3;
}

.store-block {
  margin-top: 16rpx;
}

.store-line {
  display: flex;
  align-items: center;
  gap: 10rpx;
}

.store-bullet {
  width: 10rpx;
  height: 10rpx;
  border-radius: 50%;
  background: #3b5bdb;
  flex-shrink: 0;
}

.store-name {
  flex: 1;
  min-width: 0;
  font-size: 24rpx;
  font-weight: 500;
  color: #1f2937;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.store-qty {
  flex-shrink: 0;
  font-size: 22rpx;
  color: #6b7280;
}

.prod-line {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 16rpx;
  margin-top: 8rpx;
  padding-left: 20rpx;
}

.prod-name-box {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: baseline;
  flex-wrap: wrap;
}

.prod-name {
  font-size: 22rpx;
  color: #6b7280;
}

.prod-spec {
  font-size: 22rpx;
  color: #98a2b3;
}

.prod-qty {
  flex-shrink: 0;
  font-size: 22rpx;
  color: #1f2937;
}

/* 操作区 */
.card-foot {
  display: flex;
  align-items: center;
  gap: 16rpx;
  margin-top: 20rpx;
}

.foot-btn {
  flex: 1;
  height: 68rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 12rpx;
  font-size: 26rpx;
}

.btn-line {
  border: 1rpx solid #e5e7eb;
  color: #6b7280;
}

.btn-line:active {
  background: #f8f9fb;
}

.btn-primary {
  background: #3b5bdb;
  color: #ffffff;
  font-weight: 600;
}

.btn-primary:active {
  background: #2f4bc4;
}

.btn-danger {
  background: #feecec;
  color: #e5484d;
  font-weight: 500;
}

.btn-danger:active {
  background: #fddcdc;
}

.state-pill {
  flex-shrink: 0;
  height: 68rpx;
  padding: 0 28rpx;
  display: flex;
  align-items: center;
  border-radius: 12rpx;
  font-size: 24rpx;
  font-weight: 500;
}

.state-blue {
  background: #eef3ff;
  color: #3b5bdb;
}

.state-orange {
  background: #fff4e5;
  color: #d97706;
}

.state-green {
  background: #e9f9f1;
  color: #0e9f6e;
}

/* 加载提示 */
.load-tip {
  padding: 24rpx 0;
  text-align: center;
  font-size: 22rpx;
  color: #98a2b3;
}

.bottom-space {
  height: calc(140rpx + env(safe-area-inset-bottom));
}
</style>
