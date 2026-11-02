<template>
  <view class="picking-page">
    <!-- 单据信息：页面标题已由导航栏承担，这里只保留单号，不再重复标题 -->
    <view v-if="orderInfo.orderNo" class="order-bar">
      <text class="order-label">订单号</text>
      <text class="order-no">{{ orderInfo.orderNo }}</text>
    </view>

    <!-- 加载状态 -->
    <view v-if="loading" class="loading-container">
      <text class="loading-text">加载中...</text>
    </view>

    <!-- 无订单上下文（深链/首页直达）不发请求、不允许确认配货，提示来源页 -->
    <view v-else-if="invalidContext" class="loading-container">
      <text class="loading-text">未获取到订单信息</text>
      <text class="loading-text">请从「履约任务」列表选择待配货订单进入</text>
      <button class="btn-cancel" style="margin-top: 24rpx;" @tap="goBack">去待配货列表</button>
    </view>

    <!-- 商品列表（按门店分组） -->
    <scroll-view v-else class="item-list" scroll-y enhanced show-scrollbar="false">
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
        <view class="ship-qty-section">
          <view class="ship-qty-row">
            <text class="ship-qty-label">实际发货数量</text>
            <input class="ship-qty-input"
                   type="digit"
                   v-model="item.actualShippedQuantity"
                   :placeholder="String(item.quantity || 0)" />
            <text class="ship-qty-unit">{{ getUnitLabel(item.unit) }}</text>
          </view>
          <text v-if="getQtyTip(item)" class="ship-qty-tip">
            {{ getQtyTip(item) }}
          </text>
        </view>

        <!-- 包装物信息输入 -->
        <view class="packaging-section">
          <view class="section-title">
            <text class="title-text">包装物信息（选填）</text>
          </view>

          <view class="packaging-grid">
            <!-- 包装物数量 -->
            <view class="packaging-item">
              <text class="packaging-label">包装物数量（如：框/件）</text>
              <input class="packaging-input"
                     type="digit"
                     v-model="item.containerQuantity"
                     placeholder="0"
                     @input="onPackagingChange(item)" />
            </view>

            <!-- 押金单价 -->
            <view class="packaging-item">
              <text class="packaging-label">押金单价(元)</text>
              <input class="packaging-input"
                     type="digit"
                     v-model="item.containerDepositPrice"
                     placeholder="0.00"
                     @input="onPackagingChange(item)" />
            </view>

            <!-- 毛重 -->
            <view class="packaging-item">
              <text class="packaging-label">毛重(kg)</text>
              <input class="packaging-input"
                     type="digit"
                     v-model="item.grossWeight"
                     placeholder="0.00"
                     @input="onPackagingChange(item)" />
            </view>

            <!-- 净重 -->
            <view class="packaging-item">
              <text class="packaging-label">皮重(kg)</text>
              <input class="packaging-input"
                     type="digit"
                     v-model="item.netWeight"
                     placeholder="0.00"
                     @input="onPackagingChange(item)" />
            </view>
          </view>

          <!-- 押金金额计算 -->
          <view v-if="item.containerQuantity && item.containerDepositPrice" class="deposit-info">
            <text class="deposit-label">押金金额:</text>
            <text class="deposit-value">¥{{ calculateDeposit(item) }}</text>
          </view>
        </view>
        </view>
      </view>

      <!-- 底部占位 -->
      <view class="bottom-placeholder"></view>
    </scroll-view>

    <!-- 底部操作栏（无上下文/加载失败时禁用主操作） -->
    <view v-if="!loading && !invalidContext" class="bottom-bar">
      <button class="btn-cancel" @tap="goBack">取消</button>
      <button class="btn-confirm" :loading="submitting" @tap="submitPicking">确认配货</button>
    </view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getSupplierFulfillmentDetail, submitPicking as submitPickingApi } from '../../../utils/supplier-api.js'
import { getUnitLabel, formatQty } from '../../../utils/dict.js'

const orderId = ref(null)
const orderInfo = ref({})
const allItems = ref([])
const loading = ref(true)
const submitting = ref(false)
// 缺少订单上下文或加载失败时置真，隐藏操作栏并给出引导
const invalidContext = ref(false)

// 参数在 onLoad 中读取（H5 下 getCurrentPages() 实例无 options 属性）
onLoad((options) => {
  const id = options?.id || ''
  orderId.value = id
  // 无 orderId（深链直达）不得请求空详情，也不得展示「确认配货」
  if (!id) {
    loading.value = false
    invalidContext.value = true
    return
  }
  loadOrderDetail()
})

/**
 * 按门店分组商品（直配模式按门店分组，集采集配统一显示总部仓）
 */
const groupedItems = computed(() => {
  const mode = String(orderInfo.value.deliveryMode == null ? '0' : orderInfo.value.deliveryMode)
  if (mode === '1') {
    // 集采集配模式：统一发往总部仓
    return [{
      key: 'hq',
      storeName: '总部仓（集采集配）',
      items: allItems.value
    }]
  }
  // 直配模式：按门店分组
  const groups = {}
  allItems.value.forEach(item => {
    const storeName = item.storeName || '未知门店'
    const storeId = item.storeId || 0
    const key = `store_${storeId}`
    if (!groups[key]) {
      groups[key] = { key, storeName, items: [] }
    }
    groups[key].items.push(item)
  })
  return Object.values(groups)
})

async function loadOrderDetail() {
  loading.value = true
  try {
    const res = await getSupplierFulfillmentDetail(orderId.value)
    if (res && res.code === 200 && res.data) {
      orderInfo.value = res.data
      // 后端按门店返回 storeShipments[].products，这里展平为配货明细并保留门店信息
      const flatItems = []
      ;(res.data.storeShipments || []).forEach(store => {
        ;(store.products || []).forEach(product => {
          flatItems.push({
            ...product,
            storeId: store.storeId,
            storeName: store.storeName,
            storeAddress: store.storeAddress,
            actualShippedQuantity: product.actualShippedQuantity || '',
            containerQuantity: '',
            containerDepositPrice: '',
            grossWeight: '',
            netWeight: ''
          })
        })
      })
      allItems.value = flatItems
    } else {
      invalidContext.value = true
      uni.showToast({ title: res?.msg || '加载失败', icon: 'none' })
    }
  } catch (error) {
    console.error('加载订单详情失败:', error)
    invalidContext.value = true
    if (!error || !error.code) uni.showToast({ title: '加载失败', icon: 'none' })
  } finally {
    loading.value = false
  }
}

function onPackagingChange(item) {
  // 触发响应式更新
}

/**
 * 实发数量只能提示，提交前必须硬校验，0 数量不能被当成有效配货
 */
function getQtyTip(item) {
  const raw = String(item.actualShippedQuantity == null ? '' : item.actualShippedQuantity).trim()
  if (!raw) return ''
  const qty = parseFloat(raw)
  if (isNaN(qty)) return '实际发货数量需为数字'
  if (qty <= 0) return '实际发货数量需大于 0'
  const purchase = parseFloat(item.quantity) || 0
  if (purchase > 0 && qty > purchase) return `发货数量不能超过采购数量 ${purchase}`
  if (qty !== purchase) return '发货数量与采购数量不一致'
  return ''
}

function calculateDeposit(item) {
  const qty = parseFloat(item.containerQuantity) || 0
  const price = parseFloat(item.containerDepositPrice) || 0
  return (qty * price).toFixed(2)
}

function goBack() {
  // 深链直达时无上一页，回退失败则进入「待配货」列表
  const pages = getCurrentPages()
  if (pages.length > 1) uni.navigateBack()
  else uni.redirectTo({ url: '/pages/supplier/fulfillment/index?tab=picking' })
}

async function submitPicking() {
  if (submitting.value) return

  // 实发数量为 0 时不能提交，否则采购单会以 0 数量配货完成
  const invalid = allItems.value.find(item => {
    const raw = String(item.actualShippedQuantity == null ? '' : item.actualShippedQuantity).trim()
    if (!raw) return false
    const qty = parseFloat(raw)
    return isNaN(qty) || qty <= 0
  })
  if (invalid) {
    uni.showToast({
      title: `“${invalid.productName}”的实际发货数量需大于 0`,
      icon: 'none',
      duration: 2500
    })
    return
  }

  uni.showModal({
    title: '确认配货',
    content: '确认已完成配货？提交后可在详情页查看。',
    confirmColor: '#3b5bdb',
    success: async (modalRes) => {
      if (!modalRes.confirm) return

      submitting.value = true
      try {
        // 构建提交数据（所有商品都提交，包含实际发货数量）
        const items = allItems.value.map(item => ({
          purchaseOrderItemId: item.itemId,
          actualShippedQuantity: item.actualShippedQuantity || null,
          containerQuantity: item.containerQuantity || null,
          containerDepositPrice: item.containerDepositPrice || null,
          grossWeight: item.grossWeight || null,
          netWeight: item.netWeight || null
        }))

        const result = await submitPickingApi(orderId.value, { items, remark: '' })
        if (result && result.code === 200) {
          uni.showToast({ title: '配货完成', icon: 'success' })
          setTimeout(() => {
            uni.navigateBack()
          }, 1500)
        } else {
          uni.showToast({ title: result?.msg || '操作失败', icon: 'none' })
        }
      } catch (error) {
        console.error('配货操作失败:', error)
        // request 层已弹后端 msg，这里只兜本地异常
        if (!error || !error.code) uni.showToast({ title: '操作失败', icon: 'none' })
      } finally {
        submitting.value = false
      }
    }
  })
}
</script>

<style lang="scss" scoped>
.picking-page {
  min-height: 100vh;
  background: #f5f7fa;
  padding-bottom: env(safe-area-inset-bottom);
}

.order-bar {
  display: flex;
  align-items: center;
  padding: 22rpx 32rpx;
  background: #ffffff;
  border-bottom: 1rpx solid #f0f2f6;

  .order-label {
    font-size: 24rpx;
    color: #8a94a6;
    margin-right: 12rpx;
    flex-shrink: 0;
  }

  .order-no {
    flex: 1;
    font-size: 28rpx;
    color: #1f2937;
    font-variant-numeric: tabular-nums;
  }
}

.loading-container {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 100rpx 0;
  height: 400rpx;

  .loading-text {
    color: #909399;
    font-size: 28rpx;
  }
}

.ship-qty-section {
  margin: 16rpx 0;
  padding: 20rpx 24rpx;
  background: #fff8e1;
  border-radius: 12rpx;
  border: 1rpx solid #ffe082;
}

.ship-qty-row {
  display: flex;
  align-items: center;
  gap: 16rpx;
}

.ship-qty-label {
  font-size: 26rpx;
  font-weight: 600;
  color: #e65100;
  white-space: nowrap;
}

.ship-qty-input {
  flex: 1;
  height: 56rpx;
  background: #fff;
  border: 1rpx solid #ffb74d;
  border-radius: 8rpx;
  padding: 0 16rpx;
  font-size: 28rpx;
  text-align: center;
  color: #e65100;
  font-weight: 600;
}

.ship-qty-unit {
  font-size: 24rpx;
  color: #e65100;
}

.ship-qty-tip {
  display: block;
  margin-top: 8rpx;
  font-size: 22rpx;
  color: #d32f2f;
}

.item-list {
  /* 200rpx = 单据信息条 80rpx + 底部固定操作栏 120rpx */
  height: calc(100vh - 200rpx);
  padding: 20rpx;
}

.store-group {
  margin-bottom: 24rpx;
}

.store-header {
  display: flex;
  align-items: center;
  gap: 12rpx;
  padding: 16rpx 20rpx;
  margin-bottom: 12rpx;
  background: #f8f9fb;
  border-radius: 12rpx;
  border-left: 6rpx solid #3b5bdb;

  .store-icon {
    width: 55rpx;
	height: 55rpx;
  }

  .store-info {
    flex: 1;
    display: flex;
    align-items: center;
    justify-content: space-between;
  }

  .store-name {
    font-size: 28rpx;
    font-weight: 600;
    color: #3b5bdb;
  }

  .store-count {
    font-size: 22rpx;
    color: #909399;
  }
}

.item-card {
  background: #fff;
  border-radius: 16rpx;
  padding: 24rpx;
  margin-bottom: 20rpx;
  box-shadow: 0 2rpx 12rpx rgba(0, 0, 0, 0.04);
  animation: fadeInUp 0.3s ease-out both;
}

@keyframes fadeInUp {
  from {
    opacity: 0;
    transform: translateY(20rpx);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

.item-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  margin-bottom: 20rpx;
  padding-bottom: 16rpx;
  border-bottom: 1rpx solid #f0f0f0;

  .item-info {
    flex: 1;

    .item-name {
      display: block;
      font-size: 30rpx;
      font-weight: 600;
      color: #1a1a1a;
      margin-bottom: 8rpx;
    }

    .item-spec {
      display: block;
      font-size: 24rpx;
      color: #666;
    }
  }

  .item-qty {
    text-align: right;

    .qty-label {
      display: block;
      font-size: 22rpx;
      color: #909399;
      margin-bottom: 4rpx;
    }

    .qty-value {
      display: block;
      font-size: 28rpx;
      font-weight: 600;
      color: #3b5bdb;
    }
  }
}

.packaging-section {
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
      font-weight: 500;
      color: #333;
    }
  }

  .packaging-grid {
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 16rpx;
  }

  .packaging-item {
    .packaging-label {
      display: block;
      font-size: 22rpx;
      color: #666;
      margin-bottom: 8rpx;
    }

    .packaging-input {
      width: 100%;
      height: 64rpx;
      background: #f5f7fa;
      border-radius: 8rpx;
      padding: 0 16rpx;
      font-size: 26rpx;
      color: #333;
      border: 1rpx solid #e4e7ed;

      &:focus {
        border-color: #3b5bdb;
        background: #fff;
      }
    }
  }

  .deposit-info {
    display: flex;
    justify-content: space-between;
    align-items: center;
    margin-top: 16rpx;
    padding: 12rpx 16rpx;
    background: #f0f9ff;
    border-radius: 8rpx;

    .deposit-label {
      font-size: 24rpx;
      color: #666;
    }

    .deposit-value {
      font-size: 28rpx;
      font-weight: 600;
      color: #3b5bdb;
    }
  }
}

.bottom-placeholder {
  height: 140rpx;
}

.bottom-bar {
  position: fixed;
  bottom: 0;
  left: 0;
  right: 0;
  display: flex;
  padding: 20rpx 32rpx;
  padding-bottom: calc(20rpx + env(safe-area-inset-bottom));
  background: #fff;
  box-shadow: 0 -2rpx 12rpx rgba(0, 0, 0, 0.06);

  .btn-cancel {
    flex: 1;
    height: 80rpx;
    line-height: 80rpx;
    background: #f5f7fa;
    color: #666;
    font-size: 28rpx;
    border-radius: 12rpx;
    margin-right: 20rpx;
    border: none;
  }

  .btn-confirm {
    flex: 1;
    height: 80rpx;
    line-height: 80rpx;
    background: #3b5bdb;
    color: #fff;
    font-size: 28rpx;
    font-weight: 600;
    border-radius: 12rpx;
    border: none;
  }
}
</style>
