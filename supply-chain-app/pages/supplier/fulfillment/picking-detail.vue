<template>
  <view class="picking-detail-page">
    <!-- 加载状态 -->
    <view v-if="loading" class="loading-container">
      <text class="loading-text">加载中...</text>
    </view>

    <!-- 配货信息 -->
    <scroll-view v-else class="item-list" scroll-y enhanced show-scrollbar="false">
      <!-- 订单概要卡片：标题由导航栏承担，页面内只放单据信息 -->
      <view class="status-card">
        <view class="order-row">
          <text class="order-label">订单号</text>
          <text class="order-value">{{ orderInfo.orderNo }}</text>
        </view>
        <view class="status-row">
          <text class="status-label">订单状态</text>
          <text class="status-value" :class="'status-' + getStatusClass(orderInfo.status)">{{ getStatusLabel(orderInfo.status) }}</text>
        </view>
        <view class="status-row" v-if="orderInfo.createTime">
          <text class="status-label">下单时间</text>
          <text class="status-value">{{ formatTime(orderInfo.createTime) }}</text>
        </view>
      </view>

      <!-- 按门店分组展示 -->
      <view v-for="(group, gIndex) in groupedItems" :key="group.key" class="store-group">
        <!-- 门店分组标题 -->
        <view class="store-header">
          <image class="store-icon" src="/static/icon/store.png" mode="aspectFit"></image>
          <view class="store-info">
            <text class="store-name">{{ group.storeName }}</text>
            <text class="store-count">{{ (group.items || []).length }}种商品</text>
          </view>
        </view>

        <!-- 商品卡片 -->
        <view v-for="(item, index) in group.items" :key="item.itemId"
              class="item-card"
              :style="{ animationDelay: (gIndex * 0.05 + index * 0.03) + 's' }">
          <!-- 商品信息 -->
          <view class="item-header">
            <view class="item-info">
              <text class="item-name">{{ item.productName }}</text>
              <text class="item-spec" v-if="item.specification">规格: {{ item.specification }}</text>
            </view>
            <view class="item-qty">
              <text class="qty-label">采购数量</text>
              <text class="qty-value">{{ formatQty(item.quantity) }}{{ getUnitLabel(item.unit) }}</text>
            </view>
          </view>

          <!-- 实际发货数量 -->
          <view class="detail-row">
            <text class="detail-label">实际发货数量</text>
            <text class="detail-value" :class="{ 'value-warn': item.actualShippedQuantity && parseFloat(item.actualShippedQuantity) != parseFloat(item.quantity) }">
              {{ formatQty(item.actualShippedQuantity) }}{{ getUnitLabel(item.unit) }}
            </text>
          </view>

          <!-- 采购单价 -->
          <view class="detail-row" v-if="item.unitPrice">
            <text class="detail-label">采购单价</text>
            <text class="detail-value">¥{{ formatPrice(item.unitPrice) }}</text>
          </view>

          <!-- 小计金额（实际发货数量 × 单价） -->
          <view class="detail-row" v-if="item.unitPrice && item.actualShippedQuantity">
            <text class="detail-label">小计金额</text>
            <text class="detail-value price-value">¥{{ calcItemAmount(item) }}</text>
          </view>

          <!-- 包装物信息 -->
          <view v-if="hasPackagingInfo(item)" class="packaging-display">
            <view class="section-title">
              <text class="title-text">包装物信息</text>
            </view>
            <view class="packaging-grid">
              <view class="packaging-display-item" v-if="item.containerQuantity">
                <text class="packaging-label">包装物数量</text>
                <text class="packaging-value">{{ item.containerQuantity }}</text>
              </view>
              <view class="packaging-display-item" v-if="item.containerDepositPrice">
                <text class="packaging-label">押金单价</text>
                <text class="packaging-value">¥{{ item.containerDepositPrice }}</text>
              </view>
              <view class="packaging-display-item" v-if="item.grossWeight">
                <text class="packaging-label">毛重</text>
                <text class="packaging-value">{{ item.grossWeight }}kg</text>
              </view>
              <view class="packaging-display-item" v-if="item.netWeight">
                <text class="packaging-label">皮重</text>
                <text class="packaging-value">{{ item.netWeight }}kg</text>
              </view>
            </view>
            <!-- 押金金额 -->
            <view v-if="item.containerQuantity && item.containerDepositPrice" class="deposit-info">
              <text class="deposit-label">押金金额:</text>
              <text class="deposit-value">¥{{ calculateDeposit(item) }}</text>
            </view>
          </view>
        </view>
      </view>

      <!-- 金额汇总 -->
      <view class="summary-card" v-if="grandTotal > 0 || totalDeposit > 0">
        <view class="summary-header">
          <text class="summary-title">金额汇总</text>
        </view>
        <view class="summary-row">
          <text class="summary-label">门店数</text>
          <text class="summary-value">{{ groupedItems.length }}家</text>
        </view>
        <view class="summary-row">
          <text class="summary-label">商品种数</text>
          <text class="summary-value">{{ allItems.length }}种</text>
        </view>
        <view class="summary-row" v-if="grandTotal > 0">
          <text class="summary-label">商品总金额（按实际发货数量）</text>
          <text class="summary-value">¥{{ grandTotal.toFixed(2) }}</text>
        </view>
        <view class="summary-row" v-if="totalDeposit > 0">
          <text class="summary-label">押金总额</text>
          <text class="summary-value deposit-text">¥{{ totalDeposit.toFixed(2) }}</text>
        </view>
        <view class="summary-row total-row" v-if="grandTotal > 0 || totalDeposit > 0">
          <text class="summary-label">合计</text>
          <text class="summary-value total-value">¥{{ (grandTotal + totalDeposit).toFixed(2) }}</text>
        </view>
      </view>

      <!-- 底部占位 -->
      <view class="bottom-placeholder"></view>
    </scroll-view>

    <!-- 自定义 TabBar -->
    <CustomTabBar />
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getSupplierFulfillmentDetail } from '../../../utils/supplier-api.js'
import { getUnitLabel, formatQty } from '../../../utils/dict.js'

const orderId = ref(null)
const orderInfo = ref({})
const allItems = ref([])
const loading = ref(true)

const statusMap = {
  '0': '待配送',
  '1': '待配货',
  '2': '配货完成',
  '3': '已发货',
  '4': '门店待收货',
  '5': '已完结',
  '6': '履约异常',
  '7': '门店待收货',
  '8': '履约异常'
}

// 参数在 onLoad 中读取（H5 下 getCurrentPages() 实例无 options 属性）
onLoad((options) => {
  orderId.value = options?.orderId || options?.id || ''
  if (orderId.value) {
    loadDetail()
  } else {
    loading.value = false
    uni.showToast({ title: '参数错误', icon: 'none' })
  }
})

async function loadDetail() {
  try {
    loading.value = true
    const result = await getSupplierFulfillmentDetail(orderId.value)
    if (result && result.code === 200) {
      const data = result.data
      orderInfo.value = {
        orderNo: data.orderNo,
        status: data.status,
        createTime: data.createTime
      }
      // 后端按门店返回 storeShipments[].products，需展平后才能按门店分组展示
      const flatItems = []
      ;(data.storeShipments || []).forEach(store => {
        ;(store.products || []).forEach(product => {
          flatItems.push({
            ...product,
            storeId: store.storeId,
            storeName: store.storeName,
            storeAddress: store.storeAddress,
            // 详情接口字段名为 price，模板按 unitPrice 取值
            unitPrice: product.price
          })
        })
      })
      allItems.value = flatItems
    } else {
      uni.showToast({ title: result?.msg || '加载失败', icon: 'none' })
    }
  } catch (error) {
    console.error('加载配货详情失败:', error)
    // request 层已弹后端 msg，这里只兜本地异常
    if (!error || !error.code) uni.showToast({ title: '加载失败', icon: 'none' })
  } finally {
    loading.value = false
  }
}

// 按门店分组
const groupedItems = computed(() => {
  const storeMap = {}
  allItems.value.forEach(item => {
    const storeId = item.storeId || 0
    const storeName = item.storeName || '未分配门店'
    if (!storeMap[storeId]) {
      storeMap[storeId] = { key: `store-${storeId}`, storeName, storeId, items: [] }
    }
    storeMap[storeId].items.push(item)
  })
  return Object.values(storeMap)
})

function getStatusLabel(status) {
  return statusMap[status] || status
}

function getStatusClass(status) {
  if (['0', '1'].includes(status)) return 'pending'
  if (['2'].includes(status)) return 'shipping'
  if (['3', '4', '7'].includes(status)) return 'transit'
  if (['5'].includes(status)) return 'completed'
  return 'exception'
}

function formatTime(timeStr) {
  if (!timeStr) return '-'
  return timeStr.replace('T', ' ').substring(0, 16)
}

function hasPackagingInfo(item) {
  return item.containerQuantity || item.containerDepositPrice || item.grossWeight || item.netWeight
}

function calculateDeposit(item) {
  const qty = parseFloat(item.containerQuantity) || 0
  const price = parseFloat(item.containerDepositPrice) || 0
  return (qty * price).toFixed(2)
}

function formatPrice(price) {
  if (price == null) return '-'
  return parseFloat(price).toFixed(2)
}

function calcItemAmount(item) {
  const qty = parseFloat(item.actualShippedQuantity) || 0
  const price = parseFloat(item.unitPrice) || 0
  return (qty * price).toFixed(2)
}

// 总金额汇总
const grandTotal = computed(() => {
  return allItems.value.reduce((sum, item) => {
    const qty = parseFloat(item.actualShippedQuantity) || 0
    const price = parseFloat(item.unitPrice) || 0
    return sum + qty * price
  }, 0)
})

// 押金总额汇总
const totalDeposit = computed(() => {
  return allItems.value.reduce((sum, item) => {
    const qty = parseFloat(item.containerQuantity) || 0
    const price = parseFloat(item.containerDepositPrice) || 0
    return sum + qty * price
  }, 0)
})
</script>

<style lang="scss" scoped>
.picking-detail-page {
  min-height: 100vh;
  background: #f5f7fa;
}

.loading-container {
  display: flex;
  justify-content: center;
  align-items: center;
  padding: 120rpx 0;

  .loading-text {
    color: #999;
    font-size: 28rpx;
  }
}

.status-card {
  margin: 24rpx 24rpx 0;
  padding: 28rpx 32rpx;
  background: #fff;
  border-radius: 16rpx;
  box-shadow: 0 2rpx 12rpx rgba(0, 0, 0, 0.04);

  .order-row {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding-bottom: 20rpx;
    margin-bottom: 12rpx;
    border-bottom: 1rpx solid #f0f2f7;

    .order-label {
      font-size: 26rpx;
      color: #8a94a6;
    }

    .order-value {
      font-size: 30rpx;
      font-weight: 600;
      color: #1b2233;
      letter-spacing: 0.5rpx;
    }
  }

  .status-row {
    display: flex;
    justify-content: space-between;
    align-items: center;
    padding: 8rpx 0;

    .status-label {
      font-size: 28rpx;
      color: #666;
    }

    .status-value {
      font-size: 28rpx;
      font-weight: 600;

      &.status-pending { color: #e6a23c; }
      &.status-shipping { color: #409eff; }
      &.status-transit { color: #67c23a; }
      &.status-completed { color: #909399; }
      &.status-exception { color: #f56c6c; }
    }
  }
}

.item-list {
  height: 100vh;
}

.store-group {
  margin-top: 24rpx;
}

.store-header {
  display: flex;
  align-items: center;
  padding: 20rpx 32rpx;
  background: #eef3ff;
  margin: 0 24rpx;
  border-radius: 12rpx 12rpx 0 0;

  .store-icon {
    width: 40rpx;
    height: 40rpx;
    margin-right: 16rpx;
  }

  .store-info {
    flex: 1;
    display: flex;
    justify-content: space-between;
    align-items: center;
  }

  .store-name {
    font-size: 30rpx;
    font-weight: 600;
    color: #3b5bdb;
  }

  .store-count {
    font-size: 24rpx;
    color: #666;
  }
}

.item-card {
  margin: 0 24rpx;
  padding: 28rpx 28rpx 20rpx;
  background: #fff;
  border-bottom: 1rpx solid #f0f0f0;

  &:last-child {
    border-radius: 0 0 12rpx 12rpx;
    border-bottom: none;
    margin-bottom: 16rpx;
  }
}

.item-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  margin-bottom: 20rpx;

  .item-info {
    flex: 1;
    margin-right: 20rpx;
  }

  .item-name {
    font-size: 30rpx;
    font-weight: 600;
    color: #333;
    display: block;
    margin-bottom: 6rpx;
  }

  .item-spec {
    font-size: 24rpx;
    color: #999;
  }

  .item-qty {
    text-align: right;

    .qty-label {
      font-size: 22rpx;
      color: #999;
      display: block;
    }

    .qty-value {
      font-size: 30rpx;
      font-weight: 700;
      color: #3b5bdb;
    }
  }
}

.detail-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 16rpx 20rpx;
  background: #f8fafc;
  border-radius: 8rpx;
  margin-bottom: 16rpx;

  .detail-label {
    font-size: 26rpx;
    color: #666;
  }

  .detail-value {
    font-size: 28rpx;
    font-weight: 600;
    color: #333;

    &.value-warn {
      color: #e6a23c;
    }
  }
}

.packaging-display {
  margin-top: 12rpx;

  .section-title {
    display: flex;
    align-items: center;
    margin-bottom: 16rpx;

    .title-icon {
      font-size: 28rpx;
      margin-right: 8rpx;
    }

    .title-text {
      font-size: 26rpx;
      color: #666;
      font-weight: 500;
    }
  }
}

.packaging-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 16rpx;
}

.packaging-display-item {
  flex: 1;
  min-width: 45%;
  padding: 16rpx 20rpx;
  background: #f8fafc;
  border-radius: 8rpx;

  .packaging-label {
    font-size: 22rpx;
    color: #999;
    display: block;
    margin-bottom: 6rpx;
  }

  .packaging-value {
    font-size: 28rpx;
    font-weight: 600;
    color: #333;
  }
}

.deposit-info {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  margin-top: 12rpx;
  padding: 8rpx 16rpx;
  background: #fff8e6;
  border-radius: 6rpx;

  .deposit-label {
    font-size: 24rpx;
    color: #999;
    margin-right: 8rpx;
  }

  .deposit-value {
    font-size: 28rpx;
    font-weight: 600;
    color: #e6a23c;
  }
}

.price-value {
  color: #e6a23c !important;
}

.summary-card {
  margin: 24rpx;
  padding: 28rpx 32rpx;
  background: #fff;
  border-radius: 16rpx;
  box-shadow: 0 2rpx 12rpx rgba(0, 0, 0, 0.04);

  .summary-header {
    display: flex;
    align-items: center;
    margin-bottom: 20rpx;
    padding-bottom: 16rpx;
    border-bottom: 1rpx solid #f0f0f0;

    .summary-icon {
      font-size: 32rpx;
      margin-right: 10rpx;
    }

    .summary-title {
      font-size: 30rpx;
      font-weight: 600;
      color: #333;
    }
  }

  .summary-row {
    display: flex;
    justify-content: space-between;
    align-items: center;
    padding: 10rpx 0;

    .summary-label {
      font-size: 26rpx;
      color: #666;
    }

    .summary-value {
      font-size: 28rpx;
      color: #333;
      font-weight: 500;
    }

    .deposit-text {
      color: #409eff;
    }

    &.total-row {
      margin-top: 12rpx;
      padding-top: 16rpx;
      border-top: 1rpx solid #f0f0f0;

      .summary-label {
        font-size: 28rpx;
        font-weight: 600;
        color: #333;
      }

      .total-value {
        font-size: 34rpx;
        font-weight: 700;
        color: #e6a23c;
      }
    }
  }
}

.bottom-placeholder {
  height: 120rpx;
}
</style>
