<template>
  <view class="page">
    <scroll-view class="body" scroll-y>
      <template v-if="detail.id">
        <!-- 单头 -->
        <view class="card">
          <view class="head-row">
            <text class="doc-no">{{ detail.stocktakeNo || '-' }}</text>
            <view v-if="detail.status" class="sc-tag" :class="statusClass">
              {{ getWmsStocktakeStatusLabel(detail.status) }}
            </view>
          </view>
          <view class="type-row">
            <view v-if="detail.stocktakeType" class="type-tag">{{ getWmsStocktakeTypeLabel(detail.stocktakeType) }}</view>
            <text class="doc-time">{{ formatTime(detail.effectiveTime || detail.createTime, true) }}</text>
          </view>
        </view>

        <!-- 状态说明：待审核可撤回，盘点中可继续录入，驳回展示审核意见 -->
        <view v-if="detail.status === '4'" class="notice notice-blue">
          全盘清点中，可分多次录入实盘数量后提交；未盘的项提交时按账面保留、不改账
        </view>
        <view v-else-if="detail.status === '0'" class="notice notice-blue">
          总部审核通过才会按差异调整账面数量，审核时以当时库存重算差异，可先撤回再重新登记
        </view>
        <view v-else-if="detail.status === '2'" class="notice notice-red">
          驳回原因：{{ detail.auditRemark || '未填写' }}
        </view>

        <!-- 盘点信息 -->
        <view class="card">
          <view class="section-title">盘点信息</view>
          <view class="meta-block">
            <view class="meta-row">
              <text class="meta-label">清点日期</text>
              <text class="meta-value">{{ detail.checkDate || '-' }}</text>
            </view>
            <view class="meta-row">
              <text class="meta-label">盘点项数</text>
              <text class="meta-value">{{ detail.totalItems ?? (detail.items || []).length }} 项</text>
            </view>
            <view v-if="detail.missedItems > 0" class="meta-row">
              <text class="meta-label">未盘项数</text>
              <text class="meta-value">{{ detail.missedItems }} 项，提交时按账面保留</text>
            </view>
            <view class="meta-row">
              <text class="meta-label">差异项数</text>
              <text class="meta-value">{{ detail.diffItems || 0 }} 项</text>
            </view>
            <view v-if="detail.status === '1'" class="meta-row">
              <text class="meta-label">生效时间</text>
              <text class="meta-value">{{ formatTime(detail.effectiveTime, true) || '-' }}</text>
            </view>
            <view v-if="detail.operatorName" class="meta-row">
              <text class="meta-label">登记人</text>
              <text class="meta-value">{{ detail.operatorName }}</text>
            </view>
            <view v-if="detail.auditName" class="meta-row">
              <text class="meta-label">审核人</text>
              <text class="meta-value">{{ detail.auditName }} {{ formatTime(detail.auditTime, true) }}</text>
            </view>
            <view v-if="detail.remark" class="meta-row">
              <text class="meta-label">盘点备注</text>
              <text class="meta-value wrap">{{ detail.remark }}</text>
            </view>
          </view>
        </view>

        <!-- 盘点明细 -->
        <view class="card">
          <view class="section-title">
            <text>盘点明细</text>
            <text class="section-count">共 {{ (detail.items || []).length }} 项</text>
          </view>
          <view v-if="hintTotal > 0" class="hint-bar">
            <text class="hint-bar-text">{{ hintTotal }} 条核对提示，仅供核对</text>
            <text class="hint-bar-toggle" @tap="hintsVisible = !hintsVisible">{{ hintsVisible ? '隐藏' : '显示' }}</text>
          </view>
          <view v-for="(item, index) in detail.items" :key="item.id || index" class="goods-item">
            <view class="goods-info">
              <text class="goods-name">{{ item.productName }}</text>
              <text v-if="item.specification" class="goods-spec">{{ item.specification }}</text>
              <text v-if="(item.batchNo !== null && item.batchNo !== undefined) || item.expiryDate" class="goods-spec">
                批次 {{ item.batchNo === '' ? '未分批' : (item.batchNo || '-') }}<text v-if="item.expiryDate"> · 效期至 {{ item.expiryDate }}</text>
              </text>
            </view>
            <view class="qty-line">
              <text class="qty-pill">账面 {{ formatQty(item.bookQty) }}{{ getUnitLabel(item.unit) }}</text>
              <text v-if="Number(item.lockedQty) > 0" class="qty-pill">
                在途占用 {{ formatQty(item.lockedQty) }}{{ getUnitLabel(item.unit) }}
              </text>
              <text v-if="item.actualQty === null || item.actualQty === undefined" class="qty-pill qty-pill-muted">
                实盘 未盘
              </text>
              <text v-else class="qty-pill qty-pill-actual">
                实盘 {{ formatQty(item.actualQty) }}{{ getUnitLabel(item.unit) }}
              </text>
              <text
                  v-if="item.actualQty !== null && item.actualQty !== undefined"
                  class="qty-pill"
                  :class="diffPillClass(item.diffQty)"
              >
                差异 {{ signedQty(item.diffQty) }}{{ getUnitLabel(item.unit) }}
              </text>
            </view>
            <template v-if="hintsVisible">
              <text
                  v-for="hint in itemHints(item)"
                  :key="hint.key"
                  class="goods-hint"
                  :class="'hint-' + hint.tone"
              >{{ hint.text }}</text>
            </template>
            <text v-if="item.remark" class="goods-remark">{{ item.remark }}</text>
          </view>
          <view v-if="(detail.items || []).length === 0" class="empty-tip">暂无明细</view>
        </view>
      </template>

      <EmptyState v-if="!loading && !detail.id" title="盘点单不存在" desc="请返回盘点列表重试" />

      <view class="bottom-space"></view>
    </scroll-view>

    <view v-if="detail.status === '4' || detail.status === '0'" class="footer-actions">
      <button v-if="detail.status === '4'" class="btn-primary" @tap="goCount">继续盘点</button>
      <button v-else class="btn-withdraw" :disabled="withdrawing" @tap="handleWithdraw">撤回盘点</button>
    </view>
  </view>
</template>

<script setup>
import { computed, ref } from 'vue'
import { onLoad, onShow } from '@dcloudio/uni-app'
import EmptyState from '../../../components/EmptyState.vue'
import { getStoreStocktakeDetail, withdrawStoreStocktake } from '../../../utils/store-api'
import { formatQty, getUnitLabel } from '../../../utils/dict'
import { getWmsStocktakeStatusLabel, getWmsStocktakeTypeLabel } from '../../../utils/status.js'

/** 盘点单状态 → 标签色，取值与 StatusEnum.WmsStocktakeStatus 一致 */
const STATUS_CLASS = {
  '0': 'sc-tag-orange',
  '1': 'sc-tag-green',
  '2': 'sc-tag-red',
  '3': 'sc-tag-gray',
  '4': 'sc-tag-blue'
}

const loading = ref(false)
const withdrawing = ref(false)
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

function signedQty(value) {
  const num = Number(value || 0)
  return num > 0 ? `+${formatQty(num)}` : formatQty(num)
}

function diffPillClass(value) {
  const num = Number(value || 0)
  if (num > 0) return 'qty-pill-profit'
  return num < 0 ? 'qty-pill-loss' : ''
}

/** 核对提示可整块隐藏，只做提醒，不影响审核与改账 */
const hintsVisible = ref(true)
const ZERO_OUTBOUND_DAYS = 30
const LARGE_DIFF_RATIO = 0.3

/** 最近出库时间距今天数；时间缺失或无法解析返回 null */
function daysSinceOutbound(timeStr) {
  if (!timeStr) return null
  const date = new Date(String(timeStr).replace(/-/g, '/').replace('T', ' '))
  if (isNaN(date.getTime())) return null
  return Math.floor((Date.now() - date.getTime()) / 86400000)
}

/** 在途占用行上已有徽标，这里只留需要判断的提示 */
function itemHints(item) {
  const hints = []
  const book = Number(item.bookQty || 0)
  const recorded = item.actualQty !== null && item.actualQty !== undefined
  const diff = Number(item.diffQty || 0)
  if (recorded) {
    if (book > 0 && Math.abs(diff) / book >= LARGE_DIFF_RATIO) {
      hints.push({ key: 'large-diff', tone: 'danger', text: '差异超过账面 30%，请复核实盘数量' })
    } else if (book === 0 && diff > 0) {
      hints.push({ key: 'no-book', tone: 'warn', text: '账面为 0 的盘盈，请确认是漏记入库还是确有存货' })
    }
  }
  if (book > 0) {
    const days = daysSinceOutbound(item.lastOutboundTime)
    if (days === null || days >= ZERO_OUTBOUND_DAYS) {
      hints.push({
        key: 'no-outbound',
        tone: 'muted',
        text: days === null ? '未查到出库记录，请按实物核对' : `已 ${days} 天无出库`
      })
    }
  }
  return hints
}

const hintTotal = computed(() =>
  (detail.value.items || []).reduce((total, item) => total + itemHints(item).length, 0)
)

async function fetchDetail(id) {
  loading.value = true
  try {
    const res = await getStoreStocktakeDetail(id)
    if (res.code === 200 && res.data) {
      detail.value = res.data
    }
  } catch (e) {
    console.error('获取盘点单详情失败', e)
    // request 层已弹后端 msg，这里只兜本地异常
    if (!e || !e.code) {
      uni.showToast({ title: '加载失败，请重试', icon: 'none' })
    }
  } finally {
    loading.value = false
  }
}

function goCount() {
  uni.navigateTo({ url: `/pages/store/stocktake/count?id=${detail.value.id}` })
}

function handleWithdraw() {
  uni.showModal({
    title: '确认撤回',
    content: '撤回后本单不会改账，需要重新登记实盘数量，是否继续？',
    success: async (res) => {
      if (!res.confirm) return
      withdrawing.value = true
      try {
        const result = await withdrawStoreStocktake(detail.value.id)
        if (result.code === 200) {
          uni.showToast({ title: '已撤回', icon: 'success' })
          fetchDetail(detail.value.id)
        }
      } catch (e) {
        if (!e || !e.code) uni.showToast({ title: '撤回失败，请重试', icon: 'none' })
      } finally {
        withdrawing.value = false
      }
    }
  })
}

onLoad((options) => {
  if (options?.id) {
    fetchDetail(options.id)
  }
})

// 从清点页返回时刷新实盘进度；首次进入由 onLoad 拉取，避免重复请求
let firstShow = true
onShow(() => {
  if (firstShow) {
    firstShow = false
    return
  }
  if (detail.value.id) {
    fetchDetail(detail.value.id)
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

.goods-remark {
  display: block;
  margin-top: 10rpx;
  font-size: 21rpx;
  color: #8a94a6;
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

.qty-pill-actual {
  background: #e8edff;
  color: #3b5bdb;
}

.qty-pill-muted {
  background: #f3f4f6;
  color: #9aa3b2;
}

.qty-pill-profit {
  background: #e9f9f1;
  color: #0e9f6e;
  font-weight: 600;
}

.qty-pill-loss {
  background: #fdecec;
  color: #d64545;
  font-weight: 600;
}

.hint-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 14rpx;
  padding: 12rpx 16rpx;
  background: #f8f9fb;
  border-radius: 12rpx;
}

.hint-bar-text {
  font-size: 21rpx;
  color: #8a94a6;
}

.hint-bar-toggle {
  font-size: 21rpx;
  color: #3b5bdb;
  font-weight: 600;
}

.goods-hint {
  display: block;
  margin-top: 6rpx;
  font-size: 20rpx;
  line-height: 1.4;
}

.hint-warn { color: #b45309; }
.hint-danger { color: #d64545; }
.hint-muted { color: #9aa3b2; }

.empty-tip {
  padding: 24rpx 0;
  text-align: center;
  font-size: 23rpx;
  color: #9aa3b2;
}

.bottom-space {
  height: calc(40rpx + env(safe-area-inset-bottom));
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

.btn-withdraw {
  height: 88rpx;
  line-height: 88rpx;
  border-radius: 999rpx;
  background: #ffffff;
  border: 1rpx solid #d64545;
  color: #d64545;
  font-size: 29rpx;
  font-weight: 600;
}

.btn-withdraw[disabled] {
  border-color: #e6b3b3;
  color: #e6b3b3;
}

.btn-primary {
  height: 88rpx;
  line-height: 88rpx;
  border-radius: 999rpx;
  background: #3b5bdb;
  color: #ffffff;
  font-size: 29rpx;
  font-weight: 600;
  border: none;
}
</style>
