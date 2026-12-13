<template>
  <view class="page">
    <scroll-view scroll-y class="body">
      <!-- 盘点类型 -->
      <view class="card">
        <view class="section-title">盘点类型</view>
        <view class="type-options">
          <view class="type-option" :class="{ active: form.stocktakeType === '1' }" @tap="switchType('1')">
            <text class="type-name">抽盘</text>
            <text class="type-desc">只登记现场清点出的差异商品</text>
          </view>
          <view class="type-option" :class="{ active: form.stocktakeType === '0' }" @tap="switchType('0')">
            <text class="type-name">全盘</text>
            <text class="type-desc">按在库批次生成清单，逐批清点</text>
          </view>
        </view>
      </view>

      <!-- 清点日期 -->
      <view class="card">
        <view class="section-title">清点日期</view>
        <picker mode="date" :value="form.checkDate" :end="maxDate" @change="onDateChange">
          <view class="picker-row">
            <text class="picker-value">{{ form.checkDate || '请选择' }}</text>
            <text class="picker-arrow">修改</text>
          </view>
        </picker>
        <text class="type-tip">差异在总部审核时写入库存流水，审核前的账面数量以当天库存为准</text>
      </view>

      <!-- 盘点商品：抽盘手选，全盘由系统生成 -->
      <view v-if="form.stocktakeType === '1'" class="card">
        <view class="head-row">
          <text class="section-title">盘点商品</text>
          <text class="add-btn" @tap="openPicker">+ 添加商品</text>
        </view>

        <view v-for="(item, index) in items" :key="item.productId" class="goods-item">
          <view class="goods-info">
            <text class="goods-name">{{ item.productName }}</text>
            <text class="goods-meta">
              账面 {{ formatQty(item.bookQty) }}{{ getUnitLabel(item.unit) }}
              <text v-if="item.specification"> · {{ item.specification }}</text>
            </text>
            <text v-if="item.actualQty !== ''" class="goods-diff" :class="diffClass(item)">
              差异 {{ signedQty(diffOf(item)) }}{{ getUnitLabel(item.unit) }}
            </text>
          </view>
          <view class="qty-box">
            <input
                class="qty-input"
                type="digit"
                v-model="item.actualQty"
                placeholder="实盘"
            />
            <text class="qty-unit">{{ getUnitLabel(item.unit) }}</text>
            <text class="del-btn" @tap="removeItem(index)">删除</text>
          </view>
        </view>

        <view v-if="items.length === 0" class="empty-tip">还没有盘点商品，点右上角添加</view>
        <text v-else class="type-tip">实盘 0 表示该商品已全部清点为无货，不会被忽略</text>
      </view>

      <view v-else class="card">
        <view class="section-title">全盘范围</view>
        <text class="type-tip">
          系统按本店在库批次自动生成清点清单，一个批次一行，含在途占用的批次（按可用数量盘点）。
          创建后进入清点页，可随时保存；漏盘的批次提交时按账面保留、不改账。
        </text>
      </view>

      <!-- 备注 -->
      <view class="card">
        <view class="section-title">盘点备注（可选）</view>
        <textarea
            class="remark-textarea"
            v-model="form.remark"
            placeholder="如临期核查、周度抽盘、怀疑串货..."
            maxlength="200"
        />
        <view class="char-count">{{ (form.remark || '').length }}/200</view>
      </view>

      <view class="bottom-space"></view>
    </scroll-view>

    <view class="footer-actions">
      <button class="btn-submit" :disabled="submitting" @tap="handleSubmit">
        {{ form.stocktakeType === '0' ? '创建并开始清点' : '提交盘点' }}
      </button>
    </view>

    <!-- 商品选择面板：只能选本店在库商品 -->
    <view v-if="pickerVisible" class="mask" @tap="pickerVisible = false">
      <view class="picker-panel" @tap.stop>
        <view class="picker-head">
          <text class="picker-title">选择盘点商品</text>
          <text class="picker-close" @tap="pickerVisible = false">关闭</text>
        </view>
        <view class="picker-search">
          <input
              class="picker-input"
              v-model="pickerKeyword"
              placeholder="搜索商品名称或编码"
              confirm-type="search"
              @confirm="searchStock"
          />
          <text class="picker-search-btn" @tap="searchStock">搜索</text>
        </view>
        <scroll-view scroll-y class="picker-list" @scrolltolower="loadMoreStock" :lower-threshold="80">
          <view v-for="row in stockRows" :key="row.productId" class="picker-item" @tap="pickProduct(row)">
            <view class="picker-info">
              <text class="picker-name">{{ row.productName }}</text>
              <text class="picker-meta">{{ row.productCode }}{{ row.specification ? ' · ' + row.specification : '' }}</text>
            </view>
            <text class="picker-qty">账面 {{ formatQty(row.availableQty) }}{{ getUnitLabel(row.unit) }}</text>
          </view>
          <view v-if="pickerLoading" class="empty-tip">加载中...</view>
          <view v-else-if="stockRows.length === 0" class="empty-tip">未找到在库商品</view>
        </scroll-view>
      </view>
    </view>
  </view>
</template>

<script setup>
import { computed, reactive, ref } from 'vue'
import { createStoreStocktake, getStoreInventoryList } from '@/utils/store-api.js'
import { formatQty, getUnitLabel } from '@/utils/dict'
import { appendInventoryRows, mergeInventoryByProduct } from '@/utils/inventory'

/** 全盘由系统按在库商品生成清单，抽盘由门店手选差异商品 */
const STOCKTAKE_TYPE_FULL = '0'
const STOCKTAKE_TYPE_SAMPLE = '1'

const submitting = ref(false)
const items = ref([])

const today = () => {
  const now = new Date()
  const month = String(now.getMonth() + 1).padStart(2, '0')
  const day = String(now.getDate()).padStart(2, '0')
  return `${now.getFullYear()}-${month}-${day}`
}

const form = reactive({
  stocktakeType: STOCKTAKE_TYPE_SAMPLE,
  checkDate: today(),
  remark: ''
})

/** 切换类型时清空手选的商品，避免全盘单误带抽盘明细 */
function switchType(type) {
  if (form.stocktakeType === type) return
  form.stocktakeType = type
  items.value = []
}

/** 补盘只能往回补，未来的清点日期没有意义 */
const maxDate = computed(() => today())

const pickerVisible = ref(false)
const pickerKeyword = ref('')
const pickerLoading = ref(false)
const stockRows = ref([])
const stockPage = ref(1)
const stockHasMore = ref(true)
const pageSize = 20

function onDateChange(e) {
  form.checkDate = e.detail.value
}

function openPicker() {
  pickerVisible.value = true
  if (stockRows.value.length === 0) {
    fetchStock(false)
  }
}

async function fetchStock(isLoadMore) {
  if (pickerLoading.value || (isLoadMore && !stockHasMore.value)) return
  const requestPage = isLoadMore ? stockPage.value + 1 : 1
  pickerLoading.value = true
  try {
    const params = { pageNum: requestPage, pageSize }
    if (pickerKeyword.value) params.keyword = pickerKeyword.value.trim()
    const res = await getStoreInventoryList(params)
    if (res.code === 200 && res.data) {
      const records = mergeInventoryByProduct(res.data.records || [])
      stockRows.value = appendInventoryRows(isLoadMore ? stockRows.value : [], records)
      stockPage.value = requestPage
      stockHasMore.value = requestPage * pageSize < (res.data.total || 0)
    }
  } catch (e) {
    if (!e || !e.code) uni.showToast({ title: '加载失败，请重试', icon: 'none' })
  } finally {
    pickerLoading.value = false
  }
}

function searchStock() {
  fetchStock(false)
}

function loadMoreStock() {
  fetchStock(true)
}

function pickProduct(row) {
  if (items.value.some(item => item.productId === row.productId)) {
    uni.showToast({ title: '该商品已在明细中', icon: 'none' })
    return
  }
  items.value.push({
    productId: row.productId,
    productName: row.productName,
    specification: row.specification,
    unit: row.unit,
    // 账面基准取可用量（账面 - 在途占用），与后端审核时重算口径一致
    bookQty: row.availableQty,
    actualQty: ''
  })
  pickerVisible.value = false
}

function removeItem(index) {
  items.value.splice(index, 1)
}

function diffOf(item) {
  return Number(item.actualQty) - Number(item.bookQty || 0)
}

function signedQty(value) {
  return value > 0 ? `+${formatQty(value)}` : formatQty(value)
}

function diffClass(item) {
  const diff = diffOf(item)
  if (diff > 0) return 'diff-profit'
  return diff < 0 ? 'diff-loss' : ''
}

async function submit() {
  submitting.value = true
  try {
    const res = await createStoreStocktake({
      stocktakeType: form.stocktakeType,
      checkDate: form.checkDate,
      remark: form.remark.trim() || null,
      items: items.value.map(item => ({
        productId: item.productId,
        actualQty: Number(item.actualQty)
      }))
    })
    if (res.code === 200) {
      uni.showToast({ title: '已提交，等待总部审核', icon: 'success' })
      setTimeout(() => uni.navigateBack(), 800)
    }
  } catch (e) {
    if (!e || !e.code) uni.showToast({ title: '提交失败，请重试', icon: 'none' })
  } finally {
    submitting.value = false
  }
}

/** 全盘只建单，实盘数量在清点页分批录入 */
async function submitFull() {
  submitting.value = true
  try {
    const res = await createStoreStocktake({
      stocktakeType: STOCKTAKE_TYPE_FULL,
      checkDate: form.checkDate,
      remark: form.remark.trim() || null
    })
    if (res.code === 200) {
      uni.showToast({ title: '已创建，开始清点', icon: 'success' })
      setTimeout(() => {
        uni.redirectTo({ url: `/pages/store/stocktake/count?id=${res.data}` })
      }, 800)
    }
  } catch (e) {
    if (!e || !e.code) uni.showToast({ title: '创建失败，请重试', icon: 'none' })
  } finally {
    submitting.value = false
  }
}

function handleSubmit() {
  if (!form.checkDate) {
    uni.showToast({ title: '请选择清点日期', icon: 'none' })
    return
  }
  if (form.stocktakeType === STOCKTAKE_TYPE_FULL) {
    uni.showModal({
      title: '确认创建全盘单',
      content: '将按本店当前在库商品生成清点清单，创建后进入清点页逐项录入实盘数量，是否继续？',
      success: (res) => {
        if (res.confirm) submitFull()
      }
    })
    return
  }
  if (items.value.length === 0) {
    uni.showToast({ title: '请至少添加一个盘点商品', icon: 'none' })
    return
  }
  const missing = items.value.find(item => item.actualQty === '' || item.actualQty === null)
  if (missing) {
    uni.showToast({ title: `请填写「${missing.productName}」的实盘数量`, icon: 'none' })
    return
  }
  const invalid = items.value.find(item => !(Number(item.actualQty) >= 0))
  if (invalid) {
    uni.showToast({ title: `「${invalid.productName}」实盘数量不合法`, icon: 'none' })
    return
  }

  uni.showModal({
    title: '确认提交',
    content: '提交后由总部审核，审核通过才会按差异调整账面数量，是否继续？',
    success: (res) => {
      if (res.confirm) submit()
    }
  })
}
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
}

.section-title {
  font-size: 26rpx;
  font-weight: 600;
  color: #1f2937;
}

.type-options {
  display: flex;
  gap: 20rpx;
  margin-top: 18rpx;
}

.type-option {
  flex: 1;
  padding: 20rpx 22rpx;
  background: #f8f9fb;
  border: 1rpx solid #eef1f6;
  border-radius: 16rpx;
}

.type-option.active {
  background: #eef1fd;
  border-color: #3b5bdb;
}

.type-name {
  display: block;
  font-size: 27rpx;
  font-weight: 600;
  color: #1f2937;
}

.type-option.active .type-name {
  color: #3b5bdb;
}

.type-desc {
  display: block;
  margin-top: 6rpx;
  font-size: 21rpx;
  color: #8a94a6;
  line-height: 1.4;
}

.picker-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 18rpx;
  padding: 20rpx 22rpx;
  background: #f8f9fb;
  border-radius: 16rpx;
}

.picker-value {
  font-size: 26rpx;
  color: #1f2937;
  font-weight: 500;
}

.picker-arrow {
  font-size: 22rpx;
  color: #3b5bdb;
}

.type-tip {
  display: block;
  margin-top: 16rpx;
  font-size: 21rpx;
  color: #9aa3b2;
  line-height: 1.5;
}

.add-btn {
  font-size: 24rpx;
  color: #3b5bdb;
  font-weight: 600;
}

.goods-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 20rpx;
  padding: 20rpx 0;
  border-bottom: 1rpx solid #f3f5f9;
}

.goods-item:last-child {
  border-bottom: none;
}

.goods-info {
  flex: 1;
  min-width: 0;
}

.goods-name {
  display: block;
  font-size: 27rpx;
  font-weight: 500;
  color: #1f2937;
  line-height: 1.4;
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

.qty-box {
  display: flex;
  align-items: center;
  gap: 10rpx;
  flex-shrink: 0;
}

.qty-input {
  width: 130rpx;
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

.del-btn {
  font-size: 22rpx;
  color: #d64545;
  padding: 6rpx 4rpx;
}

.remark-textarea {
  width: 100%;
  height: 160rpx;
  margin-top: 16rpx;
  padding: 18rpx 20rpx;
  box-sizing: border-box;
  background: #f8f9fb;
  border-radius: 16rpx;
  font-size: 25rpx;
  color: #1f2937;
}

.char-count {
  margin-top: 8rpx;
  text-align: right;
  font-size: 21rpx;
  color: #b6bdc9;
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
  padding: 16rpx 24rpx calc(16rpx + env(safe-area-inset-bottom));
  background: #ffffff;
  box-shadow: 0 -4rpx 16rpx rgba(17, 24, 39, 0.05);
}

.btn-submit {
  height: 88rpx;
  line-height: 88rpx;
  border-radius: 999rpx;
  background: #3b5bdb;
  color: #ffffff;
  font-size: 29rpx;
  font-weight: 600;
  border: none;
}

.btn-submit[disabled] {
  background: #c3cae6;
  color: #ffffff;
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
