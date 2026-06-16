<template>
  <view class="fulfillment-page">
    <!-- 顶部标题栏 -->
    <view class="page-header">
      <view class="header-bg"></view>
      <text class="header-title">履约单管理</text>
      <text class="header-subtitle">跟踪订单履约进度</text>
    </view>

    <!-- Tab 切换 -->
    <view class="tab-container">
      <scroll-view class="tab-scroll" scroll-x enhanced show-scrollbar="false">
        <view class="tab-bar">
          <view v-for="(tab, index) in tabs" :key="tab"
                class="tab-item"
                :class="{ active: currentTab === tab }"
                :style="{ animationDelay: index * 0.05 + 's' }"
                @click="handleTabChange(tab)">
            <text class="tab-text">{{ tab }}</text>
            <view class="tab-indicator" v-if="currentTab === tab"></view>
          </view>
        </view>
      </scroll-view>
    </view>

    <!-- 履约单列表 -->
    <scroll-view class="order-list" scroll-y enhanced show-scrollbar="false"
                 refresher-enabled
                 :refresher-triggered="isRefreshing"
                 @refresherrefresh="onPullDownRefresh"
                 @scrolltolower="onReachBottom"
                 :lower-threshold="100">
      <view v-for="(order, index) in filteredOrders" :key="order.id"
            class="order-card"
            :class="{ 'card-completed': order.status === '5' }"
            :style="{ animationDelay: index * 0.1 + 's' }">
        <!-- 卡片头部 -->
        <view class="card-header" :class="'header-' + getStatusClass(order.status)">
          <view class="header-left">
            <view class="order-icon">{{ getStatusIcon(order.status) }}</view>
            <view class="order-info">
              <text class="order-no">{{ order.orderNo }}</text>
              <text class="order-date">{{ getOrderDate(order.orderNo) }}</text>
            </view>
          </view>
          <view class="status-badge" :class="'status-' + getStatusClass(order.status)">
            <text class="status-dot"></text>
            <text class="status-text">{{ order.statusLabel }}</text>
          </view>
        </view>

        <!-- 商品信息 -->
        <view class="card-body">
          <view class="product-row">
            <view class="product-info">
              <text class="product-name">{{ order.productName }}</text>
              <view class="store-tags">
                <text v-for="(store, idx) in order.stores.slice(0, 2)" :key="idx" class="store-tag">
                  🏪 {{ store }}
                </text>
                <text v-if="order.stores.length > 2" class="more-tag">+{{ order.stores.length - 2 }}</text>
              </view>
            </view>
            <view class="amount-wrapper">
              <text class="amount-label">总金额</text>
              <text class="amount">¥{{ formatAmount(order.amount) }}</text>
            </view>
          </view>

          <!-- 门店明细 -->
          <view class="store-details">
            <view class="details-header">
              <text class="details-title">📍 配送明细</text>
              <text class="details-count">共{{ order.storeDetails.length }}家门店</text>
            </view>
            <view v-for="(store, idx) in order.storeDetails" :key="store.storeId || idx"
                  class="store-block"
                  :style="{ animationDelay: idx * 0.05 + 's' }">
              <!-- 门店标题 -->
              <view class="store-header">
                <view class="store-left">
                  <text class="store-bullet">●</text>
                  <text class="store-name">{{ store.name }}</text>
                </view>
                <text class="store-total">共{{ store.quantity }}件</text>
              </view>
              <!-- 商品列表 -->
              <view class="product-list">
                <view v-for="(product, pIdx) in store.products" :key="product.productId || pIdx"
                      class="product-item">
                  <text class="product-dot">◦</text>
                  <text class="product-name">{{ product.productName }}</text>
                  <text class="product-spec" v-if="product.specification">（{{ product.specification }}）</text>
                  <text class="product-qty">{{ product.quantity }}{{ getDictLabelStr('product_unit', product.unit) }}</text>
                </view>
              </view>
            </view>
          </view>

          <!-- 操作按钮 - 根据状态流转显示不同操作 -->
          <view class="card-action">
            <!-- 待配送(0)和待配货(1)状态显示配货按钮 -->
            <button v-if="order.status === '0' || order.status === '1'" 
                    class="btn-action btn-secondary"
                    @click="goPicking(order.id)">
              开始配货
            </button>
            <!-- 配货完成(2)状态显示发货按钮 -->
            <button v-else-if="order.status === '2'"
                    class="btn-action btn-primary"
                    @click="goShip(order.id)">
              登记发货
            </button>
            <!-- 已发货(3)状态 -->
            <view v-else-if="order.status === '3'" class="status-badge-shipped">
              已发货
            </view>
            <!-- 门店待收货(4)状态 -->
            <view v-else-if="order.status === '4'|| order.status === '7'" class="status-badge-transit">
              门店签收中
            </view>
            <!-- 已完结(5)状态 -->
            <view v-else-if="order.status === '5'" class="completed-badge">
              已完成
            </view>
            <!-- 履约异常(6)状态 - 点击可查看详情 -->
            <button v-else-if="order.status === '6' || order.status === '8' "
                    class="btn-action btn-exception"
                    @click="goAbnormalDetail(order.orderNo)">
              查看异常
            </button>
          </view>
        </view>
      </view>

      <!-- 加载更多提示 -->
      <view v-if="loadingMore" class="load-more-tip">
        <text>加载中...</text>
      </view>
      <view v-else-if="!hasMore && filteredOrders.length > 0 && !loading" class="load-more-tip">
        <text>没有更多履约单了</text>
      </view>

      <!-- 空状态 -->
      <view v-if="filteredOrders.length === 0 && !loading" class="empty-state">
        <view class="empty-icon-wrapper">
          <text class="empty-icon">📦</text>
        </view>
        <text class="empty-title">暂无履约单</text>
        <text class="empty-desc">中标后会自动生成履约单</text>
      </view>
    </scroll-view>

    <!-- 自定义 TabBar -->
    <CustomTabBar ref="tabBarRef" />
  </view>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import CustomTabBar from '../../../components/CustomTabBar.vue'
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
  '0': { label: '待配送', class: 'pending', icon: '⏳' },
  '1': { label: '待配货', class: 'pending', icon: '📋' },
  '2': { label: '配货完成', class: 'shipping', icon: '📦' },
  '3': { label: '已发货', class: 'transit', icon: '🚚' },
  '4': { label: '门店待收货', class: 'transit', icon: '📬' },
  '5': { label: '已完结', class: 'completed', icon: '✓' },
  '6': { label: '履约异常', class: 'exception', icon: '⚠️' },
  '7': { label: '部分待收货', class: 'transit', icon: '📬' },
  '8': { label: '部分异常', class: 'exception', icon: '⚠️' }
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

function getStatusIcon(status) {
  return statusMap[status]?.icon || '📄'
}

function getOrderDate(orderNo) {
  const match = orderNo.match(/PO(\d{4})(\d{2})(\d{2})/)
  if (match) {
    return `${match[1]}-${match[2]}-${match[3]}`
  }
  return ''
}

function formatAmount(amount) {
  return amount.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

function goShip(id) {
  uni.navigateTo({ url: '/pages/supplier/shipping/index?id=' + id })
}

function goPicking(id) {
  uni.showModal({
    title: '确认配货',
    content: '确认已完成配货？',
    confirmColor: '#1a365d',
    success: async (res) => {
      if (res.confirm) {
        try {
          const result = await submitPicking(id, {})
          if (result && result.code === 200) {
            uni.showToast({ title: '配货完成', icon: 'success' })
            loadOrders(true)
          } else {
            uni.showToast({ title: result?.msg || '操作失败', icon: 'none' })
          }
        } catch (error) {
          console.error('配货操作失败:', error)
          uni.showToast({ title: '操作失败', icon: 'none' })
        }
      }
    }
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
        '待配货': '1',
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
    uni.showToast({
      title: '加载失败',
      icon: 'none'
    })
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
  loadOrders(true, false)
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
.fulfillment-page {
  min-height: 100vh;
  background: linear-gradient(180deg, #f0f4ff 0%, #f9fafb 100%);
  padding-bottom: 160rpx;
  box-sizing: border-box;
  width: 100%;
}

/* 顶部标题栏 */
.page-header {
  background: linear-gradient(135deg, #1a365d 0%, #2c5282 50%, #1e40af 100%);
  padding: 48rpx 24rpx 32rpx;
  position: relative;
  overflow: hidden;
  box-sizing: border-box;
  width: 100%;
}

.header-bg {
  position: absolute;
  bottom: -150rpx;
  right: -100rpx;
  width: 500rpx;
  height: 300rpx;
  background: radial-gradient(ellipse, rgba(255,255,255,0.1) 0%, transparent 70%);
  border-radius: 50%;
}

.header-title {
  display: block;
  font-size: 48rpx;
  font-weight: bold;
  color: #ffffff;
  margin-bottom: 8rpx;
  position: relative;
  z-index: 1;
}

.header-subtitle {
  display: block;
  font-size: 24rpx;
  color: rgba(255, 255, 255, 0.8);
  position: relative;
  z-index: 1;
}

/* Tab 切换 */
.tab-container {
  background-color: #ffffff;
  box-shadow: 0 2rpx 8rpx rgba(0, 0, 0, 0.04);
  position: sticky;
  top: 0;
  z-index: 10;
}

.tab-scroll {
  white-space: nowrap;
  padding: 0 24rpx;
}

.tab-bar {
  display: inline-flex;
  gap: 12rpx;
  padding: 20rpx 0;
}

.tab-item {
  display: inline-flex;
  flex-direction: column;
  align-items: center;
  padding: 12rpx 28rpx;
  border-radius: 32rpx;
  background-color: #f3f4f6;
  position: relative;
  transition: all 0.3s ease;
  animation: fadeIn 0.3s ease-out forwards;
  opacity: 0;
}

@keyframes fadeIn {
  to {
    opacity: 1;
  }
}

.tab-item.active {
  background: linear-gradient(135deg, #1a365d 0%, #2c5282 100%);
  box-shadow: 0 4rpx 12rpx rgba(26, 54, 93, 0.3);
}

.tab-text {
  font-size: 26rpx;
  color: #6b7280;
  font-weight: 500;
  transition: all 0.3s ease;
}

.tab-item.active .tab-text {
  color: #ffffff;
  font-weight: 600;
}

.tab-indicator {
  position: absolute;
  bottom: 4rpx;
  width: 40rpx;
  height: 4rpx;
  background-color: #ffffff;
  border-radius: 2rpx;
}

/* 订单列表 */
.order-list {
  height: calc(100vh - 200rpx);
  padding: 24rpx;
  box-sizing: border-box;
  width: 100%;
}

.order-card {
  background-color: #ffffff;
  border-radius: 32rpx;
  overflow: hidden;
  margin-bottom: 24rpx;
  box-shadow: 0 4rpx 16rpx rgba(0, 0, 0, 0.06), 0 2rpx 8rpx rgba(0, 0, 0, 0.04);
  border: 2rpx solid transparent;
  animation: slideUp 0.5s ease-out forwards;
  opacity: 0;
  transform: translateY(20rpx);
}

@keyframes slideUp {
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

.card-completed {
  opacity: 0.7;
}

.card-header {
  padding: 24rpx;
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.header-pending {
  background: linear-gradient(135deg, #fef3c7 0%, #fde68a 100%);
}

.header-shipping {
  background: linear-gradient(135deg, #dbeafe 0%, #bfdbfe 100%);
}

.header-transit {
  background: linear-gradient(135deg, #f3e8ff 0%, #e9d5ff 100%);
}

.header-completed {
  background: linear-gradient(135deg, #f3f4f6 0%, #e5e7eb 100%);
}

.header-left {
  display: flex;
  align-items: center;
  gap: 16rpx;
  flex: 1;
  min-width: 0;
}

.order-icon {
  width: 64rpx;
  height: 64rpx;
  border-radius: 32rpx;
  background-color: rgba(255, 255, 255, 0.8);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 32rpx;
  flex-shrink: 0;
}

.order-info {
  display: flex;
  flex-direction: column;
  gap: 4rpx;
  flex: 1;
  min-width: 0;
}

.order-no {
  font-size: 26rpx;
  font-weight: bold;
  color: #1f2937;
}

.order-date {
  font-size: 22rpx;
  color: #6b7280;
}

.status-badge {
  display: flex;
  align-items: center;
  gap: 8rpx;
  padding: 8rpx 20rpx;
  border-radius: 24rpx;
  background-color: rgba(255, 255, 255, 0.9);
  flex-shrink: 0;
}

.status-dot {
  width: 12rpx;
  height: 12rpx;
  border-radius: 6rpx;
  animation: pulse 2s infinite;
}

@keyframes pulse {
  0%, 100% { opacity: 1; }
  50% { opacity: 0.5; }
}

.status-pending .status-dot { background-color: #f59e0b; }
.status-shipping .status-dot { background-color: #3b82f6; }
.status-transit .status-dot { background-color: #8b5cf6; }
.status-completed .status-dot { background-color: #10b981; }

.status-text {
  font-size: 22rpx;
  font-weight: 600;
  color: #374151;
}

.card-body {
  padding: 24rpx;
}

.product-row {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  margin-bottom: 24rpx;
  gap: 16rpx;
}

.product-info {
  flex: 1;
  min-width: 0;
}

.product-name {
  display: block;
  font-size: 30rpx;
  font-weight: bold;
  color: #1f2937;
  margin-bottom: 12rpx;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.store-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8rpx;
}

.store-tag {
  font-size: 20rpx;
  color: #6b7280;
  background-color: #f3f4f6;
  padding: 4rpx 12rpx;
  border-radius: 12rpx;
}

.more-tag {
  font-size: 20rpx;
  color: #9ca3af;
  background-color: #f9fafb;
  padding: 4rpx 12rpx;
  border-radius: 12rpx;
}

.amount-wrapper {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  flex-shrink: 0;
}

.amount-label {
  font-size: 22rpx;
  color: #9ca3af;
  margin-bottom: 4rpx;
}

.amount {
  font-size: 36rpx;
  font-weight: bold;
  color: #3b82f6;
}

.store-details {
  background: linear-gradient(135deg, #f9fafb 0%, #f3f4f6 100%);
  border-radius: 24rpx;
  padding: 24rpx;
  margin-bottom: 24rpx;
  box-sizing: border-box;
}

.details-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 16rpx;
}

.details-title {
  font-size: 24rpx;
  font-weight: 600;
  color: #374151;
}

.details-count {
  font-size: 22rpx;
  color: #9ca3af;
}

.store-block {
  background-color: #ffffff;
  border-radius: 16rpx;
  padding: 16rpx;
  margin-bottom: 16rpx;
  animation: fadeIn 0.3s ease-out forwards;
  opacity: 0;
}

.store-block:last-child {
  margin-bottom: 0;
}

.store-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding-bottom: 12rpx;
  border-bottom: 1rpx solid #e5e7eb;
  margin-bottom: 12rpx;
}

.store-left {
  display: flex;
  align-items: center;
  gap: 8rpx;
  flex: 1;
  min-width: 0;
}

.store-bullet {
  font-size: 16rpx;
  color: #3b82f6;
}

.store-name {
  font-size: 26rpx;
  color: #1f2937;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1;
}

.store-total {
  font-size: 22rpx;
  color: #6b7280;
  flex-shrink: 0;
  margin-left: 12rpx;
}

.product-list {
  display: flex;
  flex-direction: column;
  gap: 8rpx;
}

.product-item {
  display: flex;
  align-items: center;
  gap: 8rpx;
  padding: 8rpx 0;
}

.product-dot {
  font-size: 20rpx;
  color: #9ca3af;
}

.product-name {
  font-size: 24rpx;
  color: #374151;
  flex: 1;
}

.product-spec {
  font-size: 22rpx;
  color: #9ca3af;
}

.product-qty {
  font-size: 24rpx;
  color: #1f2937;
  font-weight: 600;
  flex-shrink: 0;
  margin-left: 8rpx;
}

.card-action {
  margin-top: 8rpx;
}

.btn-action {
  width: 100%;
  height: 88rpx;
  line-height: 88rpx;
  border-radius: 44rpx;
  font-size: 28rpx;
  font-weight: 600;
  border: none;
  padding: 0;
  margin: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12rpx;
}

.btn-primary {
  background: linear-gradient(135deg, #3b82f6 0%, #1a365d 100%);
  color: #ffffff;
  box-shadow: 0 8rpx 20rpx rgba(59, 130, 246, 0.3);
}

.btn-primary:active {
  transform: scale(0.98);
  box-shadow: 0 4rpx 12rpx rgba(59, 130, 246, 0.4);
}

.btn-secondary {
  background: linear-gradient(135deg, #f3f4f6 0%, #e5e7eb 100%);
  color: #6b7280;
}

.btn-info {
  background: linear-gradient(135deg, #8b5cf6 0%, #6366f1 100%);
  color: #ffffff;
  box-shadow: 0 8rpx 20rpx rgba(139, 92, 246, 0.3);
}

.btn-info:active {
  transform: scale(0.98);
  box-shadow: 0 4rpx 12rpx rgba(139, 92, 246, 0.4);
}

.btn-exception {
  background: linear-gradient(135deg, #fee2e2 0%, #fecaca 100%);
  color: #dc2626;
  box-shadow: 0 8rpx 20rpx rgba(220, 38, 38, 0.2);
  border: 2rpx solid #fca5a5;
}

.btn-exception:active {
  transform: scale(0.98);
  box-shadow: 0 4rpx 12rpx rgba(220, 38, 38, 0.3);
}

.btn-icon {
  font-size: 36rpx;
}

.completed-badge {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12rpx;
  padding: 24rpx;
  background: linear-gradient(135deg, #dcfce7 0%, #bbf7d0 100%);
  border-radius: 44rpx;
  color: #16a34a;
  font-size: 28rpx;
  font-weight: 600;
}

.status-badge-shipped {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12rpx;
  padding: 24rpx;
  background: linear-gradient(135deg, #d1fae5 0%, #a7f3d0 100%);
  border-radius: 44rpx;
  color: #059669;
  font-size: 28rpx;
  font-weight: 600;
}

.status-badge-transit {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12rpx;
  padding: 24rpx;
  background: linear-gradient(135deg, #dbeafe 0%, #bfdbfe 100%);
  border-radius: 44rpx;
  color: #3b82f6;
  font-size: 28rpx;
  font-weight: 600;
}
.header-exception{
  background: linear-gradient(135deg, #fee2e2 0%, #fecaca 100%);
}
.status-badge-exception {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12rpx;
  padding: 24rpx;
  background: linear-gradient(135deg, #fee2e2 0%, #fecaca 100%);
  border-radius: 44rpx;
  color: #dc2626;
  font-size: 28rpx;
  font-weight: 600;
}

.badge-icon {
  font-size: 40rpx;
  font-weight: bold;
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
