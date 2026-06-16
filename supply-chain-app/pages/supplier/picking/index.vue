<template>
  <view class="picking-page">
    <view class="header-info">
      <view class="order-info">
        <text class="order-no">采购单号：{{ orderDetail.orderNo }}</text>
        <text class="status" :class="getStatusClass(orderDetail.status)">{{ getStatusLabel(orderDetail.status) }}</text>
      </view>
      <view class="total-info">
        <text class="label">订单金额</text>
        <text class="amount">¥{{ formatAmount(orderDetail.totalAmount) }}</text>
      </view>
    </view>

    <scroll-view class="store-list" scroll-y>
      <view class="store-card" v-for="(store, index) in orderDetail.storeShipments" :key="index">
        <view class="store-header">
          <view class="store-icon">🏪</view>
          <view class="store-info">
            <text class="store-name">{{ store.storeName }}</text>
            <text class="store-address">{{ store.storeAddress }}</text>
          </view>
        </view>

        <view class="product-list">
          <view class="product-item" v-for="(product, pIndex) in store.products" :key="pIndex">
            <view class="product-info">
              <text class="product-name">{{ product.productName }}</text>
              <text class="product-spec">{{ product.specification }}/{{ getDictLabelStr('product_unit', product.unit) }}</text>
            </view>
            <view class="product-qty">
              <text class="label">要货数量</text>
              <text class="value">{{ product.quantity }}</text>
            </view>
            <view class="product-price">
              <text class="label">单价</text>
              <text class="value">¥{{ formatAmount(product.price) }}</text>
            </view>
            <view class="product-subtotal">
              <text class="label">小计</text>
              <text class="value">¥{{ formatAmount(product.subtotal) }}</text>
            </view>
          </view>
        </view>

        <view class="store-summary">
          <text class="summary-text">共 {{ store.products.length }} 种商品，合计 ¥{{ formatAmount(getStoreTotal(store)) }}</text>
        </view>
      </view>
    </scroll-view>

    <view class="bottom-bar">
      <view class="summary-left">
        <text class="summary-label">共 {{ getTotalStores() }} 家门店，{{ getTotalProducts() }} 种商品</text>
      </view>
      <button class="confirm-btn" @click="confirmPicking">确认配货完成</button>
    </view>
  </view>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { getSupplierFulfillmentDetail, submitPicking } from '@/utils/supplier-api'
import { getDictLabel } from "../../../utils/dict"

const id = ref('')
const orderDetail = ref({
  id: 0,
  orderNo: '',
  status: '',
  totalAmount: 0,
  createTime: '',
  storeShipments: []
})

const getDictLabelStr = (categoryCode, value) => {
  return getDictLabel(categoryCode, value, value)
}

const fetchDetail = async () => {
  try {
    const res = await getSupplierFulfillmentDetail(id.value)
    if (res.code === 200) {
      orderDetail.value = res.data
    }
  } catch (error) {
    uni.showToast({ title: '获取详情失败', icon: 'none' })
  }
}

const confirmPicking = async () => {
  uni.showModal({
    title: '确认配货',
    content: '确认已完成所有门店的商品配货？',
    success: async (res) => {
      if (res.confirm) {
        try {
          const result = await submitPicking(id.value, {})
          if (result.code === 200) {
            uni.showToast({ title: '配货完成', icon: 'success' })
            setTimeout(() => uni.navigateBack(), 1500)
          }
        } catch (error) {
          uni.showToast({ title: '配货失败', icon: 'none' })
        }
      }
    }
  })
}

const getStatusLabel = (status) => {
  const map = {
    '0': '待配送',
    '1': '待配货',
    '2': '配货完成',
    '3': '已发货',
    '4': '门店待收货',
    '5': '已完结',
    '6': '履约异常'
  }
  return map[status] || status
}

const getStatusClass = (status) => {
  const map = {
    '0': 'status-pending',
    '1': 'status-pending',
    '2': 'status-processing',
    '3': 'status-shipped',
    '4': 'status-receiving',
    '5': 'status-completed',
    '6': 'status-error'
  }
  return map[status] || ''
}

const formatAmount = (amount) => {
  if (!amount) return '0.00'
  return Number(amount).toFixed(2)
}

const getStoreTotal = (store) => {
  return store.products.reduce((sum, p) => sum + (Number(p.subtotal) || 0), 0)
}

const getTotalStores = () => {
  return orderDetail.value.storeShipments.length
}

const getTotalProducts = () => {
  return orderDetail.value.storeShipments.reduce((sum, s) => sum + s.products.length, 0)
}

onMounted(() => {
  const pages = getCurrentPages()
  const currentPage = pages[pages.length - 1]
  id.value = currentPage.options?.id || ''
  if (id.value) {
    fetchDetail()
  }
})
</script>

<style lang="scss">
.picking-page {
  min-height: 100vh;
  background: #f5f6f8;
  padding-bottom: 140rpx;
}

.header-info {
  background: linear-gradient(135deg, #1a365d 0%, #2c5282 100%);
  padding: 32rpx;
  color: #fff;
}

.order-info {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 20rpx;
}

.order-no {
  font-size: 28rpx;
  opacity: 0.9;
}

.status {
  font-size: 24rpx;
  padding: 8rpx 20rpx;
  border-radius: 20rpx;

  &.status-pending {
    background: rgba(255, 193, 7, 0.2);
    color: #ffc107;
  }
  &.status-processing {
    background: rgba(40, 167, 69, 0.2);
    color: #28a745;
  }
  &.status-shipped {
    background: rgba(0, 123, 255, 0.2);
    color: #007bff;
  }
  &.status-receiving {
    background: rgba(138, 109, 255, 0.2);
    color: #8a6dff;
  }
  &.status-completed {
    background: rgba(40, 167, 69, 0.2);
    color: #28a745;
  }
  &.status-error {
    background: rgba(220, 53, 69, 0.2);
    color: #dc3545;
  }
}

.total-info {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
}

.total-info .label {
  font-size: 26rpx;
  opacity: 0.8;
}

.total-info .amount {
  font-size: 48rpx;
  font-weight: bold;
}

.store-list {
  padding: 24rpx;
  height: calc(100vh - 280rpx);
}

.store-card {
  background: #fff;
  border-radius: 20rpx;
  padding: 24rpx;
  margin-bottom: 24rpx;
  box-shadow: 0 4rpx 20rpx rgba(0, 0, 0, 0.05);
}

.store-header {
  display: flex;
  align-items: center;
  gap: 16rpx;
  padding-bottom: 20rpx;
  border-bottom: 1rpx solid #f0f0f0;
  margin-bottom: 20rpx;
}

.store-icon {
  font-size: 48rpx;
}

.store-info {
  flex: 1;
}

.store-name {
  font-size: 32rpx;
  font-weight: bold;
  color: #333;
  display: block;
}

.store-address {
  font-size: 24rpx;
  color: #999;
  margin-top: 8rpx;
  display: block;
}

.product-list {
  margin-bottom: 20rpx;
}

.product-item {
  display: flex;
  align-items: center;
  padding: 16rpx 0;
  border-bottom: 1rpx solid #f8f8f8;

  &:last-child {
    border-bottom: none;
  }
}

.product-info {
  flex: 2;
}

.product-name {
  font-size: 28rpx;
  color: #333;
  display: block;
}

.product-spec {
  font-size: 22rpx;
  color: #999;
  margin-top: 6rpx;
  display: block;
}

.product-qty, .product-price, .product-subtotal {
  flex: 1;
  text-align: right;
}

.product-qty .label, .product-price .label, .product-subtotal .label {
  font-size: 22rpx;
  color: #999;
  display: block;
}

.product-qty .value {
  font-size: 28rpx;
  color: #333;
  font-weight: 500;
}

.product-price .value, .product-subtotal .value {
  font-size: 28rpx;
  color: #e74c3c;
  font-weight: 500;
}

.store-summary {
  text-align: right;
}

.summary-text {
  font-size: 26rpx;
  color: #666;
}

.bottom-bar {
  position: fixed;
  bottom: 0;
  left: 0;
  right: 0;
  background: #fff;
  padding: 20rpx 32rpx;
  display: flex;
  justify-content: space-between;
  align-items: center;
  box-shadow: 0 -4rpx 20rpx rgba(0, 0, 0, 0.05);
}

.summary-left {
  flex: 1;
}

.summary-label {
  font-size: 24rpx;
  color: #666;
}

.confirm-btn {
  background: linear-gradient(135deg, #2c5282 0%, #1a365d 100%);
  color: #fff;
  border: none;
  border-radius: 40rpx;
  padding: 24rpx 48rpx;
  font-size: 28rpx;
  font-weight: bold;

  &:active {
    opacity: 0.8;
  }
}
</style>