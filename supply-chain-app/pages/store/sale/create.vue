<template>
  <view class="page">
    <scroll-view scroll-y class="body">
      <!-- 销售时间 -->
      <view class="card">
        <view class="section-title required">销售时间</view>
        <view class="time-row">
          <picker mode="date" :value="dateValue" :end="today" @change="onDateChange">
            <view class="time-pill">{{ dateValue }}</view>
          </picker>
          <picker mode="time" :value="timeValue" @change="onTimeChange">
            <view class="time-pill">{{ timeValue }}</view>
          </picker>
        </view>
        <text class="type-tip">按实际成交时间填写，毛利报表按此归期；补录较早交易建议由总部导入</text>
      </view>

      <!-- 销售商品 -->
      <view class="card">
        <view class="head-row">
          <text class="section-title">销售商品</text>
          <text class="add-btn" @tap="openPicker">+ 添加商品</text>
        </view>

        <view v-for="(item, index) in items" :key="item.productId" class="goods-item">
          <view class="goods-info">
            <text class="goods-name">{{ item.productName }}</text>
            <text class="goods-meta">
              可用 {{ formatQty(item.stockQty) }}{{ getUnitLabel(item.unit) }}
              <text v-if="item.specification"> · {{ item.specification }}</text>
            </text>
          </view>
          <view class="input-box">
            <input
                class="qty-input"
                type="digit"
                v-model="item.qty"
                placeholder="数量"
            />
            <text class="qty-unit">{{ getUnitLabel(item.unit) }}</text>
            <input
                class="price-input"
                type="digit"
                v-model="item.salePrice"
                placeholder="成交价"
            />
            <text class="del-btn" @tap="removeItem(index)">删除</text>
          </view>
        </view>

        <view v-if="items.length === 0" class="empty-tip">还没有销售商品，点右上角添加</view>

        <view v-if="items.length > 0" class="total-row">
          <text class="total-label">预计销售额</text>
          <text class="total-value">¥{{ totalAmount }}</text>
        </view>
        <text class="type-tip">成交价需填写（零元赠送填 0）；数量不能超过可用库存</text>
      </view>

      <!-- 备注 -->
      <view class="card">
        <view class="section-title">备注</view>
        <textarea
            class="remark-textarea"
            v-model="form.remark"
            placeholder="选填，如支付方式、顾客说明等"
            maxlength="200"
        />
        <view class="char-count">{{ (form.remark || '').length }}/200</view>
      </view>

      <view class="bottom-space"></view>
    </scroll-view>

    <view class="footer-actions">
      <button class="btn-submit" :disabled="submitting" @tap="handleSubmit">提交登记</button>
    </view>

    <!-- 商品选择面板：只能选本店在库商品 -->
    <view v-if="pickerVisible" class="mask" @tap="pickerVisible = false">
      <view class="picker-panel" @tap.stop>
        <view class="picker-head">
          <text class="picker-title">选择销售商品</text>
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
            <text class="picker-qty">可用 {{ formatQty(row.availableQty) }}{{ getUnitLabel(row.unit) }}</text>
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
import { createStoreSale, getStoreInventoryList } from '@/utils/store-api.js'
import { formatQty, getUnitLabel } from '@/utils/dict'
import { appendInventoryRows, mergeInventoryByProduct } from '@/utils/inventory'

function pad(value) {
  return String(value).padStart(2, '0')
}

function nowDate() {
  const d = new Date()
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

function nowTime() {
  const d = new Date()
  return `${pad(d.getHours())}:${pad(d.getMinutes())}`
}

const today = nowDate()
const dateValue = ref(today)
const timeValue = ref(nowTime())

const submitting = ref(false)
const items = ref([])
const form = reactive({ remark: '' })

const pickerVisible = ref(false)
const pickerKeyword = ref('')
const pickerLoading = ref(false)
const stockRows = ref([])
const stockPage = ref(1)
const stockHasMore = ref(true)
const pageSize = 20

const totalAmount = computed(() => {
  const sum = items.value.reduce((acc, item) => {
    const qty = Number(item.qty)
    const price = Number(item.salePrice)
    if (!(qty > 0) || !(price >= 0) || item.salePrice === '') return acc
    return acc + qty * price
  }, 0)
  return sum.toFixed(2)
})

function onDateChange(e) {
  dateValue.value = e.detail.value
}

function onTimeChange(e) {
  timeValue.value = e.detail.value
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
    stockQty: row.availableQty,
    qty: '',
    salePrice: ''
  })
  pickerVisible.value = false
}

function removeItem(index) {
  items.value.splice(index, 1)
}

async function submit() {
  submitting.value = true
  try {
    const res = await createStoreSale({
      saleTime: `${dateValue.value} ${timeValue.value}:00`,
      remark: form.remark.trim() || null,
      items: items.value.map(item => ({
        productId: item.productId,
        qty: Number(item.qty),
        salePrice: Number(item.salePrice)
      }))
    })
    if (res.code === 200) {
      uni.showToast({ title: '登记成功', icon: 'success' })
      setTimeout(() => uni.navigateBack(), 800)
    }
  } catch (e) {
    if (!e || !e.code) uni.showToast({ title: '提交失败，请重试', icon: 'none' })
  } finally {
    submitting.value = false
  }
}

function handleSubmit() {
  if (items.value.length === 0) {
    uni.showToast({ title: '请添加销售商品', icon: 'none' })
    return
  }
  const invalid = items.value.find(item => !(Number(item.qty) > 0))
  if (invalid) {
    uni.showToast({ title: `请填写「${invalid.productName}」的销售数量`, icon: 'none' })
    return
  }
  const over = items.value.find(item => Number(item.qty) > Number(item.stockQty))
  if (over) {
    uni.showToast({ title: `「${over.productName}」数量超过可用库存`, icon: 'none' })
    return
  }
  const missingPrice = items.value.find(item => String(item.salePrice ?? '').trim() === '')
  if (missingPrice) {
    uni.showToast({ title: `请填写「${missingPrice.productName}」的成交价`, icon: 'none' })
    return
  }
  const badPrice = items.value.find(item => !(Number(item.salePrice) >= 0))
  if (badPrice) {
    uni.showToast({ title: `「${badPrice.productName}」成交价需为不小于 0 的数字`, icon: 'none' })
    return
  }

  uni.showModal({
    title: '确认登记',
    content: '提交后立即扣减本店库存，是否继续？',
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

.section-title.required::before {
  content: '*';
  color: #d64545;
  margin-right: 6rpx;
}

.time-row {
  display: flex;
  gap: 16rpx;
  margin-top: 18rpx;
}

.time-pill {
  padding: 14rpx 28rpx;
  border-radius: 14rpx;
  background: #f2f4f8;
  font-size: 25rpx;
  color: #1f2937;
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

.goods-item:last-of-type {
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

.input-box {
  display: flex;
  align-items: center;
  gap: 8rpx;
  flex-shrink: 0;
}

.qty-input {
  width: 110rpx;
  height: 60rpx;
  padding: 0 12rpx;
  box-sizing: border-box;
  background: #f2f4f8;
  border-radius: 12rpx;
  font-size: 25rpx;
  color: #1f2937;
  text-align: right;
}

.price-input {
  width: 120rpx;
  height: 60rpx;
  padding: 0 12rpx;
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

.total-row {
  display: flex;
  align-items: baseline;
  justify-content: flex-end;
  gap: 16rpx;
  margin-top: 20rpx;
  padding-top: 20rpx;
  border-top: 1rpx solid #f3f5f9;
}

.total-label {
  font-size: 23rpx;
  color: #8a94a6;
}

.total-value {
  font-size: 32rpx;
  font-weight: 700;
  color: #c2452d;
}

.remark-textarea {
  width: 100%;
  height: 140rpx;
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
