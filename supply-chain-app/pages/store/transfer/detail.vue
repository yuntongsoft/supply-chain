<template>
  <view class="page">
    <scroll-view class="body" scroll-y>
      <template v-if="detail.id">
        <!-- 单头 -->
        <view class="card">
          <view class="head-row">
            <text class="doc-no">{{ detail.transferNo || '-' }}</text>
            <view v-if="detail.status" class="sc-tag" :class="statusClass">
              {{ getWmsTransferStatusLabel(detail.status) }}
            </view>
          </view>
          <view class="type-row">
            <view v-if="detail.transferType" class="type-tag">{{ getWmsTransferTypeLabel(detail.transferType) }}</view>
            <text class="doc-time">{{ formatTime(detail.transferTime || detail.createTime, true) }}</text>
          </view>
        </view>

        <!-- 状态说明 -->
        <view v-if="detail.status === '0'" class="notice notice-blue">
          {{ isFromStore ? '等待总部审核，审核通过才会扣减本店库存，可先撤回再修改' : '等待总部审核，通过后调出仓扣减，本店待收货' }}
        </view>
        <view v-else-if="detail.status === '1'" class="notice notice-blue">
          {{ isToStore ? '调出仓已发货，请核对实物后确认收货' : '等待调入店确认收货，收货前在途占用不可再出库' }}
        </view>
        <view v-else-if="detail.status === '3'" class="notice notice-red">
          驳回原因：{{ detail.auditRemark || '未填写' }}
        </view>
        <view v-else-if="detail.status === '4'" class="notice notice-gray">
          本单已作废，库存未发生变动
        </view>

        <!-- 调拨信息 -->
        <view class="card">
          <view class="section-title">调拨信息</view>
          <view class="meta-block">
            <view class="meta-row">
              <text class="meta-label">调出门店</text>
              <text class="meta-value">{{ detail.fromStoreName || '-' }}</text>
            </view>
            <view class="meta-row">
              <text class="meta-label">调入门店</text>
              <text class="meta-value">{{ detail.toStoreName || '-' }}</text>
            </view>
            <view v-if="detail.outboundNo" class="meta-row">
              <text class="meta-label">调出出库单</text>
              <text class="meta-value">{{ detail.outboundNo }}</text>
            </view>
            <view v-if="detail.inboundNo" class="meta-row">
              <text class="meta-label">调入入库单</text>
              <text class="meta-value">{{ detail.inboundNo }}</text>
            </view>
            <view class="meta-row">
              <text class="meta-label">调拨金额</text>
              <text class="meta-value">¥{{ Number(detail.totalAmount || 0).toFixed(2) }}</text>
            </view>
            <view v-if="detail.operatorName" class="meta-row">
              <text class="meta-label">发起人</text>
              <text class="meta-value">{{ detail.operatorName }} {{ formatTime(detail.createTime, true) }}</text>
            </view>
            <view v-if="detail.auditName" class="meta-row">
              <text class="meta-label">审核人</text>
              <text class="meta-value">{{ detail.auditName }} {{ formatTime(detail.auditTime, true) }}</text>
            </view>
            <view v-if="detail.receiveOperatorName" class="meta-row">
              <text class="meta-label">收货人</text>
              <text class="meta-value">{{ detail.receiveOperatorName }} {{ formatTime(detail.receiveTime, true) }}</text>
            </view>
            <view v-if="detail.remark" class="meta-row">
              <text class="meta-label">调拨备注</text>
              <text class="meta-value wrap">{{ detail.remark }}</text>
            </view>
          </view>
        </view>

        <!-- 调拨明细 -->
        <view class="card">
          <view class="section-title">
            <text>调拨明细</text>
            <text class="section-count">共 {{ (detail.items || []).length }} 种</text>
          </view>
          <view v-for="(item, index) in detail.items" :key="item.id || index" class="goods-item">
            <view class="goods-info">
              <text class="goods-name">{{ item.productName }}</text>
              <text v-if="item.specification" class="goods-spec">{{ item.specification }}</text>
            </view>
            <view class="qty-line">
              <text class="qty-pill qty-pill-main">调拨 {{ formatQty(item.transferQty) }}{{ getUnitLabel(item.unit) }}</text>
              <text class="qty-pill">登记时可用 {{ formatQty(item.bookQty) }}{{ getUnitLabel(item.unit) }}</text>
              <text v-if="Number(item.amount) > 0" class="qty-pill">
                ¥{{ Number(item.amount).toFixed(2) }}
              </text>
            </view>
          </view>
          <view v-if="(detail.items || []).length === 0" class="empty-tip">暂无明细</view>
        </view>
      </template>

      <EmptyState v-if="!loading && !detail.id" title="调拨单不存在" desc="请返回调拨列表重试" />

      <view class="bottom-space"></view>
    </scroll-view>

    <view v-if="canWithdraw || canReceive" class="footer-actions">
      <button v-if="canWithdraw" class="btn-withdraw" :disabled="acting" @tap="handleWithdraw">撤回申请</button>
      <button v-if="canReceive" class="btn-receive" :disabled="acting" @tap="handleReceive">确认收货</button>
    </view>
  </view>
</template>

<script setup>
import { computed, ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import EmptyState from '../../../components/EmptyState.vue'
import {
  getStoreInfo,
  getStoreTransferDetail,
  receiveStoreTransfer,
  withdrawStoreTransfer
} from '../../../utils/store-api'
import { formatQty, getUnitLabel } from '../../../utils/dict'
import { getWmsTransferStatusLabel, getWmsTransferTypeLabel } from '../../../utils/status.js'

/** 调拨单状态 → 标签色，取值与 StatusEnum.WmsTransferStatus 一致 */
const STATUS_CLASS = {
  '0': 'sc-tag-orange',
  '1': 'sc-tag-blue',
  '2': 'sc-tag-green',
  '3': 'sc-tag-red',
  '4': 'sc-tag-gray'
}

const loading = ref(false)
const acting = ref(false)
const detail = ref({})
const currentStoreId = ref(null)

const statusClass = computed(() => STATUS_CLASS[detail.value.status] || 'sc-tag-gray')
const isFromStore = computed(() => currentStoreId.value != null && currentStoreId.value === detail.value.fromStoreId)
const isToStore = computed(() => currentStoreId.value != null && currentStoreId.value === detail.value.toStoreId)
// 撤回只属于调出方且仅待审核，收货只属于调入方且仅待收货
const canWithdraw = computed(() => detail.value.status === '0' && isFromStore.value)
const canReceive = computed(() => detail.value.status === '1' && isToStore.value)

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
    const res = await getStoreTransferDetail(id)
    if (res.code === 200 && res.data) {
      detail.value = res.data
    }
  } catch (e) {
    console.error('获取调拨单详情失败', e)
    // request 层已弹后端 msg，这里只兜本地异常
    if (!e || !e.code) {
      uni.showToast({ title: '加载失败，请重试', icon: 'none' })
    }
  } finally {
    loading.value = false
  }
}

/** 当前门店 ID 用于判断撤回/收货按钮归属，接口失败时只隐藏按钮，不影响查看 */
async function fetchCurrentStore() {
  try {
    const res = await getStoreInfo()
    if (res.code === 200 && res.data) {
      currentStoreId.value = Number(res.data.id)
    }
  } catch (e) {
    console.error('获取门店信息失败', e)
  }
}

function handleWithdraw() {
  uni.showModal({
    title: '确认撤回',
    content: '撤回后本单不再参与入账，需要重新发起，是否继续？',
    success: async (res) => {
      if (!res.confirm) return
      acting.value = true
      try {
        const result = await withdrawStoreTransfer(detail.value.id)
        if (result.code === 200) {
          uni.showToast({ title: '已撤回', icon: 'success' })
          fetchDetail(detail.value.id)
        }
      } catch (e) {
        if (!e || !e.code) uni.showToast({ title: '撤回失败，请重试', icon: 'none' })
      } finally {
        acting.value = false
      }
    }
  })
}

function handleReceive() {
  uni.showModal({
    title: '确认收货',
    content: '请先核对实物数量，确认后本单完成、在途占用解除，是否继续？',
    success: async (res) => {
      if (!res.confirm) return
      acting.value = true
      try {
        const result = await receiveStoreTransfer(detail.value.id)
        if (result.code === 200) {
          uni.showToast({ title: '已确认收货', icon: 'success' })
          fetchDetail(detail.value.id)
        }
      } catch (e) {
        if (!e || !e.code) uni.showToast({ title: '收货失败，请重试', icon: 'none' })
      } finally {
        acting.value = false
      }
    }
  })
}

onLoad((options) => {
  if (options?.id) {
    fetchDetail(options.id)
  }
  fetchCurrentStore()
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
.sc-tag-red { background: #fdecec; color: #d64545; }
.sc-tag-blue { background: #e8edff; color: #3b5bdb; }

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

.notice-red {
  background: #fdecec;
  color: #c23b3b;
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

.goods-item:last-child {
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

.qty-pill-main {
  background: #e8edff;
  color: #3b5bdb;
  font-weight: 600;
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
  display: flex;
  gap: 20rpx;
}

.btn-withdraw,
.btn-receive {
  flex: 1;
  height: 88rpx;
  line-height: 88rpx;
  border-radius: 999rpx;
  font-size: 29rpx;
  font-weight: 600;
}

.btn-withdraw {
  background: #ffffff;
  border: 1rpx solid #d64545;
  color: #d64545;
}

.btn-withdraw[disabled] {
  border-color: #e6b3b3;
  color: #e6b3b3;
}

.btn-receive {
  background: #3b5bdb;
  color: #ffffff;
  border: none;
}

.btn-receive[disabled] {
  background: #c3cae6;
  color: #ffffff;
}
</style>
