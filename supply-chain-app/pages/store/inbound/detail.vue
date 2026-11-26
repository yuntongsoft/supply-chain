<template>
  <view class="page">
    <scroll-view class="body" scroll-y>
      <template v-if="detail.id">
        <!-- 单头 -->
        <view class="card">
          <view class="head-row">
            <text class="doc-no">{{ detail.inboundNo || '-' }}</text>
            <view v-if="detail.status" class="sc-tag" :class="statusClass">
              {{ getWmsInboundStatusLabel(detail.status) }}
            </view>
          </view>
          <view class="type-row">
            <view v-if="detail.inboundType" class="type-tag">{{ getWmsInboundTypeLabel(detail.inboundType) }}</view>
            <text class="doc-time">{{ formatTime(detail.inboundTime || detail.createTime, true) }}</text>
          </view>
        </view>

        <!-- 调拨入库单车头先占住调入仓在途，待调入店在调拨单确认收货后才转为已入库 -->
        <view v-if="detail.status === '0'" class="notice notice-blue">
          调拨入库待收货：请到「调拨单」确认收货，收货后本单转为已入库并解除在途占用
        </view>

        <!-- 单据信息 -->
        <view class="card">
          <view class="section-title">入库信息</view>
          <view class="meta-block">
            <view v-if="detail.supplierName" class="meta-row">
              <text class="meta-label">供应商</text>
              <text class="meta-value">{{ detail.supplierName }}</text>
            </view>
            <view class="meta-row">
              <text class="meta-label">来源单号</text>
              <text class="meta-value">{{ detail.sourceNo || '-' }}</text>
            </view>
            <view class="meta-row">
              <text class="meta-label">入库金额</text>
              <text class="meta-value">¥{{ Number(detail.totalAmount || 0).toFixed(2) }}</text>
            </view>
            <view v-if="detail.operatorName" class="meta-row">
              <text class="meta-label">操作人</text>
              <text class="meta-value">{{ detail.operatorName }}</text>
            </view>
            <view v-if="detail.remark" class="meta-row">
              <text class="meta-label">备注</text>
              <text class="meta-value wrap">{{ detail.remark }}</text>
            </view>
          </view>
        </view>

        <!-- 入库明细 -->
        <view class="card">
          <view class="section-title">
            <text>入库明细</text>
            <text class="section-count">共 {{ (detail.items || []).length }} 种</text>
          </view>
          <view v-for="(item, index) in detail.items" :key="item.id || index" class="goods-item">
            <view class="goods-info">
              <text class="goods-name">{{ item.productName }}</text>
              <text v-if="item.specification" class="goods-spec">{{ item.specification }}</text>
            </view>
            <view v-if="detail.status === '0'" class="qty-line">
              <text class="qty-pill qty-pill-warn">待收 {{ formatQty(item.expectedQty) }}{{ getUnitLabel(item.unit) }}</text>
            </view>
            <view v-else class="qty-line">
              <text class="qty-pill">实收 {{ formatQty(item.receivedQty) }}{{ getUnitLabel(item.unit) }}</text>
              <text class="qty-pill qty-pill-done">入库 {{ formatQty(item.qualifiedQty) }}{{ getUnitLabel(item.unit) }}</text>
              <text v-if="Number(item.damagedQty) > 0" class="qty-pill qty-pill-bad">
                破损 {{ formatQty(item.damagedQty) }}{{ getUnitLabel(item.unit) }}
              </text>
              <text v-if="Number(item.shortageQty) > 0" class="qty-pill qty-pill-warn">
                短缺 {{ formatQty(item.shortageQty) }}{{ getUnitLabel(item.unit) }}
              </text>
            </view>
          </view>
          <view v-if="(detail.items || []).length === 0" class="empty-tip">暂无明细</view>
        </view>
      </template>

      <EmptyState v-if="!loading && !detail.id" title="入库单不存在" desc="请返回收货列表重试" />

      <view class="bottom-space"></view>
    </scroll-view>
  </view>
</template>

<script setup>
import { computed, ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import EmptyState from '../../../components/EmptyState.vue'
import { getStoreInboundDetail } from '../../../utils/store-api'
import { formatQty, getUnitLabel } from '../../../utils/dict'
import { getWmsInboundStatusLabel, getWmsInboundTypeLabel } from '../../../utils/status.js'

/** 入库单状态 → 标签色，取值与 StatusEnum.WmsInboundStatus 一致，待收货仅调拨入库单使用 */
const STATUS_CLASS = {
  '0': 'sc-tag-orange',
  '2': 'sc-tag-green',
  '3': 'sc-tag-gray'
}

const loading = ref(false)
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
    const res = await getStoreInboundDetail(id)
    if (res.code === 200 && res.data) {
      detail.value = res.data
    }
  } catch (e) {
    console.error('获取入库单详情失败', e)
    // request 层已弹后端 msg，这里只兜本地异常
    if (!e || !e.code) {
      uni.showToast({ title: '加载失败，请重试', icon: 'none' })
    }
  } finally {
    loading.value = false
  }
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
.sc-tag-orange { background: #fff4e5; color: #b45309; }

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
  width: 120rpx;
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

.goods-item:last-child {
  border-bottom: none;
  padding-bottom: 8rpx;
}

.goods-info {
  min-width: 0;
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

.qty-pill-done {
  background: #e9f9f1;
  color: #0e9f6e;
  font-weight: 600;
}

.qty-pill-bad {
  background: #fdecec;
  color: #d64545;
  font-weight: 600;
}

.qty-pill-warn {
  background: #fff4e5;
  color: #b45309;
  font-weight: 600;
}

.empty-tip {
  padding: 24rpx 0;
  text-align: center;
  font-size: 23rpx;
  color: #9aa3b2;
}

.bottom-space {
  height: calc(40rpx + env(safe-area-inset-bottom));
}
</style>
