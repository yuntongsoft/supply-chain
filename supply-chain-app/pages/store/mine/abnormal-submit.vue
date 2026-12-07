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
            <text class="value amount">¥{{ Number(orderInfo.totalAmount || 0).toFixed(2) }}</text>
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
              @tap="form.abnormalType = type.value"
          >
            <view class="type-icon-wrap">
              <image class="type-icon-img" :src="type.icon" mode="aspectFit" />
            </view>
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
        <view class="char-count">{{ (form.description || '').length }}/500</view>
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
            <view class="delete-btn" @tap="deleteImage(index)">×</view>
          </view>

          <view v-if="imageList.length < 9" class="upload-btn" @tap="chooseImage">
            <text class="plus-icon">+</text>
            <text class="upload-text">上传图片</text>
          </view>
        </view>
        <view class="upload-tip">最多上传9张图片，支持jpg/png格式</view>
      </view>
    </scroll-view>

    <!-- 底部提交按钮 -->
    <view class="footer-actions">
      <button class="btn-submit" @tap="handleSubmit" :disabled="!canSubmit">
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
  { value: 'QUALITY_ISSUE', label: '质量问题', icon: '/static/icon/caigouyichang.png' },
  { value: 'QUANTITY_SHORTAGE', label: '数量短缺', icon: '/static/icon/quantity.png' },
  { value: 'WRONG_PRODUCT', label: '错发商品', icon: '/static/icon/goods.png' },
  { value: 'DELAY_DELIVERY', label: '延迟配送', icon: '/static/icon/countdown.png' },
  { value: 'PRICE_DISPUTE', label: '价格争议', icon: '/static/icon/yibaojia.png' },
  { value: 'OTHER', label: '其他异常', icon: '/static/icon/yichangguanli.png' }
]

const canSubmit = computed(() => {
  return form.abnormalType && form.description.trim().length > 0
})

const loadOrderInfo = async () => {
  try {
    const res = await getPurchaseOrderDetail(orderId.value)
    orderInfo.value = res.data || {}
  } catch (error) {
    console.error('加载订单信息失败:', error)
    // 业务错误已由 request.js 统一 toast，这里只兜网络异常
    if (!error || !error.code) uni.showToast({ title: '加载失败', icon: 'none' })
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
  // 无订单号时禁止提交到 undefined 订单
  if (!orderId.value) {
    uni.showToast({ title: '缺少采购单信息，请从采购单详情发起', icon: 'none' })
    return
  }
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
    // request 层已弹后端 msg，这里只兜本地异常
    if (!error || !error.code) uni.showToast({ title: error.message || '提交失败', icon: 'none' })
  }
}

onLoad((options) => {
  // 首页入口未携带 orderId，直接请求 /purchase-order/undefined 必然失败
  if (!options || !options.orderId) {
    orderId.value = null
    orderInfo.value = {}
    uni.showToast({ title: '请从采购单详情发起异常上报', icon: 'none' })
    return
  }
  orderId.value = options.orderId
  // 收货页会把现场录的少收/破损拼成草稿带过来，门店仍可修改后再提交
  // 跳转参数是 encodeURIComponent 过的，解码后再截断，否则文本框里是一串 %E5%95 且可能截在半截转义上
  if (options.draft) {
    form.description = decodeURIComponent(String(options.draft)).slice(0, 500)
  }
  loadOrderInfo()
})
</script>

<style scoped>
.submit-abnormal {
  min-height: 100vh;
  background-color: #f5f6f8;
}

.form-scroll {
  height: calc(100vh - 140rpx);
  padding: 12rpx 24rpx 24rpx;
  box-sizing: border-box;
}

.section {
  margin-bottom: 32rpx;
}

.section-title {
  position: relative;
  font-size: 28rpx;
  font-weight: 600;
  color: #1f2937;
  margin-bottom: 16rpx;
  padding-left: 22rpx;
}

.section-title::after {
  content: '';
  position: absolute;
  left: 0;
  top: 50%;
  transform: translateY(-50%);
  width: 6rpx;
  height: 26rpx;
  border-radius: 999rpx;
  background: linear-gradient(180deg, #4f6ef7, #3b5bdb);
}

.section-title.required::before {
  content: '*';
  color: #e5484d;
  margin-right: 6rpx;
}

.info-card {
  background: #ffffff;
  border-radius: 24rpx;
  padding: 28rpx;
  box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.05);
}

.info-row {
  display: flex;
  margin-bottom: 18rpx;
  font-size: 25rpx;
}

.info-row:last-child {
  margin-bottom: 0;
}

.label {
  color: #8a94a6;
  min-width: 150rpx;
}

.value {
  color: #1f2937;
  flex: 1;
}

.amount {
  color: #e5484d;
  font-weight: 600;
}

.type-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16rpx;
}

.type-item {
  background: #ffffff;
  border-radius: 20rpx;
  padding: 24rpx 16rpx;
  text-align: center;
  border: 2rpx solid transparent;
  box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.05);
  transition: all 0.2s;
}

.type-item.active {
  background: #e8edff;
  border-color: #3b5bdb;
  box-shadow: 0 6rpx 18rpx rgba(59, 91, 219, 0.16);
}

.type-icon-wrap {
  width: 68rpx;
  height: 68rpx;
  border-radius: 18rpx;
  background: #f4f6fb;
  display: flex;
  align-items: center;
  justify-content: center;
  margin: 0 auto 12rpx;
}

.type-item.active .type-icon-wrap {
  background: #ffffff;
}

.type-icon-img {
  width: 36rpx;
  height: 36rpx;
}

.type-label {
  display: block;
  font-size: 24rpx;
  color: #4b5563;
}

.type-item.active .type-label {
  color: #3b5bdb;
  font-weight: 600;
}

.desc-textarea {
  width: 100%;
  min-height: 300rpx;
  background: #ffffff;
  border-radius: 24rpx;
  padding: 28rpx;
  font-size: 27rpx;
  line-height: 1.7;
  color: #1f2937;
  box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.05);
  box-sizing: border-box;
}

.char-count {
  text-align: right;
  color: #9aa3b2;
  font-size: 22rpx;
  margin-top: 10rpx;
}

.upload-area {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16rpx;
}

.image-item {
  position: relative;
  width: 100%;
  height: 200rpx;
}

.uploaded-img {
  width: 100%;
  height: 100%;
  border-radius: 18rpx;
}

.delete-btn {
  position: absolute;
  top: -10rpx;
  right: -10rpx;
  width: 40rpx;
  height: 40rpx;
  background: #e5484d;
  color: #ffffff;
  border-radius: 50%;
  text-align: center;
  line-height: 40rpx;
  font-size: 32rpx;
}

.upload-btn {
  width: 100%;
  height: 200rpx;
  background: #f7f9fc;
  border-radius: 18rpx;
  border: 2rpx dashed #d5dbe6;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  box-sizing: border-box;
}

.plus-icon {
  font-size: 56rpx;
  color: #b6bfce;
  margin-bottom: 8rpx;
  line-height: 1;
}

.upload-text {
  font-size: 22rpx;
  color: #9aa3b2;
}

.upload-tip {
  color: #9aa3b2;
  font-size: 22rpx;
  margin-top: 12rpx;
}

.footer-actions {
  position: fixed;
  bottom: 0;
  left: 0;
  right: 0;
  padding: 20rpx 24rpx;
  background: #ffffff;
  box-shadow: 0 -4rpx 16rpx rgba(17, 24, 39, 0.04);
}

.btn-submit {
  width: 100%;
  height: 88rpx;
  line-height: 88rpx;
  background: linear-gradient(135deg, #4f6ef7, #3b5bdb);
  color: #ffffff;
  border: none;
  border-radius: 999rpx;
  font-size: 30rpx;
  font-weight: 600;
  box-shadow: 0 8rpx 20rpx rgba(59, 91, 219, 0.28);
}

.btn-submit[disabled] {
  opacity: 0.5;
  box-shadow: none;
}
</style>