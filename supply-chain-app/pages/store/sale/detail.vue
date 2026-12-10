<template>
  <view class="page">
    <scroll-view class="body" scroll-y>
      <template v-if="detail.id">
        <!-- 单头 -->
        <view class="card">
          <view class="head-row">
            <text class="doc-no">{{ detail.saleNo || '-' }}</text>
            <view v-if="detail.status" class="sc-tag" :class="statusClass">
              {{ getSaleStatusLabel(detail.status) }}
            </view>
          </view>
          <view class="type-row">
            <view v-if="detail.sourceType" class="type-tag">{{ getSaleSourceLabel(detail.sourceType) }}</view>
            <text class="doc-time">{{ formatTime(detail.saleTime || detail.createTime, true) }}</text>
          </view>
        </view>

        <!-- 状态说明 -->
        <view v-if="detail.status === '0'" class="notice notice-blue">登记时已扣减库存，仅当日或次日的单据可作废</view>
        <view v-else-if="detail.status === '1'" class="notice notice-gray">
          已作废：{{ detail.voidName || '未知操作人' }} {{ formatTime(detail.voidTime, true) }}<text v-if="detail.voidReason"> · {{ detail.voidReason }}</text>
        </view>

        <!-- 销售信息 -->
        <view class="card">
          <view class="section-title">销售信息</view>
          <view class="meta-block">
            <view class="meta-row">
              <text class="meta-label">商品种类</text>
              <text class="meta-value">{{ (detail.items || []).length }} 种</text>
            </view>
            <view class="meta-row">
              <text class="meta-label">销售数量</text>
              <text class="meta-value">{{ formatQty(detail.totalQty) }}</text>
            </view>
            <view class="meta-row">
              <text class="meta-label">销售时间</text>
              <text class="meta-value">{{ formatTime(detail.saleTime, true) || '-' }}</text>
            </view>
            <view v-if="detail.externalNo" class="meta-row">
              <text class="meta-label">外部单号</text>
              <text class="meta-value">{{ detail.externalNo }}</text>
            </view>
            <view v-if="detail.operatorName" class="meta-row">
              <text class="meta-label">登记人</text>
              <text class="meta-value">{{ detail.operatorName }}</text>
            </view>
            <view v-if="detail.createTime" class="meta-row">
              <text class="meta-label">登记时间</text>
              <text class="meta-value">{{ formatTime(detail.createTime, true) }}</text>
            </view>
            <view v-if="detail.remark" class="meta-row">
              <text class="meta-label">备注</text>
              <text class="meta-value wrap">{{ detail.remark }}</text>
            </view>
          </view>
        </view>

        <!-- 销售明细 -->
        <view class="card">
          <view class="section-title">
            <text>销售明细</text>
            <text class="section-count">共 {{ (detail.items || []).length }} 种</text>
          </view>
          <view v-for="(item, index) in detail.items" :key="item.id || index" class="goods-item">
            <view class="goods-info">
              <text class="goods-name">{{ item.productName }}</text>
              <text v-if="item.specification" class="goods-spec">{{ item.specification }}</text>
            </view>
            <view class="qty-line">
              <text class="qty-pill qty-pill-sale">{{ formatQty(item.qty) }}{{ getUnitLabel(item.unit) }}</text>
              <text class="qty-pill">单价 ¥{{ formatUnitPrice(item.salePrice, '0.00') }}</text>
              <text class="qty-pill">实收 ¥{{ Number(item.netAmount || 0).toFixed(2) }}</text>
              <text v-if="Number(item.returnedQty) > 0" class="qty-pill qty-pill-return">
                已退 {{ formatQty(item.returnedQty) }}{{ getUnitLabel(item.unit) }}
              </text>
            </view>
          </view>
          <view v-if="(detail.items || []).length === 0" class="empty-tip">暂无明细</view>
        </view>

        <!-- 金额汇总 -->
        <view class="card">
          <view class="amount-row">
            <text class="amount-label">折前金额</text>
            <text class="amount-value">¥{{ Number(detail.grossAmount || 0).toFixed(2) }}</text>
          </view>
          <view class="amount-row">
            <text class="amount-label">优惠金额</text>
            <text class="amount-value">-¥{{ Number(detail.discountAmount || 0).toFixed(2) }}</text>
          </view>
          <view class="amount-row amount-net">
            <text class="amount-label">实收金额</text>
            <text class="amount-value">¥{{ Number(detail.netAmount || 0).toFixed(2) }}</text>
          </view>
        </view>
      </template>

      <EmptyState v-if="!loading && !detail.id" title="销售单不存在" desc="请返回销售列表重试" />

      <view class="bottom-space"></view>
    </scroll-view>

    <view v-if="detail.status === '0'" class="footer-actions">
      <button class="btn-cancel" :disabled="canceling" @tap="handleCancel">作废销售单</button>
    </view>
  </view>
</template>

<script setup>
import { computed, ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import EmptyState from '../../../components/EmptyState.vue'
import { cancelStoreSale, getStoreSaleDetail } from '../../../utils/store-api'
import { formatQty, formatUnitPrice, getUnitLabel } from '../../../utils/dict'
import { getSaleStatusLabel, getSaleSourceLabel } from '../../../utils/status.js'

/** 销售单状态 → 标签色，取值与后端 SaleConstants 一致 */
const STATUS_CLASS = {
  '0': 'sc-tag-green',
  '1': 'sc-tag-gray'
}

const loading = ref(false)
const canceling = ref(false)
const detail = ref({})

const statusClass = computed(() => STATUS_CLASS[detail.value.status] || 'sc-tag-gray')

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

async function fetchDetail(id) {
  loading.value = true
  try {
    const res = await getStoreSaleDetail(id)
    if (res.code === 200 && res.data) {
      detail.value = res.data
    }
  } catch (e) {
    console.error('获取销售单详情失败', e)
    // request 层已弹后端 msg，这里只兜本地异常
    if (!e || !e.code) {
      uni.showToast({ title: '加载失败，请重试', icon: 'none' })
    }
  } finally {
    loading.value = false
  }
}

function handleCancel() {
  uni.showModal({
    title: '确认作废',
    content: '作废后按原数量回补库存，仅支持当日或次日的单据，是否继续？',
    success: async (res) => {
      if (!res.confirm) return
      canceling.value = true
      try {
        const result = await cancelStoreSale(detail.value.id)
        if (result.code === 200) {
          uni.showToast({ title: '已作废', icon: 'success' })
          fetchDetail(detail.value.id)
        }
      } catch (e) {
        if (!e || !e.code) uni.showToast({ title: '作废失败，请重试', icon: 'none' })
      } finally {
        canceling.value = false
      }
    }
  })
}

onLoad((options) => {
  if (options?.id) {
    fetchDetail(options.id)
  }
})
</script>

<style scoped>
.page {
  display: flex;
  flex-direction: column;
  height: 100vh;
  background: #f5f6f8;
}

.body {
  flex: 1;
  min-height: 0;
  padding: 16rpx 0 0;
  box-sizing: border-box;
}

.card {
  padding: 26rpx 28rpx;
  margin: 0 24rpx 20rpx;
  background: #ffffff;
  border-radius: 24rpx;
  box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.05);
}

.head-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
}

.doc-no {
  flex: 1;
  min-width: 0;
  font-size: 29rpx;
  font-weight: 600;
  color: #1f2937;
  letter-spacing: 0.5rpx;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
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

.notice {
  margin: 0 24rpx 20rpx;
  padding: 18rpx 22rpx;
  border-radius: 16rpx;
  font-size: 23rpx;
  line-height: 1.5;
}

.notice-blue {
  background: #e8edff;
  color: #2f4bc0;
}

.notice-gray {
  background: #f3f4f6;
  color: #6b7280;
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

.doc-time {
  margin-left: auto;
  font-size: 22rpx;
  color: #9aa3b2;
}

.section-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 26rpx;
  font-weight: 600;
  color: #1f2937;
}

.section-count {
  font-size: 22rpx;
  font-weight: 400;
  color: #9aa3b2;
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
  width: 130rpx;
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

.meta-value.wrap {
  white-space: normal;
  word-break: break-all;
  font-weight: 400;
}

.goods-item {
  padding: 20rpx 0;
  border-bottom: 1rpx solid #f3f5f9;
}

.goods-item:last-of-type {
  border-bottom: none;
  padding-bottom: 8rpx;
}

.goods-name {
  display: block;
  font-size: 27rpx;
  color: #1f2937;
  font-weight: 500;
  line-height: 1.4;
}

.goods-spec {
  display: block;
  margin-top: 4rpx;
  font-size: 22rpx;
  color: #9aa3b2;
}

.qty-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 12rpx;
  margin-top: 14rpx;
}

.qty-pill {
  padding: 6rpx 16rpx;
  background: #f2f4f8;
  border-radius: 999rpx;
  font-size: 21rpx;
  color: #6b7280;
}

.qty-pill-sale {
  background: #e9f9f1;
  color: #0e9f6e;
  font-weight: 600;
}

.qty-pill-return {
  background: #fff4e5;
  color: #b45309;
}

.amount-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  padding: 8rpx 0;
}

.amount-label {
  font-size: 23rpx;
  color: #8a94a6;
}

.amount-value {
  font-size: 25rpx;
  color: #1f2937;
  font-weight: 500;
}

.amount-net {
  margin-top: 8rpx;
  padding-top: 16rpx;
  border-top: 1rpx solid #f3f5f9;
}

.amount-net .amount-label {
  font-size: 25rpx;
  color: #1f2937;
  font-weight: 600;
}

.amount-net .amount-value {
  font-size: 32rpx;
  font-weight: 700;
  color: #c2452d;
}

.empty-tip {
  padding: 24rpx 0;
  text-align: center;
  font-size: 23rpx;
  color: #9aa3b2;
}

.bottom-space {
  height: calc(140rpx + env(safe-area-inset-bottom));
}

.footer-actions {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  padding: 16rpx 24rpx calc(16rpx + env(safe-area-inset-bottom));
  background: #ffffff;
  box-shadow: 0 -4rpx 16rpx rgba(17, 24, 39, 0.05);
}

.btn-cancel {
  height: 88rpx;
  line-height: 88rpx;
  border-radius: 999rpx;
  background: #ffffff;
  border: 1rpx solid #d64545;
  color: #d64545;
  font-size: 29rpx;
  font-weight: 600;
}

.btn-cancel[disabled] {
  border-color: #e6b3b3;
  color: #e6b3b3;
}
</style>
