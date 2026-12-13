<template>
  <view class="page">
    <scroll-view class="body" scroll-y>
      <template v-if="detail.id">
        <!-- 单头 -->
        <view class="card">
          <view class="head-row">
            <text class="doc-no">{{ detail.outboundNo || '-' }}</text>
            <view v-if="detail.status" class="sc-tag" :class="statusClass">
              {{ getWmsOutboundStatusLabel(detail.status) }}
            </view>
          </view>
          <view class="type-row">
            <view v-if="detail.outboundType" class="type-tag">{{ getWmsOutboundTypeLabel(detail.outboundType) }}</view>
            <text class="doc-time">{{ formatTime(detail.outboundTime || detail.createTime, true) }}</text>
          </view>
        </view>

        <!-- 状态说明：待审核可撤回，驳回展示审核意见 -->
        <view v-if="detail.status === '0'" class="notice notice-blue">总部审核通过后才会扣减库存，可先撤回再修改</view>
        <view v-else-if="detail.status === '2'" class="notice notice-red">
          驳回原因：{{ detail.auditRemark || '未填写' }}
        </view>

        <!-- 申请信息 -->
        <view class="card">
          <view class="section-title">出库信息</view>
          <view class="meta-block">
            <view class="meta-row">
              <text class="meta-label">商品种类</text>
              <text class="meta-value">{{ productCount }} 种</text>
            </view>
            <view v-if="detail.supplierName" class="meta-row">
              <text class="meta-label">供应商</text>
              <text class="meta-value">{{ detail.supplierName }}</text>
            </view>
            <view v-if="detail.sourceNo" class="meta-row">
              <text class="meta-label">来源单号</text>
              <text class="meta-value">{{ detail.sourceNo }}</text>
            </view>
            <view class="meta-row">
              <text class="meta-label">出库时间</text>
              <text class="meta-value">{{ formatTime(detail.outboundTime, true) || '-' }}</text>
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
              <text class="meta-label">出库事由</text>
              <text class="meta-value wrap">{{ detail.remark }}</text>
            </view>
          </view>
        </view>

        <!-- 出库明细 -->
        <view class="card">
          <view class="section-title">
            <text>出库明细</text>
            <text class="section-count">共 {{ productCount }} 种</text>
          </view>
          <view v-for="(item, index) in detail.items" :key="item.id || index" class="goods-item">
            <view class="goods-info">
              <text class="goods-name">{{ item.productName }}</text>
              <text v-if="item.specification" class="goods-spec">{{ item.specification }}</text>
              <text v-if="item.batchNo || item.expiryDate" class="goods-batch">
                批次 {{ item.batchNo || '-' }}<text v-if="item.expiryDate"> · 效期至 {{ item.expiryDate }}</text>
              </text>
            </view>
            <view class="qty-line">
              <text class="qty-pill qty-pill-out">出库 {{ formatQty(item.outboundQty) }}{{ getUnitLabel(item.unit) }}</text>
            </view>
          </view>
          <view v-if="(detail.items || []).length === 0" class="empty-tip">暂无明细</view>
        </view>

        <!-- 凭证图片 -->
        <view v-if="imageUrls.length > 0" class="card">
          <view class="section-title">凭证图片</view>
          <view class="image-area">
            <image
                v-for="(url, index) in imageUrls"
                :key="index"
                :src="url"
                mode="aspectFill"
                class="evidence-img"
                @tap="previewImage(index)"
            />
          </view>
        </view>
      </template>

      <EmptyState v-if="!loading && !detail.id" title="出库单不存在" desc="请返回出库列表重试" />

      <view class="bottom-space"></view>
    </scroll-view>

    <view v-if="detail.status === '0'" class="footer-actions">
      <button class="btn-withdraw" :disabled="withdrawing" @tap="handleWithdraw">撤回申请</button>
    </view>
  </view>
</template>

<script setup>
import { computed, ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import EmptyState from '../../../components/EmptyState.vue'
import { getOutboundPreviewUrl, getStoreOutboundDetail, withdrawStoreOutbound } from '../../../utils/store-api'
import { formatQty, getUnitLabel } from '../../../utils/dict'
import { getWmsOutboundStatusLabel, getWmsOutboundTypeLabel } from '../../../utils/status.js'

/** 出库单状态 → 标签色，取值与 StatusEnum.WmsOutboundStatus 一致 */
const STATUS_CLASS = {
  '0': 'sc-tag-orange',
  '1': 'sc-tag-green',
  '2': 'sc-tag-red',
  '3': 'sc-tag-gray'
}

const loading = ref(false)
const withdrawing = ref(false)
const detail = ref({})
const imageUrls = ref([])

const statusClass = computed(() => STATUS_CLASS[detail.value.status] || 'sc-tag-gray')

/** 跨批次出库会按批次拆成多行，「商品种类」按商品去重，不能直接用行数 */
const productCount = computed(() => new Set((detail.value.items || []).map((item) => item.productId)).size)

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

/** 凭证字段存的是文件 ID 的 JSON 数组，逐个换取预览地址 */
async function loadEvidenceImages(orderId, raw) {
  imageUrls.value = []
  if (!raw) return
  let ids
  try {
    ids = JSON.parse(raw)
  } catch (e) {
    return
  }
  if (!Array.isArray(ids) || ids.length === 0) return

  const results = await Promise.all(ids.map(async (id) => {
    try {
      const res = await getOutboundPreviewUrl(orderId, id)
      return res && res.code === 200 ? res.data : ''
    } catch (e) {
      return ''
    }
  }))
  imageUrls.value = results.filter((url) => url)
}

function previewImage(index) {
  uni.previewImage({ urls: imageUrls.value, current: imageUrls.value[index] })
}

async function fetchDetail(id) {
  loading.value = true
  try {
    const res = await getStoreOutboundDetail(id)
    if (res.code === 200 && res.data) {
      detail.value = res.data
      await loadEvidenceImages(res.data.id, res.data.evidenceImages)
    }
  } catch (e) {
    console.error('获取出库单详情失败', e)
    // request 层已弹后端 msg，这里只兜本地异常
    if (!e || !e.code) {
      uni.showToast({ title: '加载失败，请重试', icon: 'none' })
    }
  } finally {
    loading.value = false
  }
}

function handleWithdraw() {
  uni.showModal({
    title: '确认撤回',
    content: '撤回后本单不再扣减库存，需要重新提交申请，是否继续？',
    success: async (res) => {
      if (!res.confirm) return
      withdrawing.value = true
      try {
        const result = await withdrawStoreOutbound(detail.value.id)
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

.goods-batch {
  display: block;
  margin-top: 6rpx;
  font-size: 22rpx;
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

.qty-pill-out {
  background: #fdecec;
  color: #d64545;
  font-weight: 600;
}

.image-area {
  display: flex;
  flex-wrap: wrap;
  gap: 16rpx;
  margin-top: 16rpx;
}

.evidence-img {
  width: 160rpx;
  height: 160rpx;
  border-radius: 16rpx;
  background: #f2f4f8;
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
</style>
