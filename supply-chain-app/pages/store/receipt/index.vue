<template>
  <view class="receipt-page">
    <!-- Tab切换栏 -->
    <view class="tab-bar">
      <view 
        v-for="(tab, index) in tabs" 
        :key="index"
        class="tab-item"
        :class="{ active: currentTab === index }"
        @click="switchTab(index)"
      >
        <text class="tab-text">{{ tab.label }}</text>
        <view v-if="tab.count > 0" class="tab-badge">{{ tab.count }}</view>
      </view>
    </view>

    <!-- 收货列表 -->
    <scroll-view
        class="receipt-list"
        scroll-y
        refresher-enabled
        :refresher-triggered="isRefreshing"
        @refresherrefresh="onRefresh"
        @scrolltolower="loadMore"
        :lower-threshold="100"
    >
      <view
          v-for="(order, index) in receiveOrders"
          :key="order.id"
          class="receipt-card"
      >
        <!-- 卡片头部 -->
        <view class="card-header">
          <text class="po-no">{{ order.poNo }}</text>
          <view class="status-badge" :style="getStatusBadgeStyle(order.status)">
            {{ order.status }}
          </view>
        </view>

        <!-- 供应商信息 -->
        <view class="supplier-info">
          <text class="supplier-text">供应商: {{ order.supplierName }}</text>
          <text class="ship-time">发货时间: {{ order.shipTime }}</text>
        </view>

        <!-- 商品明细列表 -->
        <view class="goods-list">
          <view class="goods-header">
            <text class="goods-header-title">📦 商品明细</text>
            <text class="goods-count">共{{ order.items.length }}种商品</text>
          </view>
          <view
              v-for="(item, itemIndex) in order.items"
              :key="item.id || itemIndex"
              class="goods-item"
          >
            <view class="goods-item-info">
              <text class="goods-name">{{ item.productName }}</text>
              <text class="goods-spec" v-if="item.specification">{{ item.specification }}</text>
            </view>
            <view class="goods-item-qty">
              <view class="qty-row">
                <text class="qty-label">约定</text>
                <text class="qty-value">{{ item.quantity }} {{ getDictLabelStr('product_unit', item.unit )}}</text>
              </view>
              <!-- ⭐ 已收货订单只显示实收，不可编辑 -->
              <view class="qty-row" v-if="order.originalStatus === '5'">
                <text class="qty-label">实收</text>
                <text class="qty-value received">{{ item.actualQty || item.quantity }} {{getDictLabelStr('product_unit', item.unit)}}</text>
              </view>
              <!-- ⭐ 待收货订单可编辑 -->
              <view class="qty-row" v-else>
                <text class="qty-label">实收</text>
                <view class="qty-control">
                  <button class="qty-btn minus" @tap="decreaseQty(order.id, item.id)">-</button>
                  <input
                      class="qty-input"
                      type="number"
                      :value="getActualQty(order, item.id)"
                      @input="onItemQtyInput($event, order, item)"
                  />
                  <button class="qty-btn plus" @tap="increaseQty(order.id, item.id)">+</button>
                </view>
              </view>
            </view>
          </view>
        </view>

        <!-- ⭐ 已收货订单不显示备注和按钮 -->
        <template v-if="order.originalStatus !== '5'">
          <!-- 备注输入 -->
          <view class="remark-section">
            <text class="remark-label">到货备注 (如破损、缺货)</text>
            <textarea
                class="remark-input"
                v-model="order.remark"
                placeholder="请填写验货情况..."
                maxlength="200"
            ></textarea>
          </view>

          <!-- 操作按钮 -->
          <view class="action-buttons">
            <button class="btn-abnormal" @tap="handleReportAbnormal(order)">异常反馈</button>
            <button class="btn-confirm" @tap="handleConfirmReceive(order)">确认收货</button>
          </view>
        </template>
        
        <!-- ⭐ 已收货订单显示收货信息 -->
        <view v-else class="received-info">
          <text class="received-label">已确认收货</text>
          <text v-if="order.receiveTime" class="receive-time">收货时间：{{ order.receiveTime }}</text>
        </view>
      </view>

      <!-- 加载更多提示 -->
      <view v-if="loadingMore" class="load-more-tip">
        <text>加载中...</text>
      </view>
      <view v-else-if="!hasMore && receiveOrders.length > 0 && !loading" class="load-more-tip">
        <text>没有更多数据了</text>
      </view>

      <!-- 空状态 -->
      <view v-if="receiveOrders.length === 0 && !loading" class="empty-state">
		<image class="empty-icon" src="/static/icon/empty.png" mode="aspectFill"></image>
        <text class="empty-text">暂无待收货订单</text>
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
import { getPendingReceivingList, confirmReceiving } from '../../../utils/store-receipt-api'
import { getDictLabel } from '../../../utils/dict'

const tabBarRef = ref(null)
const isRefreshing = ref(false)
const loading = ref(false)
const loadingMore = ref(false)
const currentTab = ref(0)
const pageNum = ref(1)
const pageSize = 10
const hasMore = ref(true)

// Tab配置
const tabs = ref([
  { label: '全部', status: null, count: 0 },    // ⭐ 不传status查询全部
  { label: '待收货', status: '4', count: 0 },  // ⭐ 门店待收货
  { label: '已收货', status: '5', count: 0 }  // ⭐ 已完结
])

// 待收货订单列表
const receiveOrders = ref([])

function getDictLabelStr(categoryCode, value){
  return getDictLabel(categoryCode, value, value)
}

/**
 * 加载待收货列表
 * @param {boolean} isLoadMore - 是否为加载更多
 */
async function fetchPendingList(isLoadMore = false) {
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
    const params = {
      pageNum: pageNum.value,
      pageSize: pageSize
    }
    
    // ⭐ 根据Tab筛选状态
    const tabStatus = tabs.value[currentTab.value].status
    if (tabStatus) {
      params.status = tabStatus
    }
    
    const res = await getPendingReceivingList(params)
    
    if (res.code === 200 && res.data) {
      const records = res.data.records || []
      const total = res.data.total || 0
      
      // 转换数据格式，适配页面显示
      const mappedOrders = records.map(order => {
        const itemsWithQty = (order.items || []).map(item => ({
          ...item,
          actualQty: item.actualQty || item.quantity || 0
        }))

        return {
          id: order.id,
          poNo: order.orderNo,
          supplierName: order.supplierName,
          status: getDictLabel('purchase_order_status', order.status),
          shipTime: formatShipTime(order.createTime),
          remark: '',
          items: itemsWithQty,
          originalStatus: order.status
        }
      })
      
      if (isLoadMore) {
        receiveOrders.value = [...receiveOrders.value, ...mappedOrders]
      } else {
        receiveOrders.value = mappedOrders
      }
      
      // 判断是否还有更多数据
      hasMore.value = receiveOrders.value.length < total
      
      // 只有在非加载更多模式下才递增页码（加载更多时已在前面递增）
      if (hasMore.value && !isLoadMore) {
        pageNum.value++
      }
    }
  } catch (e) {
    console.error('获取待收货列表失败', e)
    uni.showToast({
      title: '加载失败，请重试',
      icon: 'none'
    })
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
    fetchPendingList(true)
  }
}

/**
 * ⭐ 更新Tab计数
 */
function updateTabCounts(total) {
  tabs.value.forEach((tab, index) => {
    if (index === currentTab.value) {
      tab.count = total
    }
  })
}

/**
 * 格式化发货时间
 */
function formatShipTime(timeStr) {
  if (!timeStr) return ''
  const date = new Date(timeStr)
  const month = (date.getMonth() + 1).toString().padStart(2, '0')
  const day = date.getDate().toString().padStart(2, '0')
  const hours = date.getHours().toString().padStart(2, '0')
  const minutes = date.getMinutes().toString().padStart(2, '0')
  return `${month}-${day} ${hours}:${minutes}`
}

/**
 * ⭐ 切换Tab
 */
function switchTab(index) {
  if (currentTab.value === index) return
  currentTab.value = index
  // 重置分页和列表
  pageNum.value = 1
  hasMore.value = true
  receiveOrders.value = []
  fetchPendingList(false)
}

/**
 * 下拉刷新
 */
function onRefresh() {
  isRefreshing.value = true
  pageNum.value = 1
  hasMore.value = true
  fetchPendingList(false).finally(() => {
    isRefreshing.value = false
    uni.showToast({ title: '刷新成功', icon: 'success' })
  })
}

/**
 * 获取指定商品的实际收货数量
 */
function getActualQty(order, itemId) {
  const item = order.items.find(i => i.id === itemId)
  return item ? (item.actualQty || item.quantity || 0) : 0
}

/**
 * 增加实际收货数量
 */
function increaseQty(orderId, itemId) {
  const order = receiveOrders.value.find(o => o.id === orderId)
  if (order) {
    const item = order.items.find(i => i.id === itemId)
    if (item) {
      if (!item.actualQty) item.actualQty = item.quantity || 0
      item.actualQty++
    }
  }
}

/**
 * 减少实际收货数量
 */
function decreaseQty(orderId, itemId) {
  const order = receiveOrders.value.find(o => o.id === orderId)
  if (order) {
    const item = order.items.find(i => i.id === itemId)
    if (item) {
      if (!item.actualQty) item.actualQty = item.quantity || 0
      if (item.actualQty > 0) item.actualQty--
    }
  }
}

/**
 * 处理单个商品数量输入
 */
function onItemQtyInput(event, order, item) {
  const val = parseFloat(event.detail.value)
  if (isNaN(val) || val < 0) {
    item.actualQty = item.quantity || 0
  } else {
    item.actualQty = val
  }
}

function getStatusBadgeStyle(status) {
  const map = {
    '配货完成': 'background-color: #3b82f6; color: #ffffff;',
    '配送中': 'background-color: #f97316; color: #ffffff;',
    '待发货': 'background-color: #6b7280; color: #ffffff;'
  }
  return map[status] || 'background-color: #6b7280; color: #ffffff;'
}

/**
 * 处理异常反馈
 */
function handleReportAbnormal(order) {
  uni.navigateTo({
    url: `/pages/store/mine/abnormal-submit?orderId=${order.id}`
  })
}

/**
 * 处理确认收货
 */
async function handleConfirmReceive(order) {
  const itemCount = order.items.length
  const totalQty = order.items.reduce((sum, item) => sum + (item.actualQty || item.quantity || 0), 0)

  uni.showModal({
    title: '确认收货',
    content: `确认收货 ${itemCount} 种商品，共 ${totalQty} 件？`,
    confirmColor: '#3b82f6',
    success: async (res) => {
      if (res.confirm) {
        try {
          uni.showLoading({ title: '提交中...' })

          const confirmData = {
            items: order.items.map(item => ({
              orderItemId: item.id,
              receivedQuantity: parseFloat(item.actualQty || item.quantity),
              qualityStatus: 'QUALIFIED'
            })),
            remark: order.remark || ''
          }

          await confirmReceiving(order.id, confirmData)

          uni.hideLoading()
          uni.showToast({ title: '收货确认成功', icon: 'success' })

          // 刷新列表
          pageNum.value = 1
          hasMore.value = true
          await fetchPendingList(false)
        } catch (e) {
          uni.hideLoading()
          console.error('确认收货失败', e)
          uni.showToast({
            title: e.message || '操作失败，请重试',
            icon: 'none'
          })
        }
      }
    }
  })
}

onMounted(() => {
  if (tabBarRef.value) {
    tabBarRef.value.onPageShow()
  }
  fetchPendingList(false)
})

function onPageShow() {
  if (tabBarRef.value) {
    tabBarRef.value.onPageShow()
  }
  // 页面显示时刷新列表
  pageNum.value = 1
  hasMore.value = true
  fetchPendingList(false)
}

onShow(onPageShow)
</script>

<style scoped>
.receipt-page {
  min-height: 100vh;
  background-color: #f5f6fa;
  box-sizing: border-box;
  width: 100%;
}

/* ⭐ Tab切换栏 */
.tab-bar {
  display: flex;
  background-color: #ffffff;
  padding: 20rpx 24rpx;
  gap: 16rpx;
  box-shadow: 0 2rpx 8rpx rgba(0, 0, 0, 0.04);
  position: sticky;
  top: 0;
  z-index: 10;
}

.tab-item {
  flex: 1;
  text-align: center;
  padding: 16rpx 0;
  border-radius: 12rpx;
  background-color: #f3f4f6;
  position: relative;
  transition: all 0.3s;
}

.tab-item.active {
  background: linear-gradient(135deg, #1a365d 0%, #2c5282 100%);
}

.tab-text {
  font-size: 28rpx;
  color: #6b7280;
  font-weight: 500;
}

.tab-item.active .tab-text {
  color: #ffffff;
  font-weight: bold;
}

.tab-badge {
  position: absolute;
  top: -8rpx;
  right: -8rpx;
  min-width: 32rpx;
  height: 32rpx;
  line-height: 32rpx;
  text-align: center;
  background-color: #ef4444;
  color: #ffffff;
  font-size: 20rpx;
  border-radius: 16rpx;
  padding: 0 8rpx;
}

.tab-item.active .tab-badge {
  background-color: #ffffff;
  color: #1a365d;
}

.receipt-list {
  padding: 24rpx 24rpx 160rpx 24rpx;
  box-sizing: border-box;
  width: 100%;
  height: calc(100vh - 80rpx);
}

.receipt-card {
  background-color: #ffffff;
  border-radius: 24rpx;
  overflow: hidden;
  margin-bottom: 24rpx;
  box-shadow: 0 2rpx 8rpx rgba(0, 0, 0, 0.04);
  border: 1rpx solid #dbeafe;
  box-sizing: border-box;
  width: 100%;
}

.card-header {
  background-color: #eff6ff;
  padding: 20rpx 24rpx;
  display: flex;
  justify-content: space-between;
  align-items: center;
  box-sizing: border-box;
}

.po-no {
  font-size: 26rpx;
  font-weight: bold;
  color: #1e40af;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1;
  margin-right: 16rpx;
}

.status-badge {
  font-size: 20rpx;
  padding: 6rpx 16rpx;
  border-radius: 20rpx;
  font-weight: bold;
  flex-shrink: 0;
}

.supplier-info {
  padding: 16rpx 24rpx;
  display: flex;
  justify-content: space-between;
  align-items: center;
  background-color: #f9fafb;
  border-bottom: 1rpx solid #e5e7eb;
  box-sizing: border-box;
}

.supplier-text {
  font-size: 24rpx;
  color: #6b7280;
  flex: 1;
}

.ship-time {
  font-size: 22rpx;
  color: #9ca3af;
  flex-shrink: 0;
}

.goods-list {
  padding: 0 24rpx;
  box-sizing: border-box;
}

.goods-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 20rpx 0;
  border-bottom: 1rpx solid #f3f4f6;
}

.goods-header-title {
  font-size: 26rpx;
  font-weight: bold;
  color: #374151;
}

.goods-count {
  font-size: 22rpx;
  color: #9ca3af;
}

.goods-item {
  padding: 20rpx 0;
  border-bottom: 1rpx solid #f3f4f6;
}

.goods-item:last-child {
  border-bottom: none;
}

.goods-item-info {
  margin-bottom: 16rpx;
}

.goods-name {
  font-size: 28rpx;
  font-weight: bold;
  color: #1f2937;
  display: block;
  margin-bottom: 4rpx;
}

.goods-spec {
  font-size: 22rpx;
  color: #9ca3af;
}

.goods-item-qty {
  display: flex;
  justify-content: space-between;
  align-items: center;
  background-color: #f9fafb;
  border-radius: 12rpx;
  padding: 12rpx 16rpx;
}

.qty-row {
  display: flex;
  align-items: center;
  gap: 12rpx;
}

.qty-label {
  font-size: 22rpx;
  color: #6b7280;
  flex-shrink: 0;
  width: 50rpx;
}

.qty-value {
  font-size: 26rpx;
  font-weight: bold;
  color: #1f2937;
  flex-shrink: 0;
}

.qty-value.received {
  color: #065f46;
  background-color: #d1fae5;
  padding: 4rpx 12rpx;
  border-radius: 8rpx;
}

.qty-control {
  display: flex;
  align-items: center;
  gap: 16rpx;
  flex-shrink: 0;
}

.qty-btn {
  width: 56rpx;
  height: 56rpx;
  line-height: 56rpx;
  text-align: center;
  border-radius: 12rpx;
  font-size: 28rpx;
  font-weight: bold;
  padding: 0;
  border: none;
  flex-shrink: 0;
}

.qty-btn.minus {
  background-color: #f3f4f6;
  color: #9ca3af;
}

.qty-btn.plus {
  background-color: #dbeafe;
  color: #3b82f6;
}

.qty-input {
  width: 100rpx;
  text-align: center;
  font-size: 28rpx;
  font-weight: bold;
  color: #1f2937;
  height: 56rpx;
  flex-shrink: 0;
  padding: 0;
  margin: 0;
}

.remark-section {
  padding: 0 24rpx 24rpx;
  box-sizing: border-box;
}

.remark-label {
  font-size: 24rpx;
  color: #6b7280;
  display: block;
  margin-bottom: 12rpx;
}

.remark-input {
  width: 100%;
  height: 140rpx;
  background-color: #f9fafb;
  border: none;
  border-radius: 16rpx;
  padding: 20rpx;
  font-size: 26rpx;
  color: #1f2937;
  box-sizing: border-box;
}

.action-buttons {
  display: flex;
  gap: 16rpx;
  padding: 0 24rpx 24rpx;
  box-sizing: border-box;
}

.btn-abnormal,
.btn-confirm {
  flex: 1;
  height: 72rpx;
  line-height: 72rpx;
  text-align: center;
  border-radius: 16rpx;
  font-size: 26rpx;
  font-weight: bold;
  border: none;
  padding: 0;
  margin: 0;
  box-sizing: border-box;
}

.btn-abnormal {
  background-color: #ffffff;
  color: #ef4444;
  border: 2rpx solid #fecaca;
}

.btn-confirm {
  background: linear-gradient(135deg, #1a365d 0%, #2c5282 100%);
  color: #ffffff;
  box-shadow: 0 4rpx 12rpx rgba(26, 54, 93, 0.3);
}

/* ⭐ 已收货信息 */
.received-info {
  display: flex;
  flex-direction: column;
  gap: 12rpx;
  padding: 24rpx;
  background: linear-gradient(135deg, #d1fae5 0%, #a7f3d0 100%);
  border-radius: 16rpx;
  margin: 0 24rpx 24rpx;
}

.received-label {
  font-size: 28rpx;
  font-weight: bold;
  color: #065f46;
  text-align: center;
}

.receive-time {
  font-size: 24rpx;
  color: #065f46;
  text-align: center;
  opacity: 0.8;
}

/* 加载更多提示 */
.load-more-tip {
  text-align: center;
  padding: 24rpx 0;
  font-size: 24rpx;
  color: #9ca3af;
}

.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 200rpx 0;
}

.empty-icon {
  width: 150rpx;
  height: 150rpx;
  margin-bottom: 24rpx;
  opacity: 0.6;
}

.empty-text {
  font-size: 28rpx;
  color: #9ca3af;
}
</style>