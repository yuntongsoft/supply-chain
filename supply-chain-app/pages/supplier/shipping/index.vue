<template>
  <view class="shipping-page">
    <scroll-view class="content-area" scroll-y>
      <view class="order-header">
        <view class="order-info">
          <text class="order-no">采购单号：{{ orderDetail.orderNo }}</text>
          <text class="status">配货完成</text>
        </view>
      </view>

      <view class="tip-box">
        <text class="tip-icon">💡</text>
        <text class="tip-text">请为每家门店分别登记发货信息</text>
      </view>

      <!-- 配送方式提示 -->
      <view class="delivery-mode-notice" v-if="orderDetail.quoteDeliveryMode">
        <text class="notice-icon">📋</text>
        <view class="notice-content">
          <text class="notice-title">报价配送方式</text>
          <text class="notice-value">{{ getDeliveryModeText(orderDetail.quoteDeliveryMode) }}</text>
        </view>
      </view>

      <view class="store-section" v-for="(store, index) in orderDetail.storeShipments" :key="index">
        <view class="store-header">
          <view class="store-icon">🏪</view>
          <view class="store-info">
            <text class="store-name">{{ store.storeName }}</text>
            <text class="store-address">{{ store.storeAddress }}</text>
          </view>
          <text class="store-status" :class="store.shipStatus === 1 ? 'shipped' : 'pending'">
            {{ store.shipStatus === 1 ? '已发货' : '待发货' }}
          </text>
        </view>

        <view class="product-summary">
          <text class="summary-text">共 {{ store.products.length }} 种商品</text>
        </view>

        <view class="shipping-form" v-if="store.shipStatus !== 1">
          <!-- 配送方式（固定显示，不可修改） -->
          <view class="form-item">
            <text class="form-label">配送方式</text>
            <view class="delivery-mode-fixed">
              <text class="fixed-icon">{{ getDeliveryModeIcon(orderDetail.quoteDeliveryMode) }}</text>
              <text class="fixed-text">{{ getDeliveryModeText(orderDetail.quoteDeliveryMode) }}</text>
              <text class="fixed-badge">报价承诺</text>
            </view>
          </view>

          <!-- 物流公司 -->
          <view class="form-item" v-if="storeDeliveryType[index] === 'EXPRESS'">
            <text class="form-label">物流公司</text>
            <picker mode="selector" :range="couriers" @change="(e) => onCourierChange(e, index)">
              <view class="picker-display">
                <text>{{ storeCouriers[index] || '请选择物流公司' }}</text>
                <text class="picker-arrow">▼</text>
              </view>
            </picker>
          </view>

          <!-- 物流单号 -->
          <view class="form-item" v-if="storeDeliveryType[index] === 'EXPRESS'">
            <text class="form-label">物流单号</text>
            <input
                class="form-input"
                v-model="storeTrackingNos[index]"
                placeholder="请输入运单号"
            />
          </view>

          <!-- 自配送备注 -->
          <view class="form-item" v-if="storeDeliveryType[index] !== 'EXPRESS'">
            <text class="form-label">配送备注</text>
            <textarea
                class="form-textarea"
                v-model="storeRemarks[index]"
                placeholder="请输入配送备注（如预计送达时间等）"
            />
          </view>
        </view>

        <view class="shipped-info" v-else>
          <view class="shipped-detail">
            <text class="detail-label">配送方式：</text>
            <text class="detail-value">{{ getDeliveryModeText(store.deliveryType || '') }}</text>
          </view>
          <view class="shipped-detail" v-if="store.deliveryType === 'EXPRESS'">
            <text class="detail-label">物流公司：</text>
            <text class="detail-value">{{ store.logisticsCompany }}</text>
          </view>
          <view class="shipped-detail" v-if="store.deliveryType === 'EXPRESS'">
            <text class="detail-label">物流单号：</text>
            <text class="detail-value">{{ store.trackingNo }}</text>
          </view>
        </view>
      </view>
    </scroll-view>

    <view class="bottom-bar">
      <view class="summary-left">
        <text class="summary-text">已完成 {{ getShippedCount() }}/{{ orderDetail.storeShipments.length }} 家门店发货</text>
      </view>
      <button class="confirm-btn" :disabled="!canSubmit" @click="confirmAllShip">确认全部发货</button>
    </view>
  </view>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { getSupplierFulfillmentDetail, submitFulfillmentShip } from '@/utils/supplier-api'

const id = ref('')
const orderDetail = ref({
  id: 0,
  orderNo: '',
  status: '',
  totalAmount: 0,
  createTime: '',
  storeShipments: [],
  quoteDeliveryMode: ''
})

const couriers = ['顺丰速运', '中通快递', '圆通速递', '申通快递', '韵达快递', 'EMS', '京东物流']
const storeDeliveryType = ref([])
const storeCouriers = ref([])
const storeTrackingNos = ref([])
const storeRemarks = ref([])

const fetchDetail = async () => {
  try {
    const res = await getSupplierFulfillmentDetail(id.value)
    if (res.code === 200) {
      orderDetail.value = res.data
      // 初始化表单数据
      initFormData()
    }
  } catch (error) {
    uni.showToast({ title: '获取详情失败', icon: 'none' })
  }
}

const initFormData = () => {
  // 直接使用报价单的配送方式，不再转换
  storeDeliveryType.value = orderDetail.value.storeShipments.map(() =>
      orderDetail.value.quoteDeliveryMode || 'EXPRESS'
  )
  storeCouriers.value = orderDetail.value.storeShipments.map(() => '')
  storeTrackingNos.value = orderDetail.value.storeShipments.map(() => '')
  storeRemarks.value = orderDetail.value.storeShipments.map(() => '')
}

const onCourierChange = (e, index) => {
  storeCouriers.value[index] = couriers[e.detail.value]
}

const getShippedCount = () => {
  return orderDetail.value.storeShipments.filter(s => s.shipStatus === 1).length
}

// 获取配送方式文本
const getDeliveryModeText = (mode) => {
  const modeMap = {
    'EXPRESS': '快递配送',
    'LOGISTICS': '物流配送',
    'SELF_PICKUP': '自提',
    'DOOR_TO_DOOR': '送货上门'
  }
  return modeMap[mode] || mode
}

// 获取配送方式图标
const getDeliveryModeIcon = (mode) => {
  const iconMap = {
    'EXPRESS': '📦',
    'LOGISTICS': '🚛',
    'SELF_PICKUP': '🏪',
    'DOOR_TO_DOOR': '🚚'
  }
  return iconMap[mode] || '📦'
}

const canSubmit = computed(() => {
  const stores = orderDetail.value.storeShipments
  for (let i = 0; i < stores.length; i++) {
    if (stores[i].shipStatus === 1) continue // 已发货跳过
    const type = storeDeliveryType.value[i]
    if (type === 'EXPRESS') {
      // 快递配送：需要选择物流公司和填写单号
      if (!storeCouriers.value[i] || !storeTrackingNos.value[i]) {
        return false
      }
    }
    // 其他配送方式不需要额外验证
  }
  return stores.length > 0
})

const confirmAllShip = async () => {
  uni.showModal({
    title: '确认发货',
    content: `确认为 ${orderDetail.value.storeShipments.length} 家门店提交发货信息？`,
    success: async (res) => {
      if (res.confirm) {
        uni.showLoading({ title: '提交中...' })
        try {
          // 收集所有门店的发货信息
          const shipData = orderDetail.value.storeShipments.map((store, index) => ({
            storeId: store.storeId,
            deliveryType: storeDeliveryType.value[index],
            logisticsCompany: storeDeliveryType.value[index] === 'EXPRESS' ? storeCouriers.value[index] : null,
            trackingNo: storeDeliveryType.value[index] === 'EXPRESS' ? storeTrackingNos.value[index] : null,
            remark: storeDeliveryType.value[index] !== 'EXPRESS' ? storeRemarks.value[index] : null
          }))

          const result = await submitFulfillmentShip(id.value, { shipDetails: shipData })
          if (result.code === 200) {
            uni.showToast({ title: '发货登记成功', icon: 'success' })
            setTimeout(() => uni.navigateBack(), 1500)
          } else {
            uni.showToast({ title: result.msg || '操作失败', icon: 'none' })
          }
        } catch (error) {
          uni.showToast({ title: '网络错误', icon: 'none' })
        } finally {
          uni.hideLoading()
        }
      }
    }
  })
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
.shipping-page {
  min-height: 100vh;
  background: #f5f6f8;
  padding-bottom: 140rpx;
}

.content-area {
  height: calc(100vh - 140rpx);
  padding: 24rpx;
}

.order-header {
  background: linear-gradient(135deg, #1a365d 0%, #2c5282 100%);
  border-radius: 20rpx;
  padding: 24rpx;
  margin-bottom: 20rpx;
}

.order-info {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.order-no {
  font-size: 28rpx;
  color: #fff;
  opacity: 0.9;
}

.status {
  font-size: 24rpx;
  color: #28a745;
  background: rgba(40, 167, 69, 0.2);
  padding: 8rpx 20rpx;
  border-radius: 20rpx;
}

.tip-box {
  display: flex;
  align-items: center;
  gap: 12rpx;
  background: #fff3cd;
  border: 1rpx solid #ffeeba;
  border-radius: 12rpx;
  padding: 16rpx 20rpx;
  margin-bottom: 24rpx;
}

.tip-icon {
  font-size: 32rpx;
}

.tip-text {
  font-size: 26rpx;
  color: #856404;
}

.delivery-mode-notice {
  display: flex;
  align-items: center;
  gap: 16rpx;
  background: linear-gradient(135deg, #dbeafe 0%, #bfdbfe 100%);
  border: 2rpx solid #93c5fd;
  border-radius: 16rpx;
  padding: 20rpx 24rpx;
  margin-bottom: 24rpx;
}

.notice-icon {
  font-size: 40rpx;
}

.notice-content {
  flex: 1;
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.notice-title {
  font-size: 26rpx;
  color: #1e40af;
  font-weight: 600;
}

.notice-value {
  font-size: 28rpx;
  color: #1e3a8a;
  font-weight: bold;
}

.store-section {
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
  padding-bottom: 16rpx;
  border-bottom: 1rpx solid #f0f0f0;
  margin-bottom: 16rpx;
}

.store-icon {
  font-size: 44rpx;
}

.store-info {
  flex: 1;
}

.store-name {
  font-size: 30rpx;
  font-weight: bold;
  color: #333;
  display: block;
}

.store-address {
  font-size: 24rpx;
  color: #999;
  margin-top: 6rpx;
  display: block;
}

.store-status {
  font-size: 24rpx;
  padding: 8rpx 20rpx;
  border-radius: 20rpx;

  &.pending {
    background: rgba(255, 193, 7, 0.2);
    color: #ffc107;
  }
  &.shipped {
    background: rgba(40, 167, 69, 0.2);
    color: #28a745;
  }
}

.product-summary {
  margin-bottom: 20rpx;
}

.summary-text {
  font-size: 24rpx;
  color: #666;
}

.shipping-form {
  background: #fafafa;
  border-radius: 12rpx;
  padding: 20rpx;
}

.form-item {
  margin-bottom: 20rpx;

  &:last-child {
    margin-bottom: 0;
  }
}

.form-label {
  font-size: 26rpx;
  color: #333;
  margin-bottom: 12rpx;
  display: block;
}

.delivery-mode-fixed {
  display: flex;
  align-items: center;
  gap: 12rpx;
  padding: 20rpx;
  background: linear-gradient(135deg, #f0f9ff 0%, #e0f2fe 100%);
  border: 2rpx solid #7dd3fc;
  border-radius: 12rpx;
}

.fixed-icon {
  font-size: 40rpx;
}

.fixed-text {
  flex: 1;
  font-size: 28rpx;
  color: #0369a1;
  font-weight: 600;
}

.fixed-badge {
  font-size: 22rpx;
  color: #ffffff;
  background: linear-gradient(135deg, #0ea5e9 0%, #0284c7 100%);
  padding: 6rpx 16rpx;
  border-radius: 20rpx;
  font-weight: 600;
}

.picker-display {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 20rpx;
  background: #fff;
  border: 1rpx solid #ddd;
  border-radius: 12rpx;
}

.picker-display text {
  font-size: 28rpx;
  color: #333;
}

.picker-arrow {
  font-size: 20rpx;
  color: #999;
}

.form-input, .form-textarea {
  width: 100%;
  padding: 20rpx;
  background: #fff;
  border: 1rpx solid #ddd;
  border-radius: 12rpx;
  font-size: 28rpx;
  box-sizing: border-box;
}

.form-input {
  height: 80rpx;
}

.form-textarea {
  height: 120rpx;
}

.shipped-info {
  background: #f0fff4;
  border: 1rpx solid #c6f6d5;
  border-radius: 12rpx;
  padding: 20rpx;
}

.shipped-detail {
  display: flex;
  margin-bottom: 10rpx;

  &:last-child {
    margin-bottom: 0;
  }
}

.detail-label {
  font-size: 24rpx;
  color: #666;
}

.detail-value {
  font-size: 24rpx;
  color: #333;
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

.summary-text {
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

  &:disabled {
    opacity: 0.5;
  }

  &:active:not(:disabled) {
    opacity: 0.8;
  }
}
</style>