<template>
  <view class="page">
    <scroll-view scroll-y class="body">
      <!-- 调入门店与类型 -->
      <view class="card">
        <view class="section-title required">调入门店</view>
        <picker mode="selector" :range="storeOptions" range-key="storeName" @change="onStoreChange">
          <view class="picker-row">
            <text class="picker-value">{{ selectedStore ? selectedStore.storeName : '请选择调入门店' }}</text>
            <text class="picker-arrow">选择</text>
          </view>
        </picker>
        <view v-if="storesLoaded && storeOptions.length === 0" class="type-tip">暂无可调入门店</view>

        <view class="section-title gap required">调拨类型</view>
        <view class="type-row">
          <view
              v-for="type in transferTypes"
              :key="type.value"
              class="type-item"
              :class="{ active: form.transferType === type.value }"
              @tap="form.transferType = type.value"
          >
            <text class="type-label">{{ type.label }}</text>
          </view>
        </view>
        <text class="type-tip">提交后由总部审核，通过后调出仓立即扣减并生成出库单，调入仓待收货期间占用在途</text>
      </view>

      <!-- 调拨商品 -->
      <view class="card">
        <view class="head-row">
          <text class="section-title">调拨商品</text>
          <text class="add-btn" @tap="openPicker">+ 添加商品</text>
        </view>

        <view v-for="(item, index) in items" :key="item.productId" class="goods-item">
          <view class="goods-info">
            <text class="goods-name">{{ item.productName }}</text>
            <text class="goods-meta">
              可用 {{ formatQty(item.availableQty) }}{{ getUnitLabel(item.unit) }}
              <text v-if="item.specification"> · {{ item.specification }}</text>
            </text>
          </view>
          <view class="qty-box">
            <input
                class="qty-input"
                type="digit"
                v-model="item.transferQty"
                placeholder="调拨"
            />
            <text class="qty-unit">{{ getUnitLabel(item.unit) }}</text>
            <text class="del-btn" @tap="removeItem(index)">删除</text>
          </view>
        </view>

        <view v-if="items.length === 0" class="empty-tip">还没有调拨商品，点右上角添加</view>
        <text v-else class="type-tip">调拨数量按调出仓可用数量校验，在途占用不可再出库</text>
      </view>

      <!-- 备注 -->
      <view class="card">
        <view class="section-title">调拨备注（可选）</view>
        <textarea
            class="remark-textarea"
            v-model="form.remark"
            placeholder="如门店间调货、临期调剂..."
            maxlength="200"
        />
        <view class="char-count">{{ (form.remark || '').length }}/200</view>
      </view>

      <view class="bottom-space"></view>
    </scroll-view>

    <view class="footer-actions">
      <button class="btn-submit" :disabled="submitting" @tap="handleSubmit">提交调拨</button>
    </view>

    <!-- 商品选择面板：只能选本店有可用库存的商品 -->
    <view v-if="pickerVisible" class="mask" @tap="pickerVisible = false">
      <view class="picker-panel" @tap.stop>
        <view class="picker-head">
          <text class="picker-title">选择调拨商品</text>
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
import { onLoad } from '@dcloudio/uni-app'
import { createStoreTransfer, getStoreInventoryList, getStoreTransferStores } from '@/utils/store-api.js'
import { formatQty, getUnitLabel } from '@/utils/dict'
import { appendInventoryRows, mergeInventoryByProduct } from '@/utils/inventory'
import { WMS_TRANSFER_TYPE } from '@/utils/status.js'

const transferTypes = Object.keys(WMS_TRANSFER_TYPE).map(value => ({
  value,
  label: WMS_TRANSFER_TYPE[value]
}))

const submitting = ref(false)
const items = ref([])
const stores = ref([])
const storesLoaded = ref(false)

const form = reactive({
  toStoreId: null,
  transferType: transferTypes[0].value,
  remark: ''
})

const storeOptions = computed(() => stores.value)
const selectedStore = computed(() => stores.value.find(store => store.storeId === form.toStoreId) || null)

const pickerVisible = ref(false)
const pickerKeyword = ref('')
const pickerLoading = ref(false)
const stockRows = ref([])
const stockPage = ref(1)
const stockHasMore = ref(true)
const pageSize = 20

function onStoreChange(e) {
  const store = storeOptions.value[Number(e.detail.value)]
  form.toStoreId = store ? store.storeId : null
}

async function fetchStores() {
  try {
    const res = await getStoreTransferStores()
    if (res.code === 200 && Array.isArray(res.data)) {
      stores.value = res.data
    }
  } catch (e) {
    if (!e || !e.code) uni.showToast({ title: '加载门店失败，请重试', icon: 'none' })
  } finally {
    storesLoaded.value = true
  }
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
  stockPage.value = 1
  stockHasMore.value = true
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
  // 可用量 = 账面数量 - 在途占用，后端锁定后按同一口径复核
  const availableQty = Number(row.availableQty != null ? row.availableQty : row.quantity) || 0
  if (availableQty <= 0) {
    uni.showToast({ title: '该商品暂无可用库存', icon: 'none' })
    return
  }
  items.value.push({
    productId: row.productId,
    productName: row.productName,
    specification: row.specification,
    unit: row.unit,
    availableQty,
    transferQty: ''
  })
  pickerVisible.value = false
}

function removeItem(index) {
  items.value.splice(index, 1)
}

async function submit() {
  submitting.value = true
  try {
    const res = await createStoreTransfer({
      toStoreId: form.toStoreId,
      transferType: form.transferType,
      remark: form.remark.trim() || null,
      items: items.value.map(item => ({
        productId: item.productId,
        transferQty: Number(item.transferQty)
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

function handleSubmit() {
  if (!form.toStoreId) {
    uni.showToast({ title: '请选择调入门店', icon: 'none' })
    return
  }
  if (items.value.length === 0) {
    uni.showToast({ title: '请至少添加一个调拨商品', icon: 'none' })
    return
  }
  const invalid = items.value.find(item => !(Number(item.transferQty) > 0))
  if (invalid) {
    uni.showToast({ title: `请填写「${invalid.productName}」的调拨数量`, icon: 'none' })
    return
  }
  const over = items.value.find(item => Number(item.transferQty) > item.availableQty)
  if (over) {
    uni.showToast({ title: `「${over.productName}」调拨数量超过可用库存`, icon: 'none' })
    return
  }

  uni.showModal({
    title: '确认提交',
    content: '提交后由总部审核，通过才会在两侧仓库入账，是否继续？',
    success: (res) => {
      if (res.confirm) submit()
    }
  })
}

onLoad(() => {
  fetchStores()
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

.section-title.gap {
  margin-top: 28rpx;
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

.type-row {
  display: flex;
  flex-wrap: wrap;
  gap: 16rpx;
  margin-top: 18rpx;
}

.type-item {
  padding: 14rpx 28rpx;
  border-radius: 999rpx;
  background: #f2f4f8;
  border: 1rpx solid transparent;
}

.type-item.active {
  background: #e8edff;
  border-color: #3b5bdb;
}

.type-label {
  font-size: 24rpx;
  color: #4b5563;
}

.type-item.active .type-label {
  color: #3b5bdb;
  font-weight: 600;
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
