<template>
  <view class="page">
    <!-- 无订单上下文（首页常用功能直达）：给出明确引导，避免空白页 -->
    <view v-if="!id" class="empty-guide">
      <text class="empty-title">未获取到发货订单</text>
      <text class="empty-desc">请从「履约任务 → 待发货」选择订单后登记发货</text>
      <view class="empty-btn" @tap="goTaskList">去待发货列表</view>
    </view>

    <scroll-view v-else class="content" scroll-y>
      <!-- 单号头 -->
      <view class="head-card">
        <view class="head-top">
          <text class="head-no">{{ orderDetail.orderNo }}</text>
          <text class="sc-tag tag-green">配货完成</text>
        </view>
      </view>

      <!-- 配送模式说明 -->
      <view class="mode-card" :class="isCollectionMode ? 'mode-collection' : 'mode-direct'">
        <text class="mode-title">{{ isCollectionMode ? '集采集配模式' : '直配模式' }}</text>
        <text class="mode-desc">{{ isCollectionMode ? '请将货物发往总部仓，由总部分拣配送到各门店' : '请为每家门店分别填写发货信息，货物将直接送达门店' }}</text>
      </view>

      <!-- 集采集配：总部仓发货信息 -->
      <view v-if="isCollectionMode" class="card">
        <text class="card-title">总部仓发货信息</text>

        <view class="fixed-row">
          <text class="fixed-label">配送方式</text>
          <text class="fixed-value">{{ getDeliveryModeText(orderDetail.quoteDeliveryMode) }}</text>
          <text class="fixed-badge">报价承诺</text>
        </view>

        <view class="field" v-if="orderDetail.quoteDeliveryMode === 'EXPRESS' || orderDetail.quoteDeliveryMode === 'LOGISTICS'">
          <text class="field-label">物流公司</text>
          <picker mode="selector" :range="couriers" @change="onHqCourierChange">
            <view class="picker-display">
              <text :class="hqCourier ? 'picker-value' : 'picker-placeholder'">{{ hqCourier || '请选择物流公司' }}</text>
              <view class="picker-caret"></view>
            </view>
          </picker>
        </view>

        <view class="field" v-if="orderDetail.quoteDeliveryMode === 'EXPRESS' || orderDetail.quoteDeliveryMode === 'LOGISTICS'">
          <text class="field-label">物流单号</text>
          <input class="field-input" v-model="hqTrackingNo" placeholder="请输入运单号" />
        </view>

        <view class="field" v-if="orderDetail.quoteDeliveryMode !== 'EXPRESS' && orderDetail.quoteDeliveryMode !== 'LOGISTICS'">
          <text class="field-label">发货备注</text>
          <textarea class="field-textarea" v-model="hqRemark" placeholder="请输入发货备注（如预计到达时间等）" />
        </view>
      </view>

      <!-- 直配：每家门店发货表单 -->
      <template v-else>
        <view class="sec-title"><text>门店发货明细</text></view>
        <view class="card" v-for="(store, index) in orderDetail.storeShipments" :key="index">
          <view class="store-head">
            <view class="store-info">
              <text class="store-name">{{ store.storeName }}</text>
              <text class="store-addr">{{ store.storeAddress }}</text>
            </view>
            <text class="sc-tag" :class="store.shipStatus === 1 ? 'tag-green' : 'tag-orange'">{{ store.shipStatus === 1 ? '已发货' : '待发货' }}</text>
          </view>
          <text class="prod-count">共 {{ (store.products || []).length }} 种商品</text>

          <view class="form" v-if="store.shipStatus !== 1">
            <view class="field">
              <text class="field-label">配送方式</text>
              <picker mode="selector" :range="deliveryOptions" range-key="label"
                      :value="deliveryOptions.findIndex(o => o.value === storeDeliveryType[index])"
                      @change="(e) => onDeliveryTypeChange(e, index)">
                <view class="picker-display">
                  <text class="picker-value">{{ getDeliveryModeText(storeDeliveryType[index]) }}</text>
                  <view class="picker-caret"></view>
                </view>
              </picker>
            </view>

            <view class="field" v-if="storeDeliveryType[index] === 'EXPRESS' || storeDeliveryType[index] === 'LOGISTICS'">
              <text class="field-label">物流公司</text>
              <picker mode="selector" :range="couriers" @change="(e) => onCourierChange(e, index)">
                <view class="picker-display">
                  <text :class="storeCouriers[index] ? 'picker-value' : 'picker-placeholder'">{{ storeCouriers[index] || '请选择物流公司' }}</text>
                  <view class="picker-caret"></view>
                </view>
              </picker>
            </view>

            <view class="field" v-if="storeDeliveryType[index] === 'EXPRESS' || storeDeliveryType[index] === 'LOGISTICS'">
              <text class="field-label">物流单号</text>
              <input class="field-input" v-model="storeTrackingNos[index]" placeholder="请输入运单号" />
            </view>

            <view class="field" v-if="storeDeliveryType[index] !== 'EXPRESS' && storeDeliveryType[index] !== 'LOGISTICS'">
              <text class="field-label">配送备注</text>
              <textarea class="field-textarea" v-model="storeRemarks[index]" placeholder="请输入配送备注（如预计送达时间等）" />
            </view>
          </view>

          <view class="shipped-box" v-else>
            <view class="kv-row">
              <text class="kv-k">配送方式</text>
              <text class="kv-v">{{ getDeliveryModeText(store.deliveryType || '') }}</text>
            </view>
            <view class="kv-row" v-if="store.deliveryType === 'EXPRESS' || store.deliveryType === 'LOGISTICS'">
              <text class="kv-k">物流公司</text>
              <text class="kv-v">{{ store.logisticsCompany }}</text>
            </view>
            <view class="kv-row" v-if="store.deliveryType === 'EXPRESS' || store.deliveryType === 'LOGISTICS'">
              <text class="kv-k">物流单号</text>
              <text class="kv-v">{{ store.trackingNo }}</text>
            </view>
          </view>
        </view>
      </template>

      <view class="bottom-space"></view>
    </scroll-view>

    <!-- 底部操作栏（无订单上下文时不展示） -->
    <view v-if="id" class="bottom-bar">
      <view class="summary">
        <text v-if="isCollectionMode">发往总部仓</text>
        <text v-else>已完成 {{ getShippedCount() }}/{{ (orderDetail.storeShipments || []).length }} 家门店发货</text>
      </view>
      <view class="btn-primary" :class="{ disabled: !canSubmit }" @tap="confirmAllShip">
        <text>确认发货</text>
      </view>
    </view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getSupplierFulfillmentDetail, submitFulfillmentShip } from '@/utils/supplier-api'

const id = ref('')
const orderDetail = ref({
  id: 0,
  orderNo: '',
  status: '',
  totalAmount: 0,
  createTime: '',
  storeShipments: [],
  deliveryMode: '', // 配送模式: 0-直配 1-集采集配
  quoteDeliveryMode: '' // 报价单配送方式: EXPRESS/LOGISTICS/SELF_PICKUP/DOOR_TO_DOOR
})

const couriers = ['顺丰速运', '中通快递', '圆通速递', '申通快递', '韵达快递', 'EMS', '京东物流','其它']
const storeDeliveryType = ref([])
const storeCouriers = ref([])
const storeTrackingNos = ref([])
const storeRemarks = ref([])

// 集采集配模式的总部仓发货信息
const hqCourier = ref('')
const hqTrackingNo = ref('')
const hqRemark = ref('')

// 计算属性 - 是否为集采集配模式
const isCollectionMode = computed(() => {
  const mode = orderDetail.value.deliveryMode
  return mode === 1 || mode === '1'
})

const fetchDetail = async () => {
  try {
    const res = await getSupplierFulfillmentDetail(id.value)
    if (res.code === 200) {
      orderDetail.value = res.data
      // 初始化表单数据
      initFormData()
    }
  } catch (error) {
    // request 层已弹后端 msg，这里只兜本地异常
    if (!error || !error.code) uni.showToast({ title: '获取详情失败', icon: 'none' })
  }
}

const deliveryOptions = [
  { value: 'EXPRESS', label: '快递配送' },
  { value: 'LOGISTICS', label: '物流配送' },
  { value: 'SELF_PICKUP', label: '自提' },
  { value: 'DOOR_TO_DOOR', label: '送货上门' }
]

const initFormData = () => {
  // 直配模式下，默认使用报价单配送方式，但允许供应商修改
  storeDeliveryType.value = orderDetail.value.storeShipments.map(() =>
      orderDetail.value.quoteDeliveryMode || 'DOOR_TO_DOOR'
  )
  storeCouriers.value = orderDetail.value.storeShipments.map(() => '')
  storeTrackingNos.value = orderDetail.value.storeShipments.map(() => '')
  storeRemarks.value = orderDetail.value.storeShipments.map(() => '')
}

const onCourierChange = (e, index) => {
  storeCouriers.value[index] = couriers[e.detail.value]
}

const onDeliveryTypeChange = (e, index) => {
  storeDeliveryType.value[index] = deliveryOptions[e.detail.value].value
}

// 总部仓物流公司选择
const onHqCourierChange = (e) => {
  hqCourier.value = couriers[e.detail.value]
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

const canSubmit = computed(() => {
  // 集采集配模式：只需填写总部仓发货信息
  if (isCollectionMode.value) {
    // 快递或物流配送：需要物流公司和运单号
    if (orderDetail.value.quoteDeliveryMode === 'EXPRESS' || orderDetail.value.quoteDeliveryMode === 'LOGISTICS') {
      return hqCourier.value && hqTrackingNo.value
    }
    // 其他配送方式：不需要额外验证
    return true
  }
  
  // 直配模式：只要有门店且未全部发货即可
  const stores = orderDetail.value.storeShipments
  if (stores.length === 0) return false
  // 检查是否还有未发货的门店
  return stores.some(s => s.shipStatus !== 1)
})

const confirmAllShip = async () => {
  // 直配模式：先校验必填字段
  if (!isCollectionMode.value) {
    const stores = orderDetail.value.storeShipments
    for (let i = 0; i < stores.length; i++) {
      if (stores[i].shipStatus === 1) continue
      const type = storeDeliveryType.value[i]
      if (type === 'EXPRESS' || type === 'LOGISTICS') {
        if (!storeCouriers.value[i]) {
          uni.showToast({ title: `请选择${stores[i].storeName}的物流公司`, icon: 'none' })
          return
        }
        if (!storeTrackingNos.value[i]) {
          uni.showToast({ title: `请填写${stores[i].storeName}的物流单号`, icon: 'none' })
          return
        }
      }
    }
  }

  // 根据配送模式显示不同的确认提示
  const confirmMsg = isCollectionMode.value
    ? `确认将货物发往总部仓？`
    : `确认为 ${orderDetail.value.storeShipments.length} 家门店提交发货信息？`
  
  uni.showModal({
    title: '确认发货',
    content: confirmMsg,
    success: async (res) => {
      if (res.confirm) {
        uni.showLoading({ title: '提交中...' })
        try {
          let result
          
          // 集采集配模式：提交总部仓发货信息
          if (isCollectionMode.value) {
            result = await submitFulfillmentShip(id.value, {
              shipType: 'HQ_WAREHOUSE', // 标识为总部仓发货
              logisticsCompany: hqCourier.value,
              trackingNo: hqTrackingNo.value,
              remark: hqRemark.value
            })
          } else {
            // 直配模式：提交每家门店的发货信息
            const shipData = orderDetail.value.storeShipments.map((store, index) => ({
              storeId: store.storeId,
              deliveryType: storeDeliveryType.value[index],
              logisticsCompany: (storeDeliveryType.value[index] === 'EXPRESS' || storeDeliveryType.value[index] === 'LOGISTICS') ? storeCouriers.value[index] : null,
              trackingNo: (storeDeliveryType.value[index] === 'EXPRESS' || storeDeliveryType.value[index] === 'LOGISTICS') ? storeTrackingNos.value[index] : null,
              remark: (storeDeliveryType.value[index] !== 'EXPRESS' && storeDeliveryType.value[index] !== 'LOGISTICS') ? storeRemarks.value[index] : null
            }))

            result = await submitFulfillmentShip(id.value, { shipDetails: shipData })
          }
          
          if (result.code === 200) {
            uni.showToast({ title: '发货登记成功', icon: 'success' })
            setTimeout(() => uni.navigateBack(), 1500)
          } else {
            uni.showToast({ title: result.msg || '操作失败', icon: 'none' })
          }
        } catch (error) {
          // request 层已弹后端 msg，这里只兜本地异常
          if (!error || !error.code) uni.showToast({ title: '网络错误', icon: 'none' })
        } finally {
          uni.hideLoading()
        }
      }
    }
  })
}

// 参数在 onLoad 中读取（H5 下 getCurrentPages() 实例无 options 属性）
onLoad((options) => {
  id.value = options?.id || ''
  if (id.value) {
    fetchDetail()
  }
})
// 无订单上下文时引导到「待发货」列表（履约任务页预筛）
function goTaskList() {
  uni.redirectTo({ url: '/pages/supplier/fulfillment/index?tab=shipping' })
}

</script>

<style scoped>
.page {
  height: 100vh;
  display: flex;
  flex-direction: column;
  background: #f5f6f8;
  overflow: hidden;
}

/* 无订单上下文引导 */
.empty-guide {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 0 60rpx;
}

.empty-title {
  font-size: 32rpx;
  font-weight: 600;
  color: #333;
}

.empty-desc {
  margin-top: 16rpx;
  font-size: 26rpx;
  color: #999;
  text-align: center;
  line-height: 1.6;
}

.empty-btn {
  margin-top: 48rpx;
  padding: 20rpx 64rpx;
  border-radius: 40rpx;
  background: #10b981;
  color: #fff;
  font-size: 28rpx;
}

.content {
  flex: 1;
  height: 0;
  padding: 24rpx 24rpx 0;
  box-sizing: border-box;
}

/* 单号头 */
.head-card {
  background: #ffffff;
  border-radius: 20rpx;
  padding: 28rpx;
  box-shadow: 0 2rpx 12rpx rgba(17, 24, 39, 0.04);
}

.head-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.head-no {
  font-size: 30rpx;
  font-weight: 600;
  color: #111827;
}

.sc-tag {
  padding: 6rpx 16rpx;
  border-radius: 10rpx;
  font-size: 22rpx;
}

.tag-green { background: #e9f9f1; color: #0e9f6e; }
.tag-orange { background: #fff4e5; color: #d97706; }

/* 配送模式说明 */
.mode-card {
  margin-top: 24rpx;
  border-radius: 20rpx;
  padding: 28rpx;
}

.mode-collection {
  background: #eef3ff;
}

.mode-direct {
  background: #e9f9f1;
}

.mode-title {
  display: block;
  font-size: 28rpx;
  font-weight: 600;
  color: #1f2937;
}

.mode-collection .mode-title { color: #3b5bdb; }
.mode-direct .mode-title { color: #0e9f6e; }

.mode-desc {
  display: block;
  margin-top: 8rpx;
  font-size: 24rpx;
  color: #6b7280;
  line-height: 1.6;
}

/* 卡片 */
.card {
  margin-top: 24rpx;
  background: #ffffff;
  border-radius: 20rpx;
  padding: 28rpx;
  box-shadow: 0 2rpx 12rpx rgba(17, 24, 39, 0.04);
}

.card-title {
  display: block;
  font-size: 28rpx;
  font-weight: 600;
  color: #111827;
  margin-bottom: 8rpx;
}

.sec-title {
  padding: 28rpx 8rpx 0;
}

.sec-title text {
  font-size: 26rpx;
  font-weight: 600;
  color: #6b7280;
}

/* 固定配送方式行 */
.fixed-row {
  display: flex;
  align-items: center;
  gap: 16rpx;
  padding: 22rpx 0;
  border-bottom: 1rpx solid #f2f4f7;
}

.fixed-label {
  font-size: 25rpx;
  color: #6b7280;
}

.fixed-value {
  flex: 1;
  font-size: 26rpx;
  font-weight: 500;
  color: #1f2937;
}

.fixed-badge {
  padding: 4rpx 14rpx;
  background: #eef3ff;
  border-radius: 8rpx;
  font-size: 20rpx;
  color: #3b5bdb;
}

/* 表单字段 */
.field {
  padding: 22rpx 0;
  border-bottom: 1rpx solid #f2f4f7;
}

.field:last-child {
  border-bottom: none;
  padding-bottom: 4rpx;
}

.field-label {
  display: block;
  font-size: 24rpx;
  color: #98a2b3;
  margin-bottom: 12rpx;
}

.picker-display {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 56rpx;
}

.picker-value {
  font-size: 28rpx;
  color: #1f2937;
}

.picker-placeholder {
  font-size: 28rpx;
  color: #98a2b3;
}

.picker-caret {
  width: 12rpx;
  height: 12rpx;
  border-right: 3rpx solid #98a2b3;
  border-bottom: 3rpx solid #98a2b3;
  transform: rotate(45deg) translateY(-4rpx);
}

.field-input {
  height: 56rpx;
  font-size: 28rpx;
  color: #1f2937;
}

.field-textarea {
  width: 100%;
  height: 120rpx;
  font-size: 26rpx;
  color: #1f2937;
  line-height: 1.6;
  box-sizing: border-box;
}

/* 门店卡 */
.store-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16rpx;
}

.store-info {
  flex: 1;
  min-width: 0;
}

.store-name {
  display: block;
  font-size: 29rpx;
  font-weight: 600;
  color: #111827;
}

.store-addr {
  display: block;
  margin-top: 6rpx;
  font-size: 23rpx;
  color: #98a2b3;
  line-height: 1.5;
}

.prod-count {
  display: block;
  margin-top: 14rpx;
  padding: 10rpx 20rpx;
  background: #f8f9fb;
  border-radius: 10rpx;
  font-size: 23rpx;
  color: #6b7280;
}

.form {
  margin-top: 8rpx;
}

/* 已发货信息 */
.shipped-box {
  margin-top: 20rpx;
  background: #f8f9fb;
  border-radius: 16rpx;
  padding: 8rpx 24rpx;
}

.kv-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16rpx 0;
}

.kv-row + .kv-row {
  border-top: 1rpx solid #eceef2;
}

.kv-k {
  font-size: 24rpx;
  color: #98a2b3;
}

.kv-v {
  font-size: 25rpx;
  color: #1f2937;
}

/* 底部操作栏 */
.bottom-space {
  height: calc(160rpx + env(safe-area-inset-bottom));
}

.bottom-bar {
  display: flex;
  align-items: center;
  gap: 24rpx;
  padding: 20rpx 24rpx calc(20rpx + env(safe-area-inset-bottom));
  background: #ffffff;
  box-shadow: 0 -2rpx 16rpx rgba(17, 24, 39, 0.06);
}

.summary {
  flex: 1;
  min-width: 0;
}

.summary text {
  font-size: 24rpx;
  color: #6b7280;
}

.btn-primary {
  width: 300rpx;
  height: 88rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #3b5bdb;
  border-radius: 18rpx;
}

.btn-primary text {
  font-size: 29rpx;
  font-weight: 500;
  color: #ffffff;
}

.btn-primary:active {
  background: #3450c4;
}

.btn-primary.disabled {
  background: #c9d0dc;
}
</style>
