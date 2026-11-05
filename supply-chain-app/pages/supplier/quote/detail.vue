<template>
  <view class="quote-detail-page">
    <scroll-view class="content-area" scroll-y enhanced show-scrollbar="false">
      <!-- 加载状态 -->
      <view v-if="loading" class="loading-container">
        <text class="loading-text">加载中...</text>
      </view>

      <block v-else-if="quoteData">
        <!-- 询价单信息卡片 -->
        <view class="info-card">
          <view class="info-header">
            <view class="inquiry-info">
              <text class="inquiry-title">{{ inquiryData.title }}</text>
              <text class="inquiry-no">单号: {{ inquiryData.orderNo }}</text>
            </view>
          </view>
          <view class="info-meta">
            <view class="meta-item">
              <text class="meta-label">报价状态</text>
              <view class="status-chip" :class="'chip-' + quoteStatusClass">
                {{ quoteStatusLabel }}
              </view>
            </view>
            <view class="meta-item" v-if="quoteData.quoteSubmitTime">
              <text class="meta-label">提交时间</text>
              <text class="meta-value">{{ formatDateTime(quoteData.quoteSubmitTime) }}</text>
            </view>
          </view>
        </view>

        <!-- 报价信息卡片 -->
        <view class="info-card">
          <view class="info-header">
            <view class="inquiry-info">
              <text class="inquiry-title">报价信息</text>
            </view>
          </view>
          <view class="detail-row" v-if="quoteData.supplyCycle">
            <text class="detail-label">供货周期</text>
            <text class="detail-value">{{ getDictLabelStr('supply_cycle', quoteData.supplyCycle) }}</text>
          </view>
          <view class="detail-row" v-if="quoteData.deliveryMode">
            <text class="detail-label">配送方式</text>
            <text class="detail-value">{{ getDictLabelStr('delivery_mode', quoteData.deliveryMode) }}</text>
          </view>
          <view class="detail-row" v-if="quoteData.totalAmount">
            <text class="detail-label">报价总额</text>
            <text class="detail-value price-value">¥{{ formatNumber(quoteData.totalAmount) }}</text>
          </view>
          <view class="detail-row" v-if="quoteData.afterSaleDesc">
            <text class="detail-label">其它说明</text>
            <text class="detail-value">{{ quoteData.afterSaleDesc }}</text>
          </view>
        </view>

        <!-- 商品明细 -->
        <view class="section-title-bar">
          <text class="section-text">商品明细 ({{ (quoteData.items || []).length }}种)</text>
        </view>

        <view v-for="(item, index) in quoteData.items" :key="item.id" class="product-card">
          <view class="product-header">
            <view class="product-index">{{ index + 1 }}</view>
            <view class="product-info">
              <text class="product-name">{{ item.productName }}</text>
              <text class="product-spec" v-if="item.specification">规格: {{ item.specification }}</text>
            </view>
          </view>

          <view class="detail-row">
            <text class="detail-label">报价单价</text>
            <!-- 空单位不再显示孤立的斜杠；负价（历史脏数据）高亮标注 -->
            <text class="detail-value price-value" :class="{ 'abnormal-text': isNegative(item.unitPrice) }">¥{{ formatNumber(item.unitPrice) }}{{ unitSuffix(item.unit) }}<text v-if="isNegative(item.unitPrice)" class="abnormal-tag"> 价格异常</text></text>
          </view>

          <view class="detail-row" v-if="item.quantity">
            <text class="detail-label">需求量</text>
            <text class="detail-value">{{ formatQty(item.quantity) }}{{ unitOf(item.unit) }}</text>
          </view>

          <view class="detail-row">
            <text class="detail-label">最大供货量</text>
            <text class="detail-value">{{ formatQty(item.maxSupplyQuantity || item.quantity) }}{{ unitOf(item.unit) }}</text>
          </view>

          <view class="detail-row" v-if="item.actualSupplyQuantity">
            <text class="detail-label">实际供货量</text>
            <!-- 中标/实际供货量大于需求量（历史脏数据）标注异常 -->
            <text class="detail-value" :class="{ 'abnormal-text': isOverSupply(item) }">{{ formatQty(item.actualSupplyQuantity) }}{{ unitOf(item.unit) }}<text v-if="isOverSupply(item)" class="abnormal-tag"> 超出需求量</text></text>
          </view>

          <view class="detail-row" v-if="item.purchasePrice">
            <text class="detail-label">采购价</text>
            <text class="detail-value">¥{{ formatNumber(item.purchasePrice) }}</text>
          </view>

          <view class="detail-row" v-if="item.purchaseQuantity">
            <text class="detail-label">采购数量</text>
            <text class="detail-value">{{ formatQty(item.purchaseQuantity) }}{{ unitOf(item.unit) }}</text>
          </view>

          <view class="detail-row" v-if="item.subtotal">
            <text class="detail-label">小计金额</text>
            <text class="detail-value price-value">¥{{ formatNumber(item.subtotal) }}</text>
          </view>

          <view class="detail-row" v-if="item.warranty">
            <text class="detail-label">质保方案</text>
            <text class="detail-value">{{ getDictLabelStr('warranty_plan', item.warranty) }}</text>
          </view>

          <view class="detail-row" v-if="item.remark">
            <text class="detail-label">备注</text>
            <text class="detail-value">{{ item.remark }}</text>
          </view>
        </view>

        <!-- 底部占位 -->
        <view class="bottom-spacer"></view>
      </block>

      <!-- 无数据 -->
      <view v-else class="empty-container">
        <image class="empty-icon" src="/static/icon/empty.png" mode="aspectFit"></image>
        <text class="empty-text">暂无报价信息</text>
      </view>
    </scroll-view>

    <!-- 底部操作栏（截止前 + 已报价/比价中可撤回） -->
    <view v-if="canWithdraw" class="withdraw-bar">
      <view class="withdraw-tip-wrap">
        <text class="withdraw-tip">撤回后可重新报价</text>
      </view>
      <button class="btn-withdraw" :loading="withdrawing" @tap="handleWithdraw">撤回报价</button>
    </view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getMyQuoteDetail, getSupplierInquiryDetail, withdrawSupplierQuote } from '../../../utils/supplier-api'
import { getDictLabel, getDictValue, getUnitLabel, formatQty } from '../../../utils/dict'

const loading = ref(true)
const quoteData = ref(null)
const inquiryData = ref({})
// 询价详情（截止时间/状态）用于判断能否撤回报价
const inquiryDetail = ref({})
const withdrawing = ref(false)

const inquiryId = ref('')

const quoteStatusLabel = computed(() => {
  if (!quoteData.value) return ''
  const status = quoteData.value.status
  // 修正状态错位，与后端 StatusEnum.QuoteStatus 对齐
  const map = {
    '0': '待报价',
    '1': '已报价',
    '2': '平台比价中',
    '3': '已中标',
    '4': '未中标',
    '5': '已过期',
    '6': '部分中标',
    '7': '已关闭'
  }
  return map[status] || '未知'
})

const quoteStatusClass = computed(() => {
  if (!quoteData.value) return 'gray'
  const status = quoteData.value.status
  const map = {
    '0': 'orange',
    '1': 'blue',
    '2': 'blue',
    '3': 'green',
    '4': 'gray',
    '5': 'dark-gray',
    '6': 'cyan',
    '7': 'dark-gray'
  }
  return map[status] || 'gray'
})

// 与后端 doWithdraw 白名单一致——询价未结束/关闭/过期、截止前、报价为已报价或比价中
const canWithdraw = computed(() => {
  // 报价接口不返回 quoted 字段，可撤回状态以后端白名单为准（已报价/比价中）
  if (!quoteData.value) return false
  const qs = String(quoteData.value.status)
  if (qs !== '1' && qs !== '2') return false
  const is = String(inquiryDetail.value.status ?? '')
  if (is === '3' || is === '4' || is === '5') return false
  const deadline = inquiryDetail.value.deadline
  if (!deadline) return false
  const ts = new Date(String(deadline).replace(/-/g, '/').replace('T', ' ')).getTime()
  if (isNaN(ts)) return true // 解析失败时不阻塞，交给后端最终校验
  return ts > Date.now()
})

// 负价/空单位/超量等历史脏数据的展示处理
function isNegative(val) {
  const num = parseFloat(val)
  return !isNaN(num) && num < 0
}
function isOverSupply(item) {
  const actual = parseFloat(item.actualSupplyQuantity)
  const demand = parseFloat(item.quantity)
  return !isNaN(actual) && !isNaN(demand) && demand > 0 && actual > demand
}
function unitOf(unit) {
  // 单位统一通过字典展示，缺项时用内置中文兜底
  return getUnitLabel(unit)
}
function unitSuffix(unit) {
  const label = unitOf(unit)
  return label ? '/' + label : ''
}

async function handleWithdraw() {
  if (withdrawing.value) return
  const res = await new Promise((resolve) => {
    uni.showModal({
      title: '撤回报价',
      content: '撤回后当前报价明细将清空，截止前可重新报价。确定撤回？',
      confirmColor: '#d93025',
      success: resolve,
      fail: () => resolve({ confirm: false })
    })
  })
  if (!res.confirm) return
  withdrawing.value = true
  uni.showLoading({ title: '撤回中...' })
  try {
    await withdrawSupplierQuote(inquiryId.value)
    uni.hideLoading()
    uni.showToast({ title: '已撤回，可重新报价', icon: 'success' })
    // 直接进入报价表单，便于立即重新报价
    setTimeout(() => {
      uni.redirectTo({ url: '/pages/supplier/quote/index?id=' + inquiryId.value })
    }, 1200)
  } catch (e) {
    uni.hideLoading()
    // request 层已弹后端 msg，这里只兜本地异常
    if (!e || !e.code) uni.showToast({ title: (e && e.msg) || '撤回失败，请稍后重试', icon: 'none' })
  } finally {
    withdrawing.value = false
  }
}

function getDictLabelStr(dictType, value) {
  if (!value) return ''
  // 第三参传空串而不是省略：省略时会落到 getDictLabel 的默认值「未知」，
  // 把「字典里没有这个码」和「真有映射」两种情况混成同一个词。
  // 同一份未翻译的值在 PC 端和其他列表页显示原码，只有本页显示「未知」，
  // 排查线索就这样被抹掉了。
  const label = getDictLabel(dictType, value, '')
  if (label) return label
  // 历史报价里存在直接存字典标签的写法（早期提交入口没有统一取值口径）。
  // 先按标签反查码值再翻译一次，仍不行才原样显示。
  const code = getDictValue(dictType, value)
  if (code) return getDictLabel(dictType, code, '') || value
  // 早期数据把供货周期存成天数（2/5），字典值是 T+2/T+7，这里补一次数值到 T+N 的归一
  if (dictType === 'supply_cycle' && /^\d+$/.test(String(value))) {
    const cycleLabel = getDictLabel('supply_cycle', 'T+' + String(value), '')
    if (cycleLabel) return cycleLabel
    return 'T+' + String(value)
  }
  return value
}

function formatDateTime(dt) {
  if (!dt) return '-'
  // Handle ISO format or string
  const d = new Date(dt)
  if (isNaN(d.getTime())) return dt
  const year = d.getFullYear()
  const month = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  const hour = String(d.getHours()).padStart(2, '0')
  const min = String(d.getMinutes()).padStart(2, '0')
  return `${year}-${month}-${day} ${hour}:${min}`
}

function formatNumber(num) {
  if (num == null) return '-'
  return parseFloat(num).toFixed(2)
}

async function loadQuoteDetail() {
  if (!inquiryId.value) {
    loading.value = false
    return
  }
  try {
    loading.value = true
    // 并行拉取报价详情与询价详情（撤回按钮需要截止时间/询价状态）
    const [res, inquiryRes] = await Promise.all([
      getMyQuoteDetail(inquiryId.value),
      getSupplierInquiryDetail(inquiryId.value).catch(() => null)
    ])
    // 报价详情接口不返回询价单号，先落询价详情再从两处兜底取值
    if (inquiryRes && inquiryRes.code === 200 && inquiryRes.data) {
      inquiryDetail.value = inquiryRes.data
    }
    if (res.code === 200 && res.data) {
      quoteData.value = res.data
      inquiryData.value = {
        title: res.data.inquiryTitle || res.data.title || '采购询价单',
        orderNo: res.data.inquiryOrderNo || res.data.orderNo || inquiryDetail.value.orderNo || ''
      }
    }
  } catch (e) {
    console.error('加载报价详情失败', e)
    // request 层已弹后端 msg，这里只兜网络异常
    if (!e || !e.code) uni.showToast({ title: '加载失败', icon: 'none' })
  } finally {
    loading.value = false
  }
}

// 页面参数必须在 onLoad 中读取：H5 等平台 getCurrentPages() 实例无 options 属性，
// 用 onMounted 读取会抛异常导致 loading 永远为 true（表现为一直「加载中」）
onLoad((options) => {
  inquiryId.value = options?.inquiryId || ''
  if (!inquiryId.value) {
    loading.value = false
    uni.showToast({ title: '缺少询价单参数', icon: 'none' })
    return
  }
  loadQuoteDetail()
})
</script>

<style lang="scss" scoped>
.quote-detail-page {
  flex: 1;
  display: flex;
  flex-direction: column;
  height: 100vh;
  background: #f8f9fb;
}

.content-area {
  flex: 1;
  height: 0;
}

.loading-container, .empty-container {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 120rpx 0;

  .loading-text, .empty-text {
    margin-top: 20rpx;
    font-size: 28rpx;
    color: #999;
  }

  .empty-icon {
    width: 200rpx;
    height: 200rpx;
  }
}

.info-card {
  margin: 24rpx;
  padding: 28rpx 32rpx;
  background: #fff;
  border-radius: 16rpx;
  box-shadow: 0 2rpx 12rpx rgba(0, 0, 0, 0.04);

  .info-header {
    display: flex;
    align-items: center;
    margin-bottom: 20rpx;
    padding-bottom: 16rpx;
    border-bottom: 1rpx solid #f0f0f0;

    .inquiry-icon {
      font-size: 36rpx;
      margin-right: 16rpx;
    }

    .inquiry-info {
      flex: 1;
      display: flex;
      flex-direction: column;

      .inquiry-title {
        font-size: 30rpx;
        font-weight: 600;
        color: #333;
        margin-bottom: 6rpx;
      }

      .inquiry-no {
        font-size: 24rpx;
        color: #999;
      }
    }
  }

  .info-meta {
    display: flex;
    flex-wrap: wrap;
    gap: 16rpx;

    .meta-item {
      flex: 1;
      min-width: 200rpx;
      display: flex;
      flex-direction: column;

      .meta-label {
        font-size: 24rpx;
        color: #999;
        margin-bottom: 6rpx;
      }

      .meta-value {
        font-size: 26rpx;
        color: #333;
        font-weight: 500;
      }
    }
  }
}

.status-chip {
  display: inline-flex;
  align-items: center;
  padding: 4rpx 16rpx;
  border-radius: 20rpx;
  font-size: 24rpx;
  font-weight: 500;

  &.chip-orange {
    background: #fff3e0;
    color: #f57c00;
  }
  &.chip-blue {
    background: #e3f2fd;
    color: #1976d2;
  }
  &.chip-green {
    background: #e8f5e9;
    color: #388e3c;
  }
  &.chip-cyan {
    background: #e0f7fa;
    color: #00838f;
  }
  &.chip-gray, &.chip-dark-gray {
    background: #f5f5f5;
    color: #757575;
  }
}

.detail-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 12rpx 0;
  border-bottom: 1rpx solid #f8f8f8;

  &:last-child {
    border-bottom: none;
  }

  .detail-label {
    font-size: 26rpx;
    color: #666;
    flex-shrink: 0;
  }

  .detail-value {
    font-size: 26rpx;
    color: #333;
    text-align: right;
    margin-left: 20rpx;
  }

  .price-value {
    color: #e6a23c;
    font-weight: 600;
  }
}

.section-title-bar {
  display: flex;
  align-items: center;
  margin: 24rpx 24rpx 12rpx;
  padding: 0 8rpx;

  .section-icon {
    font-size: 32rpx;
    margin-right: 10rpx;
  }

  .section-text {
    font-size: 28rpx;
    font-weight: 600;
    color: #333;
  }
}

.product-card {
  margin: 16rpx 24rpx;
  padding: 24rpx 28rpx;
  background: #fff;
  border-radius: 12rpx;
  box-shadow: 0 2rpx 8rpx rgba(0, 0, 0, 0.03);

  .product-header {
    display: flex;
    align-items: center;
    margin-bottom: 16rpx;
    padding-bottom: 12rpx;
    border-bottom: 1rpx solid #f0f0f0;

    .product-index {
      width: 48rpx;
      height: 48rpx;
      border-radius: 50%;
      background: #3b5bdb;
      color: #fff;
      font-size: 24rpx;
      font-weight: 600;
      display: flex;
      align-items: center;
      justify-content: center;
      margin-right: 16rpx;
      flex-shrink: 0;
    }

    .product-info {
      flex: 1;
      display: flex;
      flex-direction: column;

      .product-name {
        font-size: 28rpx;
        font-weight: 600;
        color: #333;
        margin-bottom: 4rpx;
      }

      .product-spec {
        font-size: 24rpx;
        color: #999;
      }
    }
  }
}

.bottom-spacer {
  height: 200rpx;
}

/* 脏数据标注 */
.abnormal-text {
  color: #d93025 !important;
}

.abnormal-tag {
  margin-left: 8rpx;
  padding: 2rpx 10rpx;
  font-size: 20rpx;
  font-weight: normal;
  color: #d93025;
  background: #fdecea;
  border-radius: 6rpx;
}

/* 撤回报价底部操作栏 */
.withdraw-bar {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 20rpx 32rpx calc(20rpx + env(safe-area-inset-bottom));
  background: #fff;
  border-top: 1rpx solid #f0f0f0;

  .withdraw-tip-wrap {
    flex: 1;
    display: flex;
    flex-direction: column;
  }

  .withdraw-tip {
    font-size: 24rpx;
    color: #999;
  }

  .btn-withdraw {
    margin: 0 0 0 24rpx;
    padding: 0 44rpx;
    height: 76rpx;
    line-height: 76rpx;
    font-size: 28rpx;
    color: #d93025;
    background: #fff;
    border: 1rpx solid #d93025;
    border-radius: 38rpx;

    &::after {
      border: none;
    }
  }
}
</style>
