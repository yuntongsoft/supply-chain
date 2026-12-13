<template>
  <view class="page">
    <scroll-view scroll-y class="body">
      <template v-if="detail.id">
        <!-- 进度概览 -->
        <view class="card">
          <view class="head-row">
            <text class="doc-no">{{ detail.stocktakeNo }}</text>
            <view class="sc-tag sc-tag-blue">{{ getWmsStocktakeStatusLabel(detail.status) }}</view>
          </view>
          <view class="progress-row">
            <text class="progress-text">已盘 {{ countedCount }} / {{ rows.length }} 项</text>
            <text v-if="diffCount > 0" class="progress-diff">差异 {{ diffCount }} 项</text>
          </view>
          <view class="progress-track">
            <view class="progress-fill" :style="{ width: progressPercent + '%' }"></view>
          </view>
          <text class="type-tip">实盘 0 表示已清点为无货；未填写的项提交时按账面保留、不改账。可随时保存，下次进入继续录。</text>
        </view>

        <!-- 清点清单 -->
        <view class="card">
          <view class="head-row">
            <text class="section-title">清点清单</text>
            <text v-if="editable" class="add-btn" @tap="openPicker">+ 添加商品</text>
          </view>

          <view v-if="hintTotal > 0" class="hint-bar">
            <text class="hint-bar-text">{{ hintTotal }} 条核对提示，仅供核对</text>
            <text class="hint-bar-toggle" @tap="hintsVisible = !hintsVisible">{{ hintsVisible ? '隐藏' : '显示' }}</text>
          </view>

          <view v-for="row in rows" :key="row.key" class="goods-item">
            <view class="goods-info">
              <view class="goods-name-row">
                <text class="goods-name">{{ row.productName }}</text>
                <text v-if="row.isNew" class="new-tag">新增</text>
              </view>
              <text class="goods-meta">
                账面 {{ formatQty(row.bookQty) }}{{ getUnitLabel(row.unit) }}
                <text v-if="Number(row.lockedQty) > 0"> · 在途占用 {{ formatQty(row.lockedQty) }}{{ getUnitLabel(row.unit) }}</text>
                <text v-if="row.specification"> · {{ row.specification }}</text>
              </text>
              <text v-if="row.batchNo !== null || row.expiryDate" class="goods-meta">
                批次 {{ row.batchNo === '' ? '未分批' : (row.batchNo || '-') }}<text v-if="row.expiryDate"> · 效期至 {{ row.expiryDate }}</text>
              </text>
              <text v-if="rowDiffText(row)" class="goods-diff" :class="rowDiffClass(row)">差异 {{ rowDiffText(row) }}</text>
              <template v-if="hintsVisible">
                <text
                    v-for="hint in hintsByKey[row.key]"
                    :key="hint.key"
                    class="goods-hint"
                    :class="'hint-' + hint.tone"
                >{{ hint.text }}</text>
              </template>
            </view>
            <view class="qty-box">
              <input
                  class="qty-input"
                  type="digit"
                  v-model="row.actualQtyText"
                  placeholder="实盘"
                  :disabled="!editable"
              />
              <text class="qty-unit">{{ getUnitLabel(row.unit) }}</text>
            </view>
          </view>

          <view v-if="rows.length === 0" class="empty-tip">没有在库商品，可点右上角添加商品做盘盈登记</view>
          <text v-else class="type-tip">添加到清单的商品账面数量以审核时实时库存为准</text>
        </view>

        <view v-if="detail.remark" class="card">
          <view class="section-title">盘点备注</view>
          <text class="remark-text">{{ detail.remark }}</text>
        </view>
      </template>

      <EmptyState v-if="!loading && !detail.id" title="盘点单不存在" desc="请返回盘点列表重试" />

      <view class="bottom-space"></view>
    </scroll-view>

    <view v-if="detail.status === '4'" class="footer-actions">
      <button class="btn-save" :disabled="saving || submitting" @tap="handleSave">保存进度</button>
      <button class="btn-submit" :disabled="saving || submitting" @tap="handleSubmit">提交审核</button>
    </view>

    <!-- 添加商品面板：全盘追加盘盈商品，从商品库选，不限于当前在库 -->
    <view v-if="pickerVisible" class="mask" @tap="pickerVisible = false">
      <view class="picker-panel" @tap.stop>
        <view class="picker-head">
          <text class="picker-title">添加清点商品</text>
          <text class="picker-close" @tap="pickerVisible = false">关闭</text>
        </view>
        <view class="picker-search">
          <input
              class="picker-input"
              v-model="pickerKeyword"
              placeholder="搜索商品名称或编码"
              confirm-type="search"
              @confirm="searchProducts"
          />
          <text class="picker-search-btn" @tap="searchProducts">搜索</text>
        </view>
        <scroll-view scroll-y class="picker-list">
          <view v-for="row in productRows" :key="row.id" class="picker-item" @tap="pickProduct(row)">
            <view class="picker-info">
              <text class="picker-name">{{ row.productName }}</text>
              <text class="picker-meta">{{ row.productCode }}{{ row.specification ? ' · ' + row.specification : '' }}</text>
            </view>
            <text class="picker-qty">{{ getUnitLabel(row.unit) }}</text>
          </view>
          <view v-if="pickerLoading" class="empty-tip">加载中...</view>
          <view v-else-if="productRows.length === 0" class="empty-tip">未找到商品</view>
        </scroll-view>
      </view>
    </view>
  </view>
</template>

<script setup>
import { computed, ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import EmptyState from '../../../components/EmptyState.vue'
import {
  getStoreStocktakeDetail,
  getProductList,
  saveStoreStocktake,
  submitStoreStocktake
} from '../../../utils/store-api.js'
import { formatQty, getUnitLabel } from '../../../utils/dict'
import { getWmsStocktakeStatusLabel } from '../../../utils/status.js'

const loading = ref(false)
const saving = ref(false)
const submitting = ref(false)
const detail = ref({})
const rows = ref([])

const pickerVisible = ref(false)
const pickerKeyword = ref('')
const pickerLoading = ref(false)
const productRows = ref([])

/** 只有盘点中(4)的单据允许录入，其余状态只读 */
const editable = computed(() => detail.value.status === '4')

/** 核对提示可整块隐藏，只做提醒，不改实盘也不拦截提交 */
const hintsVisible = ref(true)
const ZERO_OUTBOUND_DAYS = 30
const LARGE_DIFF_RATIO = 0.3

const isFilled = (row) => row.actualQtyText !== '' && row.actualQtyText !== null && row.actualQtyText !== undefined

const countedCount = computed(() => rows.value.filter(isFilled).length)

const diffCount = computed(() =>
  rows.value.filter((row) => isFilled(row) && Number(row.actualQtyText) !== Number(row.bookQty)).length
)

const progressPercent = computed(() => {
  if (rows.value.length === 0) return 0
  return Math.min(100, Math.round((countedCount.value / rows.value.length) * 100))
})

function rowDiffValue(row) {
  if (!isFilled(row)) return null
  return Number(row.actualQtyText) - Number(row.bookQty || 0)
}

function rowDiffText(row) {
  const diff = rowDiffValue(row)
  if (diff === null) return ''
  return diff > 0 ? `+${formatQty(diff)}` : formatQty(diff)
}

function rowDiffClass(row) {
  const diff = rowDiffValue(row)
  if (diff === null || diff === 0) return ''
  return diff > 0 ? 'diff-profit' : 'diff-loss'
}

/** 最近出库时间距今天数；时间缺失或无法解析返回 null */
function daysSinceOutbound(timeStr) {
  if (!timeStr) return null
  const date = new Date(String(timeStr).replace(/-/g, '/').replace('T', ' '))
  if (isNaN(date.getTime())) return null
  return Math.floor((Date.now() - date.getTime()) / 86400000)
}

/** 只做核对提醒，不修改实盘值，也不作为提交校验；在途占用行上已有徽标，不在这里重复 */
function rowHints(row) {
  const hints = []
  const book = Number(row.bookQty || 0)
  if (!row.isNew && isFilled(row)) {
    const diff = Number(row.actualQtyText) - book
    if (book > 0 && Math.abs(diff) / book >= LARGE_DIFF_RATIO) {
      hints.push({ key: 'large-diff', tone: 'danger', text: '差异超过账面 30%，请复核实盘数量' })
    } else if (book === 0 && diff > 0) {
      hints.push({ key: 'no-book', tone: 'warn', text: '账面为 0 的盘盈，请确认是漏记入库还是确有存货' })
    }
  }
  if (book > 0) {
    const days = daysSinceOutbound(row.lastOutboundTime)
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

const hintsByKey = computed(() => {
  const map = {}
  rows.value.forEach((row) => {
    map[row.key] = rowHints(row)
  })
  return map
})

const hintTotal = computed(() =>
  Object.values(hintsByKey.value).reduce((total, hints) => total + hints.length, 0)
)

function buildRows(items) {
  return (items || []).map((item) => ({
    key: `item-${item.id}`,
    itemId: item.id,
    productId: item.productId,
    productName: item.productName,
    specification: item.specification,
    unit: item.unit,
    batchNo: item.batchNo ?? null,
    expiryDate: item.expiryDate || null,
    bookQty: item.bookQty,
    lockedQty: item.lockedQty,
    lastOutboundTime: item.lastOutboundTime || null,
    actualQtyText: item.actualQty === null || item.actualQty === undefined ? '' : String(item.actualQty),
    savedText: item.actualQty === null || item.actualQty === undefined ? '' : String(item.actualQty),
    isNew: false
  }))
}

async function fetchDetail() {
  loading.value = true
  try {
    const res = await getStoreStocktakeDetail(detail.value.id)
    if (res.code === 200 && res.data) {
      detail.value = res.data
      rows.value = buildRows(res.data.items)
    }
  } catch (e) {
    if (!e || !e.code) uni.showToast({ title: '加载失败，请重试', icon: 'none' })
  } finally {
    loading.value = false
  }
}

function validateRows() {
  for (const row of rows.value) {
    if (!isFilled(row)) continue
    const num = Number(row.actualQtyText)
    if (!Number.isFinite(num) || num < 0) {
      uni.showToast({ title: `「${row.productName}」实盘数量不合法`, icon: 'none' })
      return false
    }
  }
  return true
}

/** 只提交有改动的行；已有行清空实盘时传 null，后端按未盘处理 */
function buildSaveLines() {
  const lines = []
  for (const row of rows.value) {
    if (row.isNew) {
      if (!isFilled(row)) continue
      lines.push({ productId: row.productId, actualQty: Number(row.actualQtyText) })
      continue
    }
    if (row.actualQtyText === row.savedText) continue
    lines.push({
      itemId: row.itemId,
      productId: row.productId,
      actualQty: isFilled(row) ? Number(row.actualQtyText) : null
    })
  }
  return lines
}

async function saveIfNeeded(silent) {
  const lines = buildSaveLines()
  if (lines.length === 0) return true
  saving.value = true
  try {
    const res = await saveStoreStocktake(detail.value.id, { items: lines })
    if (res.code !== 200) return false
    // 新增行的 itemId 由后端生成，保存后重新拉详情才能继续增量保存
    await fetchDetail()
    if (!silent) uni.showToast({ title: '已保存', icon: 'success' })
    return true
  } catch (e) {
    if (!e || !e.code) uni.showToast({ title: '保存失败，请重试', icon: 'none' })
    return false
  } finally {
    saving.value = false
  }
}

async function handleSave() {
  if (!editable.value) return
  if (!validateRows()) return
  if (buildSaveLines().length === 0) {
    uni.showToast({ title: '没有需要保存的修改', icon: 'none' })
    return
  }
  await saveIfNeeded(false)
}

async function handleSubmit() {
  if (!editable.value) return
  if (!validateRows()) return
  if (countedCount.value === 0) {
    uni.showToast({ title: '请至少录入一项实盘数量再提交', icon: 'none' })
    return
  }
  const missed = rows.value.filter((row) => !isFilled(row)).length
  const content = missed > 0
    ? `还有 ${missed} 项未录入实盘，提交后按账面保留、不改账，是否提交？`
    : '提交后由总部审核，审核通过才会按差异调整账面数量，是否继续？'
  uni.showModal({
    title: '确认提交',
    content,
    success: (res) => {
      if (res.confirm) doSubmit(missed > 0)
    }
  })
}

async function doSubmit(confirmMissed) {
  submitting.value = true
  try {
    const saved = await saveIfNeeded(true)
    if (!saved) return
    const res = await submitStoreStocktake(detail.value.id, { confirmMissed })
    if (res.code === 200) {
      uni.showToast({ title: '已提交，等待总部审核', icon: 'success' })
      setTimeout(() => {
        uni.redirectTo({ url: `/pages/store/stocktake/detail?id=${detail.value.id}` })
      }, 800)
    }
  } catch (e) {
    if (!e || !e.code) uni.showToast({ title: '提交失败，请重试', icon: 'none' })
  } finally {
    submitting.value = false
  }
}

function openPicker() {
  pickerVisible.value = true
  if (productRows.value.length === 0) {
    searchProducts()
  }
}

async function searchProducts() {
  pickerLoading.value = true
  try {
    const params = {}
    if (pickerKeyword.value) params.keyword = pickerKeyword.value.trim()
    const res = await getProductList(params)
    if (res.code === 200) {
      productRows.value = Array.isArray(res.data) ? res.data : (res.data?.records || [])
    }
  } catch (e) {
    if (!e || !e.code) uni.showToast({ title: '加载失败，请重试', icon: 'none' })
  } finally {
    pickerLoading.value = false
  }
}

function pickProduct(row) {
  if (rows.value.some((item) => Number(item.productId) === Number(row.id))) {
    uni.showToast({ title: '该商品已在清单中', icon: 'none' })
    return
  }
  rows.value.push({
    key: `new-${row.id}-${Date.now()}`,
    itemId: null,
    productId: row.id,
    productName: row.productName,
    specification: row.specification,
    unit: row.unit,
    batchNo: null,
    expiryDate: null,
    bookQty: 0,
    lockedQty: 0,
    lastOutboundTime: null,
    actualQtyText: '',
    savedText: '',
    isNew: true
  })
  pickerVisible.value = false
}

onLoad((options) => {
  if (options?.id) {
    detail.value = { id: Number(options.id) }
    fetchDetail()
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
.sc-tag-blue { background: #e8edff; color: #3b5bdb; }

.section-title {
  font-size: 26rpx;
  font-weight: 600;
  color: #1f2937;
}

.add-btn {
  font-size: 24rpx;
  color: #3b5bdb;
  font-weight: 600;
}

.progress-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 18rpx;
}

.progress-text {
  font-size: 24rpx;
  color: #1f2937;
  font-weight: 600;
}

.progress-diff {
  font-size: 22rpx;
  color: #b45309;
}

.progress-track {
  height: 12rpx;
  margin-top: 12rpx;
  background: #eef1f6;
  border-radius: 999rpx;
  overflow: hidden;
}

.progress-fill {
  height: 100%;
  background: #3b5bdb;
  border-radius: 999rpx;
  transition: width 0.2s ease;
}

.type-tip {
  display: block;
  margin-top: 16rpx;
  font-size: 21rpx;
  color: #9aa3b2;
  line-height: 1.5;
}

.remark-text {
  display: block;
  margin-top: 12rpx;
  font-size: 24rpx;
  color: #4b5563;
  line-height: 1.5;
  word-break: break-all;
}

.goods-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20rpx;
  padding: 20rpx 0;
  border-bottom: 1rpx solid #f3f5f9;
}

.goods-item:last-of-type {
  border-bottom: none;
}

.goods-info {
  flex: 1;
  min-width: 0;
}

.goods-name-row {
  display: flex;
  align-items: center;
  gap: 10rpx;
}

.goods-name {
  font-size: 27rpx;
  font-weight: 500;
  color: #1f2937;
  line-height: 1.4;
}

.new-tag {
  flex-shrink: 0;
  padding: 2rpx 12rpx;
  border-radius: 999rpx;
  background: #fff4e5;
  color: #b45309;
  font-size: 19rpx;
}

.goods-meta {
  display: block;
  margin-top: 6rpx;
  font-size: 21rpx;
  color: #9aa3b2;
}

.goods-diff {
  display: block;
  margin-top: 6rpx;
  font-size: 21rpx;
  font-weight: 600;
}

.diff-profit { color: #0e9f6e; }
.diff-loss { color: #d64545; }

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

.qty-box {
  display: flex;
  align-items: center;
  gap: 10rpx;
  flex-shrink: 0;
}

.qty-input {
  width: 140rpx;
  height: 60rpx;
  padding: 0 14rpx;
  box-sizing: border-box;
  background: #f2f4f8;
  border-radius: 12rpx;
  font-size: 25rpx;
  color: #1f2937;
  text-align: right;
}

.qty-unit {
  font-size: 22rpx;
  color: #8a94a6;
}

.empty-tip {
  padding: 28rpx 0;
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
  display: flex;
  gap: 20rpx;
  padding: 16rpx 24rpx calc(16rpx + env(safe-area-inset-bottom));
  background: #ffffff;
  box-shadow: 0 -4rpx 16rpx rgba(17, 24, 39, 0.05);
}

.btn-save,
.btn-submit {
  flex: 1;
  height: 88rpx;
  line-height: 88rpx;
  border-radius: 999rpx;
  font-size: 29rpx;
  font-weight: 600;
  border: none;
}

.btn-save {
  background: #eef1f8;
  color: #3b5bdb;
}

.btn-submit {
  background: #3b5bdb;
  color: #ffffff;
}

.btn-save[disabled],
.btn-submit[disabled] {
  opacity: 0.6;
}

/* 商品选择面板 */
.mask {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  bottom: 0;
  background: rgba(17, 24, 39, 0.45);
  z-index: 99;
  display: flex;
  align-items: flex-end;
}

.picker-panel {
  width: 100%;
  max-height: 76vh;
  background: #ffffff;
  border-radius: 28rpx 28rpx 0 0;
  padding: 24rpx 24rpx calc(24rpx + env(safe-area-inset-bottom));
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
}

.picker-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.picker-title {
  font-size: 28rpx;
  font-weight: 600;
  color: #1f2937;
}

.picker-close {
  font-size: 24rpx;
  color: #8a94a6;
}

.picker-search {
  display: flex;
  align-items: center;
  gap: 16rpx;
  margin: 18rpx 0 8rpx;
}

.picker-input {
  flex: 1;
  height: 68rpx;
  padding: 0 24rpx;
  box-sizing: border-box;
  background: #f2f4f8;
  border-radius: 999rpx;
  font-size: 25rpx;
  color: #1f2937;
}

.picker-search-btn {
  flex-shrink: 0;
  font-size: 25rpx;
  color: #3b5bdb;
  font-weight: 600;
}

.picker-list {
  flex: 1;
  min-height: 320rpx;
  max-height: 52vh;
}

.picker-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20rpx;
  padding: 22rpx 0;
  border-bottom: 1rpx solid #f3f5f9;
}

.picker-info {
  flex: 1;
  min-width: 0;
}

.picker-name {
  display: block;
  font-size: 27rpx;
  color: #1f2937;
  font-weight: 500;
}

.picker-meta {
  display: block;
  margin-top: 6rpx;
  font-size: 21rpx;
  color: #9aa3b2;
}

.picker-qty {
  flex-shrink: 0;
  font-size: 22rpx;
  color: #6b7280;
}
</style>
