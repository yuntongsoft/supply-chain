<template>
  <view class="page">
    <scroll-view scroll-y class="body">
      <!-- 出库类型 -->
      <view class="card">
        <view class="section-title">出库类型</view>
        <view class="type-row">
          <view
              v-for="type in outboundTypes"
              :key="type.value"
              class="type-item"
              :class="{ active: form.outboundType === type.value }"
              @tap="form.outboundType = type.value"
          >
            <text class="type-label">{{ type.label }}</text>
          </view>
        </view>
        <text class="type-tip">报损/领用/其他出库需总部审核后才会扣减库存，退供由总部登记</text>
      </view>

      <!-- 出库商品 -->
      <view class="card">
        <view class="head-row">
          <text class="section-title">出库商品</text>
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
          <view class="qty-box">
            <input
                class="qty-input"
                type="digit"
                v-model="item.outboundQty"
                :placeholder="'0'"
            />
            <text class="qty-unit">{{ getUnitLabel(item.unit) }}</text>
            <text class="del-btn" @tap="removeItem(index)">删除</text>
          </view>
        </view>

        <view v-if="items.length === 0" class="empty-tip">还没有出库商品，点右上角添加</view>
      </view>

      <!-- 事由与凭证 -->
      <view class="card">
        <view class="section-title required">出库事由</view>
        <textarea
            class="remark-textarea"
            v-model="form.remark"
            placeholder="请填写报损原因、领用人或用途..."
            maxlength="200"
        />
        <view class="char-count">{{ (form.remark || '').length }}/200</view>

        <view class="section-title gap">凭证图片（可选）</view>
        <view class="upload-area">
          <view v-for="(img, index) in imageList" :key="index" class="image-item">
            <image :src="img" mode="aspectFill" class="uploaded-img" />
            <view class="delete-btn" @tap="deleteImage(index)">
              <ScIcon name="close" :size="20" color="#ffffff" :stroke="2.6" />
            </view>
          </view>
          <view v-if="imageList.length < 6" class="upload-btn" @tap="chooseImage">
            <text class="plus-icon">+</text>
            <text class="upload-text">上传图片</text>
          </view>
        </view>
        <text class="type-tip">最多 6 张，报损建议附上实物照片</text>
      </view>

      <view class="bottom-space"></view>
    </scroll-view>

    <view class="footer-actions">
      <button class="btn-submit" :disabled="submitting" @tap="handleSubmit">提交申请</button>
    </view>

    <!-- 商品选择面板：只能选本店在库商品 -->
    <view v-if="pickerVisible" class="mask" @tap="pickerVisible = false">
      <view class="picker-panel" @tap.stop>
        <view class="picker-head">
          <text class="picker-title">选择出库商品</text>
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
import { createStoreOutbound, getStoreInventoryList, uploadOutboundImage } from '@/utils/store-api.js'
import { formatQty, getUnitLabel } from '@/utils/dict'
import { appendInventoryRows, mergeInventoryByProduct } from '@/utils/inventory'
import { STORE_OUTBOUND_TYPES } from '@/utils/status.js'
import ScIcon from '@/components/ScIcon.vue'

const outboundTypes = STORE_OUTBOUND_TYPES
const submitting = ref(false)
const items = ref([])

const form = reactive({
  outboundType: STORE_OUTBOUND_TYPES[0].value,
  remark: ''
})

const imageList = ref([])
const uploadedFileIds = ref([])

const pickerVisible = ref(false)
const pickerKeyword = ref('')
const pickerLoading = ref(false)
const stockRows = ref([])
const stockPage = ref(1)
const stockHasMore = ref(true)
const pageSize = 20

const canSubmit = computed(() =>
    Boolean(form.outboundType) && items.value.length > 0 && form.remark.trim().length > 0)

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
    // 可用量 = 账面数量 - 在途占用，后端扣减守卫按同一口径复核
    stockQty: row.availableQty,
    outboundQty: ''
  })
  pickerVisible.value = false
}

function removeItem(index) {
  items.value.splice(index, 1)
}

const chooseImage = () => {
  const remainCount = 6 - imageList.value.length

  uni.chooseImage({
    count: remainCount,
    sizeType: ['compressed'],
    sourceType: ['album', 'camera'],
    success: async (res) => {
      for (const filePath of res.tempFilePaths) {
        try {
          uni.showLoading({ title: '上传中...', mask: true })
          const result = await uploadOutboundImage(filePath)
          imageList.value.push(filePath)
          uploadedFileIds.value.push(result.id || result.fileId)
          uni.hideLoading()
        } catch (error) {
          uni.hideLoading()
          console.error('上传出库凭证失败:', error)
          uni.showToast({ title: error.message || '上传失败', icon: 'none' })
        }
      }
    },
    fail: (err) => {
      if (err.errMsg !== 'chooseImage:fail cancel') {
        uni.showToast({ title: '选择图片失败', icon: 'none' })
      }
    }
  })
}

function deleteImage(index) {
  imageList.value.splice(index, 1)
  uploadedFileIds.value.splice(index, 1)
}

async function submit() {
  submitting.value = true
  try {
    const res = await createStoreOutbound({
      outboundType: form.outboundType,
      remark: form.remark.trim(),
      evidenceImages: uploadedFileIds.value.length > 0 ? JSON.stringify(uploadedFileIds.value) : null,
      items: items.value.map(item => ({
        productId: item.productId,
        outboundQty: Number(item.outboundQty),
        remark: null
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
  if (!canSubmit.value) {
    uni.showToast({ title: '请选择类型、商品并填写事由', icon: 'none' })
    return
  }
  const invalid = items.value.find(item => !(Number(item.outboundQty) > 0))
  if (invalid) {
    uni.showToast({ title: `请填写「${invalid.productName}」的出库数量`, icon: 'none' })
    return
  }
  const over = items.value.find(item => Number(item.outboundQty) > Number(item.stockQty))
  if (over) {
    uni.showToast({ title: `「${over.productName}」出库数量超过可用库存`, icon: 'none' })
    return
  }

  uni.showModal({
    title: '确认提交',
    content: '提交后由总部审核，通过才会扣减库存，是否继续？',
    success: (res) => {
      if (res.confirm) submit()
    }
  })
}

onLoad((options) => {
  if (options?.type && outboundTypes.some(item => item.value === options.type)) {
    form.outboundType = options.type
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

.upload-area {
  display: flex;
  flex-wrap: wrap;
  gap: 16rpx;
  margin-top: 16rpx;
}

.image-item {
  position: relative;
  width: 150rpx;
  height: 150rpx;
}

.uploaded-img {
  width: 150rpx;
  height: 150rpx;
  border-radius: 16rpx;
  background: #f2f4f8;
}

.delete-btn {
  position: absolute;
  top: -10rpx;
  right: -10rpx;
  width: 40rpx;
  height: 40rpx;
  /* 与异常上报页的删除角标同一套：红色实心 + 白描边，压在照片上仍有边界 */
  background: #dc2626;
  border: 2rpx solid #ffffff;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
}

.upload-btn {
  width: 150rpx;
  height: 150rpx;
  border: 2rpx dashed #d5dae3;
  border-radius: 16rpx;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  background: #fafbfc;
}

.plus-icon {
  font-size: 40rpx;
  color: #9aa3b2;
  line-height: 1;
}

.upload-text {
  margin-top: 8rpx;
  font-size: 21rpx;
  color: #9aa3b2;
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
