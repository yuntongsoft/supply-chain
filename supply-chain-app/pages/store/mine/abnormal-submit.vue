<template>
  <view class="submit-abnormal">
    <scroll-view scroll-y class="form-scroll">
      <!-- 订单信息 -->
      <view class="section">
        <view class="section-title">订单信息</view>
        <view class="info-card">
          <view class="info-row">
            <text class="label">采购单号：</text>
            <text class="value">{{ orderInfo.orderNo }}</text>
          </view>
          <view class="info-row">
            <text class="label">供应商：</text>
            <text class="value">{{ orderInfo.supplierName }}</text>
          </view>
          <view class="info-row">
            <text class="label">订单金额：</text>
            <text class="value amount">¥{{ orderInfo.totalAmount?.toFixed(2) || '0.00' }}</text>
          </view>
        </view>
      </view>

      <!-- 异常类型 -->
      <view class="section">
        <view class="section-title required">异常类型</view>
        <view class="type-grid">
          <view
              v-for="type in abnormalTypes"
              :key="type.value"
              class="type-item"
              :class="{ active: form.abnormalType === type.value }"
              @click="form.abnormalType = type.value"
          >
            <text class="type-icon">{{ type.icon }}</text>
            <text class="type-label">{{ type.label }}</text>
          </view>
        </view>
      </view>

      <!-- 异常描述 -->
      <view class="section">
        <view class="section-title required">异常描述</view>
        <textarea
            class="desc-textarea"
            placeholder="请详细描述异常情况，包括问题、数量、原因等..."
            v-model="form.description"
            maxlength="500"
        />
        <view class="char-count">{{ form.description.length }}/500</view>
      </view>

      <!-- 证据图片 -->
      <view class="section">
        <view class="section-title">证据图片（可选）</view>
        <view class="upload-area">
          <view
              v-for="(img, index) in imageList"
              :key="index"
              class="image-item"
          >
            <image :src="img" mode="aspectFill" class="uploaded-img" />
            <view class="delete-btn" @click="deleteImage(index)">×</view>
          </view>

          <view v-if="imageList.length < 9" class="upload-btn" @click="chooseImage">
            <text class="plus-icon">+</text>
            <text class="upload-text">上传图片</text>
          </view>
        </view>
        <view class="upload-tip">最多上传9张图片，支持jpg/png格式</view>
      </view>
    </scroll-view>

    <!-- 底部提交按钮 -->
    <view class="footer-actions">
      <button class="btn-submit" @click="handleSubmit" :disabled="!canSubmit">
        提交异常
      </button>
    </view>
  </view>
</template>

<script setup>
import { ref, reactive, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getPurchaseOrderDetail, submitAbnormal, uploadAbnormalImage } from '@/utils/store-api.js'

const orderId = ref(null)
const orderInfo = ref({})
const form = reactive({
  abnormalType: '',
  description: ''
})
const imageList = ref([])
const uploadedFileIds = ref([])

const abnormalTypes = [
  { value: 'QUALITY_ISSUE', label: '质量问题', icon: '⚠️' },
  { value: 'QUANTITY_SHORTAGE', label: '数量短缺', icon: '📦' },
  { value: 'WRONG_PRODUCT', label: '错发商品', icon: '❌' },
  { value: 'DELAY_DELIVERY', label: '延迟配送', icon: '⏰' },
  { value: 'PRICE_DISPUTE', label: '价格争议', icon: '💰' },
  { value: 'OTHER', label: '其他异常', icon: '📝' }
]

const canSubmit = computed(() => {
  return form.abnormalType && form.description.trim().length > 0
})

const loadOrderInfo = async () => {
  try {
    const res = await getPurchaseOrderDetail(orderId.value)
    orderInfo.value = res.data
  } catch (error) {
    console.error('加载订单信息失败:', error)
    uni.showToast({ title: '加载失败', icon: 'none' })
  }
}

const chooseImage = async () => {
  const remainCount = 9 - imageList.value.length

  uni.chooseImage({
    count: remainCount,
    sizeType: ['compressed'],
    sourceType: ['album', 'camera'],
    success: async (res) => {
      const tempFilePaths = res.tempFilePaths

      // 逐个上传图片
      for (const filePath of tempFilePaths) {
        try {
          uni.showLoading({ title: '上传中...', mask: true })

          const result = await uploadAbnormalImage(filePath)

          // 上传成功，保存本地预览路径和文件ID
          imageList.value.push(filePath)
          uploadedFileIds.value.push(result.id || result.fileId)

          uni.hideLoading()
        } catch (error) {
          uni.hideLoading()
          console.error('上传图片失败:', error)
          uni.showToast({
            title: error.message || '上传失败',
            icon: 'none'
          })
        }
      }
    },
    fail: (err) => {
      if (err.errMsg !== 'chooseImage:fail cancel') {
        console.error('选择图片失败:', err)
        uni.showToast({ title: '选择图片失败', icon: 'none' })
      }
    }
  })
}

const deleteImage = (index) => {
  imageList.value.splice(index, 1)
  uploadedFileIds.value.splice(index, 1)
}

const handleSubmit = () => {
  if (!canSubmit.value) {
    uni.showToast({ title: '请填写完整信息', icon: 'none' })
    return
  }

  uni.showModal({
    title: '确认提交',
    content: '提交后将通知供应商处理，是否继续？',
    success: async (res) => {
      if (res.confirm) {
        await submit()
      }
    }
  })
}

const submit = async () => {
  try {
    uni.showLoading({ title: '提交中...', mask: true })

    // 使用已上传的文件ID列表
    const evidenceImages = uploadedFileIds.value.length > 0
        ? JSON.stringify(uploadedFileIds.value)
        : null

    await submitAbnormal(orderId.value, {
      abnormalType: form.abnormalType,
      description: form.description,
      evidenceImages: evidenceImages
    })

    uni.hideLoading()
    uni.showToast({ title: '提交成功', icon: 'success' })

    setTimeout(() => {
      uni.navigateBack()
    }, 1500)
  } catch (error) {
    uni.hideLoading()
    console.error('提交失败:', error)
    uni.showToast({ title: error.message || '提交失败', icon: 'none' })
  }
}

onLoad((options) => {
  orderId.value = options.orderId
  loadOrderInfo()
})
</script>

<style scoped>
.submit-abnormal {
  min-height: 100vh;
  background-color: #f5f5f5;
}

.form-scroll {
  height: calc(100vh - 140rpx);
  padding: 20rpx;
}

.section {
  margin-bottom: 30rpx;
}

.section-title {
  font-size: 32rpx;
  font-weight: bold;
  color: #1f2937;
  margin-bottom: 20rpx;
  padding-left: 10rpx;
  border-left: 6rpx solid #1a365d;
}

.section-title.required::before {
  content: '*';
  color: #f5576c;
  margin-right: 8rpx;
}

.info-card {
  background: white;
  border-radius: 16rpx;
  padding: 30rpx;
  box-shadow: 0 2rpx 8rpx rgba(0,0,0,0.05);
}

.info-row {
  display: flex;
  margin-bottom: 20rpx;
  font-size: 28rpx;
}

.info-row:last-child {
  margin-bottom: 0;
}

.label {
  color: #999;
  min-width: 160rpx;
}

.value {
  color: #333;
  flex: 1;
}

.amount {
  color: #f5576c;
  font-weight: bold;
}

.type-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 20rpx;
}

.type-item {
  background: white;
  border-radius: 16rpx;
  padding: 30rpx 20rpx;
  text-align: center;
  border: 2rpx solid #e0e0e0;
  transition: all 0.3s;
}

.type-item.active {
  background: linear-gradient(135deg, #1a365d 0%, #2c5282 100%);
  border-color: #1a365d;
  color: white;
}

.type-icon {
  display: block;
  font-size: 48rpx;
  margin-bottom: 10rpx;
}

.type-label {
  display: block;
  font-size: 26rpx;
}

.desc-textarea {
  width: 100%;
  min-height: 300rpx;
  background: white;
  border-radius: 16rpx;
  padding: 30rpx;
  font-size: 28rpx;
  line-height: 1.8;
  box-shadow: 0 2rpx 8rpx rgba(0,0,0,0.05);
}

.char-count {
  text-align: right;
  color: #999;
  font-size: 24rpx;
  margin-top: 10rpx;
}

.upload-area {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 20rpx;
}

.image-item {
  position: relative;
  width: 100%;
  height: 200rpx;
}

.uploaded-img {
  width: 100%;
  height: 100%;
  border-radius: 12rpx;
}

.delete-btn {
  position: absolute;
  top: -10rpx;
  right: -10rpx;
  width: 40rpx;
  height: 40rpx;
  background: #f5576c;
  color: white;
  border-radius: 50%;
  text-align: center;
  line-height: 40rpx;
  font-size: 32rpx;
}

.upload-btn {
  width: 100%;
  height: 200rpx;
  background: white;
  border-radius: 12rpx;
  border: 2rpx dashed #d0d0d0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
}

.plus-icon {
  font-size: 60rpx;
  color: #999;
  margin-bottom: 10rpx;
}

.upload-text {
  font-size: 24rpx;
  color: #999;
}

.upload-tip {
  color: #999;
  font-size: 24rpx;
  margin-top: 10rpx;
}

.footer-actions {
  position: fixed;
  bottom: 0;
  left: 0;
  right: 0;
  padding: 20rpx;
  background: white;
  box-shadow: 0 -2rpx 8rpx rgba(0,0,0,0.05);
}

.btn-submit {
  width: 100%;
  height: 88rpx;
  line-height: 88rpx;
  background: linear-gradient(135deg, #1a365d 0%, #2c5282 100%);
  color: white;
  border: none;
  border-radius: 44rpx;
  font-size: 32rpx;
  font-weight: bold;
}

.btn-submit[disabled] {
  opacity: 0.5;
}
</style>