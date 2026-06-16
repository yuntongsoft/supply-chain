<template>
  <view class="quote-detail-page">
    <scroll-view class="content-area" scroll-y>
      <!-- 询价单信息卡片 -->
      <view class="info-card">
        <view class="info-header">
          <view class="inquiry-icon">🔨</view>
          <view class="inquiry-info">
            <text class="inquiry-title">{{ inquiryData.title }}</text>
            <text class="inquiry-no">单号: {{ inquiryData.orderNo }}</text>
          </view>
        </view>
        <view class="info-meta">
          <view class="meta-item">
            <text class="meta-label">截止日期</text>
            <text class="meta-value deadline">{{ inquiryData.deadline }}</text>
          </view>
          <view class="meta-item">
            <text class="meta-label">剩余时间</text>
            <text class="meta-value countdown">{{ inquiryData.countdown }}</text>
          </view>
        </view>
      </view>

      <!-- 报价信息（报价单级别） -->
      <view class="info-card">
        <view class="info-header">
          <view class="inquiry-icon">📋</view>
          <view class="inquiry-info">
            <text class="inquiry-title">报价信息</text>
          </view>
        </view>
        
        <!-- 供货周期 -->
        <view class="form-group">
          <text class="form-label">供货周期</text>
          <picker mode="selector"
                  :range="supplyOptions"
                  range-key="label"
                  @change="onSupplyChange">
            <view class="picker-display" :class="{ 'placeholder': !supplyCycle }">
              <text>{{ supplyCycleLabel || '请选择供货周期' }}</text>
              <text class="picker-arrow">▼</text>
            </view>
          </picker>
        </view>

        <!-- 配送方式 -->
        <view class="form-group">
          <text class="form-label">配送方式</text>
          <picker mode="selector"
                  :range="deliveryOptions"
                  range-key="label"
                  @change="onDeliveryChange">
            <view class="picker-display" :class="{ 'placeholder': !deliveryMode }">
              <text>{{ deliveryModeLabel || '请选择配送方式' }}</text>
              <text class="picker-arrow">▼</text>
            </view>
          </picker>
        </view>
      </view>

      <!-- 商品列表 -->
      <view v-for="(product, index) in productList" :key="product.id"
            class="product-card">
        <view class="product-header">
          <view class="package-icon-wrapper">
            <text class="package-icon">📦</text>
          </view>
          <text class="product-title">商品{{ index + 1 }}: {{ product.name }}</text>
        </view>

        <view class="form-content">
          <!-- 价格和数量 -->
          <view class="form-row-inline">
            <view class="form-group">
              <text class="form-label">报价单价 (元/{{ getDictLabelStr('product_unit', product.unit) }})</text>
              <input class="form-input price-input"
                     v-model="product.unitPrice"
                     placeholder="请输入单价"
                     type="digit" />
            </view>
            <view class="form-group">
              <text class="form-label">需求量 ({{ getDictLabelStr('product_unit', product.unit) }})</text>
              <input class="form-input readonly-input"
                     :value="product.quantity"
                     disabled />
            </view>
          </view>

          <!-- 最大供货量 -->
          <view class="form-group">
            <text class="form-label">最大供货量 ({{ getDictLabelStr('product_unit', product.unit)}})</text>
            <input class="form-input"
                   v-model="product.maxSupplyQuantity"
                   placeholder="请输入最大供货量，不填则默认为需求量"
                   type="digit" />
          </view>

          <!-- 质保方案 -->
          <view class="form-group">
            <text class="form-label">质保方案</text>
            <picker mode="selector"
                    :range="warrantyOptions"
                    range-key="label"
                    @change="onWarrantyChange($event, index)">
              <view class="picker-display" :class="{ 'placeholder': !product.warranty }">
                <text>{{ product.warrantyLabel || '请选择质保方案' }}</text>
                <text class="picker-arrow">▼</text>
              </view>
            </picker>
          </view>

          <!-- 商品素材上传 -->
          <view class="form-group">
            <text class="form-label">商品素材 (图片/视频)</text>
            <view class="upload-section">
              <view class="upload-btn" @click="uploadMaterial(index)">
                <text class="upload-icon">📷</text>
                <text class="upload-text">上传实拍</text>
              </view>
              <view v-for="(img, imgIndex) in product.images"
                    :key="imgIndex"
                    class="image-preview">
                <image :src="img" mode="aspectFill" class="preview-img" />
                <view class="delete-overlay" @click.stop="deleteImage(index, imgIndex)">
                  <text class="delete-icon">🗑️</text>
                </view>
              </view>
            </view>
          </view>
        </view>
      </view>

      <!-- 其它说明 -->
      <view class="remark-card">
        <text class="remark-title">其它说明</text>
        <textarea class="form-textarea"
                  v-model="remark"
                  placeholder="请填写质保方案、售后服务说明等..."
                  maxlength="500" />
        <text class="char-count">{{ remark.length }}/500</text>
      </view>

      <!-- 底部占位 -->
      <view class="bottom-spacer"></view>
    </scroll-view>

    <!-- 底部操作按钮 -->
    <view class="bottom-actions">
      <button class="btn-submit" @click="submitQuoteData">提交报价</button>
    </view>
  </view>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { getSupplierInquiryDetail, submitQuote, uploadQuoteMaterial } from '../../../utils/supplier-api'
import {getDictLabel} from "../../../utils/dict";

const inquiryId = ref('')
const remark = ref('')
const supplyCycle = ref('')
const supplyCycleLabel = ref('')
const deliveryMode = ref('')
const deliveryModeLabel = ref('')

const supplyOptions = ref([
  { label: 'T+1 (次日达)', value: 'T+1' },
  { label: 'T+2 (隔日达)', value: 'T+2' },
  { label: 'T+3 (3天内)', value: 'T+3' },
  { label: 'T+7 (一周内)', value: 'T+7' },
  { label: 'T+15 (半月内)', value: 'T+15' }
])

const deliveryOptions = ref([
  { label: '快递配送', value: 'EXPRESS' },
  { label: '物流配送', value: 'LOGISTICS' },
  { label: '自提', value: 'SELF_PICKUP' },
  { label: '送货上门', value: 'DOOR_TO_DOOR' }
])

const warrantyOptions = ref([
  { label: '无质保', value: 'NONE' },
  { label: '7天质保', value: 'DAYS_7' },
  { label: '15天质保', value: 'DAYS_15' },
  { label: '30天质保', value: 'DAYS_30' },
  { label: '90天质保', value: 'DAYS_90' },
  { label: '180天质保', value: 'DAYS_180' },
  { label: '一年质保', value: 'YEAR_1' }
])

const inquiryData = ref({
  title: '',
  orderNo: '',
  deadline: '',
  countdown: ''
})
const productList = ref([])
function getDictLabelStr(categoryCode, value){
  return getDictLabel(categoryCode, value, value)
}
async function loadData() {
  try {
    const pages = getCurrentPages()
    const currentPage = pages[pages.length - 1]
	 const options = currentPage.$page?.options || currentPage.options
    if (options && options.id) {
      inquiryId.value = options.id
      
      const res = await getSupplierInquiryDetail(inquiryId.value)
      if (res.code === 200) {
        const data = res.data
        inquiryData.value.title = data.title
        inquiryData.value.orderNo = data.orderNo
        inquiryData.value.deadline = data.deadlineText
        inquiryData.value.countdown = data.countdown
        
        // 初始化商品列表
        if (data.items && data.items.length > 0) {
          productList.value = data.items.map(item => ({
            id: item.id,
            inquiryItemId: item.id,
            productId: item.productId,
            name: item.productName,
            productCode: item.productCode,
            specification: item.specification,
            quantity: item.quantity,
            unit: item.unit,
            unitPrice: '',
            maxSupplyQuantity: '',
            warranty: '',
            warrantyLabel: '',
            images: [],
            materialIds: [],   // 图片素材ID列表
            videoIds: []       // 视频素材ID列表
          }))
        }
        
        if (data.supplyRequirement) {
          remark.value = data.supplyRequirement
        }
      }
    }
  } catch (e) {
    console.error('加载询价详情失败', e)
  }
}

function onSupplyChange(e) {
  const selected = supplyOptions.value[e.detail.value]
  supplyCycle.value = selected.value
  supplyCycleLabel.value = selected.label
}

function onDeliveryChange(e) {
  const selected = deliveryOptions.value[e.detail.value]
  deliveryMode.value = selected.value
  deliveryModeLabel.value = selected.label
}

function onWarrantyChange(e, index) {
  const selected = warrantyOptions.value[e.detail.value]
  productList.value[index].warranty = selected.value
  productList.value[index].warrantyLabel = selected.label
}

function uploadMaterial(index) {
  // 判断已上传数量（图片最多3张）
  const uploadedImageCount = productList.value[index].images.length
  if (uploadedImageCount >= 3) {
    uni.showToast({ title: '最多上传3张图片', icon: 'none' })
    return
  }

  // 选择图片或视频
  uni.chooseMedia({
    count: 3 - uploadedImageCount,
    mediaType: ['image', 'video'],
    sourceType: ['album', 'camera'],
    maxDuration: 30,
    camera: 'back',
    success: async (res) => {
      const tempFiles = res.tempFiles

      for (const file of tempFiles) {
        // 检查图片数量限制
        if (productList.value[index].images.length >= 3) {
          break
        }

        // 显示上传中提示
        uni.showLoading({ title: '上传中...', mask: true })

        try {
          // 调用后端接口上传素材
          const uploadResult = await uploadQuoteMaterial(file.tempFilePath)

          // 上传成功后，获取返回的文件ID
          const fileId = uploadResult.fileId || uploadResult.id
          const fileUrl = uploadResult.url || uploadResult

          // 根据文件类型区分处理
          if (file.fileType === 'video') {
            // 视频素材
            productList.value[index].videoIds.push(fileId)
            productList.value[index].images.push(fileUrl) // 视频封面用URL显示
          } else {
            // 图片素材
            productList.value[index].materialIds.push(fileId)
            productList.value[index].images.push(fileUrl)
          }

          uni.hideLoading()
          uni.showToast({ title: '上传成功', icon: 'success' })
        } catch (err) {
          uni.hideLoading()
          console.error('上传失败', err)
          uni.showToast({ title: err.message || '上传失败', icon: 'none' })
        }
      }
    },
    fail: (err) => {
      console.error('选择文件失败', err)
      if (err.errMsg !== 'chooseMedia:fail cancel') {
        uni.showToast({ title: '选择文件失败', icon: 'none' })
      }
    }
  })
}

function deleteImage(productIndex, imgIndex) {
  uni.showModal({
    title: '提示',
    content: '确定删除这张图片/视频吗？',
    success: (res) => {
      if (res.confirm) {
        const product = productList.value[productIndex]
        // 移除图片/视频URL
        product.images.splice(imgIndex, 1)

        // 根据索引位置判断是图片还是视频素材
        // 假设 materialIds 在前，videoIds 在后
        const imageCount = product.materialIds.length
        const videoCount = product.videoIds.length
        const totalCount = imageCount + videoCount

        if (imgIndex < imageCount) {
          // 删除的是图片
          product.materialIds.splice(imgIndex, 1)
        } else if (imgIndex < totalCount) {
          // 删除的是视频
          product.videoIds.splice(imgIndex - imageCount, 1)
        }
      }
    }
  })
}

function validateForm() {
  // 验证报价单级别字段
  if (!supplyCycle.value) {
    uni.showToast({
      title: '请选择供货周期',
      icon: 'none'
    })
    return false
  }
  
  for (let i = 0; i < productList.value.length; i++) {
    const product = productList.value[i]
    if (!product.unitPrice || parseFloat(product.unitPrice) <= 0) {
      uni.showToast({
        title: `请输入商品${i + 1}的报价单价`,
        icon: 'none'
      })
      return false
    }
  }
  return true
}

async function submitQuoteData() {
  if (!validateForm()) {
    return
  }

  uni.showModal({
    title: '确认提交',
    content: '报价提交后将无法修改，是否继续？',
    confirmColor: '#1a365d',
    success: async (res) => {
      if (res.confirm) {
        try {
          uni.showLoading({ title: '提交中...' })
          
          // 构建请求数据
          const quoteData = {
            inquiryId: parseInt(inquiryId.value),
            supplyCycle: supplyCycle.value,
            deliveryMode: deliveryMode.value,
            afterSaleDesc: remark.value,
            items: productList.value.map(item => ({
              inquiryItemId: item.inquiryItemId,
              productId: item.productId,
              productName: item.name,
              productCode: item.productCode,
              specification: item.specification,
              unit: item.unit,
              unitPrice: parseFloat(item.unitPrice),
              quantity: parseFloat(item.quantity),
              maxSupplyQuantity: parseFloat(item.maxSupplyQuantity) || parseFloat(item.quantity),
              warranty: item.warranty,
              // 图片素材ID列表
              productImage: item.materialIds || [],
              // 视频素材ID列表
              productVideo: item.videoIds || []
            }))
          }
          
          // 调用提交报价API
          const res = await submitQuote(quoteData)
          
          uni.hideLoading()
          
          if (res.code === 200) {
            uni.showToast({
              title: '报价提交成功',
              icon: 'success',
              duration: 2000
            })
            setTimeout(() => {
              uni.navigateBack()
            }, 2000)
          } else {
            uni.showToast({
              title: res.msg || '提交失败',
              icon: 'none'
            })
          }
        } catch (e) {
          uni.hideLoading()
          console.error('提交报价失败', e)
          uni.showToast({
            title: '提交失败',
            icon: 'none'
          })
        }
      }
    }
  })
}

onMounted(() => {
  loadData()
})
</script>

<style scoped>
.quote-detail-page {
  min-height: 100vh;
  background: linear-gradient(180deg, #f0f4ff 0%, #f9fafb 100%);
  padding-bottom: 120rpx;
  box-sizing: border-box;
  width: 100%;
}

.page-header {
  background: linear-gradient(135deg, #1a365d 0%, #2c5282 50%, #1e40af 100%);
  padding: 24rpx;
  display: flex;
  align-items: center;
  gap: 24rpx;
  position: relative;
  overflow: hidden;
  box-sizing: border-box;
  width: 100%;
}

.page-header::before {
  content: '';
  position: absolute;
  top: -100rpx;
  right: -100rpx;
  width: 300rpx;
  height: 300rpx;
  background: radial-gradient(circle, rgba(255,255,255,0.1) 0%, transparent 70%);
  border-radius: 50%;
}

.content-area {
  height: calc(100vh - 50rpx - var(--status-bar-height));
  padding: 24rpx;
  box-sizing: border-box;
  width: 100%;
}

.info-card {
  background-color: #ffffff;
  border-radius: 32rpx;
  padding: 32rpx;
  margin-bottom: 24rpx;
  box-shadow: 0 8rpx 24rpx rgba(0, 0, 0, 0.08), 0 4rpx 12rpx rgba(0, 0, 0, 0.04);
  border: 2rpx solid transparent;
  position: relative;
  overflow: hidden;
  box-sizing: border-box;
}

.info-card::before {
  content: '';
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  height: 6rpx;
  background: linear-gradient(90deg, #3b82f6 0%, #1a365d 50%, #3b82f6 100%);
}

.info-header {
  display: flex;
  align-items: center;
  gap: 20rpx;
  margin-bottom: 24rpx;
}

.inquiry-icon {
  width: 96rpx;
  height: 96rpx;
  background: linear-gradient(135deg, #dbeafe 0%, #bfdbfe 100%);
  border-radius: 48rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 48rpx;
  flex-shrink: 0;
  box-shadow: 0 4rpx 12rpx rgba(59, 130, 246, 0.2);
}

.inquiry-info {
  flex: 1;
  min-width: 0;
}

.inquiry-title {
  display: block;
  font-size: 32rpx;
  font-weight: bold;
  color: #1f2937;
  margin-bottom: 8rpx;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  line-height: 1.4;
}

.inquiry-no {
  display: block;
  font-size: 22rpx;
  color: #9ca3af;
  font-family: 'Courier New', monospace;
  background: #f3f4f6;
  padding: 4rpx 12rpx;
  border-radius: 8rpx;
  display: inline-block;
}

.info-meta {
  display: flex;
  gap: 24rpx;
  padding-top: 24rpx;
  border-top: 2rpx solid #f3f4f6;
}

.meta-item {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 8rpx;
  background: linear-gradient(135deg, #f9fafb 0%, #f3f4f6 100%);
  padding: 20rpx;
  border-radius: 20rpx;
}

.meta-label {
  font-size: 22rpx;
  color: #9ca3af;
  display: flex;
  align-items: center;
  gap: 8rpx;
}

.meta-label::before {
  content: '•';
  color: #3b82f6;
  font-size: 32rpx;
  line-height: 1;
}

.meta-value {
  font-size: 26rpx;
  font-weight: 600;
}

.deadline {
  color: #6b7280;
}

.countdown {
  color: #f97316;
  font-weight: bold;
}

.product-card {
  background-color: #ffffff;
  border-radius: 32rpx;
  padding: 32rpx;
  margin-bottom: 24rpx;
  box-shadow: 0 8rpx 24rpx rgba(0, 0, 0, 0.08), 0 4rpx 12rpx rgba(0, 0, 0, 0.04);
  border: 2rpx solid transparent;
  position: relative;
  box-sizing: border-box;
}

.product-card::after {
  content: '';
  position: absolute;
  top: 24rpx;
  right: 24rpx;
  width: 60rpx;
  height: 60rpx;
  background: radial-gradient(circle, rgba(59, 130, 246, 0.1) 0%, transparent 70%);
  border-radius: 50%;
}

.product-header {
  display: flex;
  align-items: center;
  gap: 16rpx;
  margin-bottom: 28rpx;
  padding-bottom: 24rpx;
  border-bottom: 2rpx solid #f3f4f6;
}

.package-icon-wrapper {
  width: 72rpx;
  height: 72rpx;
  background: linear-gradient(135deg, #dbeafe 0%, #bfdbfe 100%);
  border-radius: 18rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  box-shadow: 0 4rpx 12rpx rgba(59, 130, 246, 0.15);
}

.package-icon {
  font-size: 40rpx;
}

.product-title {
  font-size: 32rpx;
  font-weight: bold;
  color: #1f2937;
  flex: 1;
}

.form-content {
  display: flex;
  flex-direction: column;
  gap: 28rpx;
}

.form-row-inline {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20rpx;
}

.form-group {
  display: flex;
  flex-direction: column;
  gap: 12rpx;
}

.form-label {
  font-size: 24rpx;
  color: #374151;
  font-weight: 500;
  display: flex;
  align-items: center;
  gap: 8rpx;
}

.form-label::before {
  content: '';
  width: 6rpx;
  height: 24rpx;
  background: linear-gradient(180deg, #3b82f6 0%, #1a365d 100%);
  border-radius: 3rpx;
}

.form-input {
  width: 100%;
  height: 88rpx;
  border-radius: 20rpx;
  padding: 0 24rpx;
  font-size: 30rpx;
  font-weight: 600;
  background-color: #f9fafb;
  border: 2rpx solid #e5e7eb;
  box-sizing: border-box;
  transition: all 0.3s ease;
}

.form-input:focus {
  border-color: #3b82f6;
  background-color: #ffffff;
  box-shadow: 0 0 0 4rpx rgba(59, 130, 246, 0.1);
}

.price-input {
  color: #3b82f6;
  background: linear-gradient(135deg, #eff6ff 0%, #dbeafe 100%);
  border-color: #bfdbfe;
}

.readonly-input {
  color: #9ca3af;
  background-color: #f3f4f6;
}

.picker-display {
  height: 88rpx;
  background-color: #f9fafb;
  border-radius: 20rpx;
  padding: 0 24rpx;
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 28rpx;
  color: #374151;
  border: 2rpx solid #e5e7eb;
  box-sizing: border-box;
  transition: all 0.3s ease;
}

.picker-display:active {
  border-color: #3b82f6;
  background-color: #ffffff;
}

.picker-display.placeholder {
  color: #9ca3af;
}

.picker-arrow {
  font-size: 20rpx;
  color: #9ca3af;
}

.upload-section {
  display: flex;
  gap: 16rpx;
  flex-wrap: wrap;
}

.upload-btn {
  width: 180rpx;
  height: 180rpx;
  border-radius: 20rpx;
  background: linear-gradient(135deg, #f9fafb 0%, #f3f4f6 100%);
  border: 3rpx dashed #d1d5db;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12rpx;
  transition: all 0.3s ease;
}

.upload-btn:active {
  border-color: #3b82f6;
  background: linear-gradient(135deg, #eff6ff 0%, #dbeafe 100%);
  transform: scale(0.95);
}

.upload-icon {
  font-size: 56rpx;
}

.upload-text {
  font-size: 24rpx;
  color: #6b7280;
}

.image-preview {
  width: 180rpx;
  height: 180rpx;
  border-radius: 20rpx;
  position: relative;
  overflow: hidden;
  box-shadow: 0 4rpx 12rpx rgba(0, 0, 0, 0.1);
}

.preview-img {
  width: 100%;
  height: 100%;
}

.delete-overlay {
  position: absolute;
  inset: 0;
  background: linear-gradient(135deg, rgba(0, 0, 0, 0.5) 0%, rgba(0, 0, 0, 0.7) 100%);
  display: flex;
  align-items: center;
  justify-content: center;
  opacity: 0;
  transition: opacity 0.3s ease;
}

.image-preview:active .delete-overlay {
  opacity: 1;
}

.delete-icon {
  font-size: 48rpx;
  color: #ffffff;
}

.remark-card {
  background-color: #ffffff;
  border-radius: 32rpx;
  padding: 32rpx;
  margin-bottom: 24rpx;
  box-shadow: 0 8rpx 24rpx rgba(0, 0, 0, 0.08), 0 4rpx 12rpx rgba(0, 0, 0, 0.04);
  border: 2rpx solid transparent;
  box-sizing: border-box;
}

.remark-title {
  font-size: 32rpx;
  font-weight: bold;
  color: #1f2937;
  display: block;
  margin-bottom: 24rpx;
  display: flex;
  align-items: center;
  gap: 12rpx;
}

.remark-title::before {
  content: '💬';
  font-size: 40rpx;
}

.form-textarea {
  width: 100%;
  min-height: 240rpx;
  background-color: #f9fafb;
  border-radius: 20rpx;
  padding: 24rpx;
  font-size: 28rpx;
  line-height: 1.8;
  border: 2rpx solid #e5e7eb;
  box-sizing: border-box;
  transition: all 0.3s ease;
}

.form-textarea:focus {
  border-color: #3b82f6;
  background-color: #ffffff;
  box-shadow: 0 0 0 4rpx rgba(59, 130, 246, 0.1);
}

.char-count {
  display: block;
  text-align: right;
  font-size: 22rpx;
  color: #9ca3af;
  margin-top: 12rpx;
}

.bottom-spacer {
  height: 40rpx;
}

.bottom-actions {
  position: fixed;
  bottom: 0;
  left: 0;
  right: 0;
  background: linear-gradient(180deg, rgba(255,255,255,0.95) 0%, #ffffff 100%);
  border-top: 2rpx solid #f3f4f6;
  padding: 20rpx 24rpx;
  padding-bottom: calc(constant(safe-area-inset-bottom) + 20rpx);
  padding-bottom: calc(env(safe-area-inset-bottom) + 20rpx);
  box-shadow: 0 -8rpx 24rpx rgba(0, 0, 0, 0.08);
  backdrop-filter: blur(10rpx);
  box-sizing: border-box;
  z-index: 100;
  display: flex;
  gap: 16rpx;
}

.btn-draft,
.btn-submit {
  flex: 1;
  height: 88rpx;
  line-height: 88rpx;
  text-align: center;
  border-radius: 44rpx;
  font-size: 30rpx;
  font-weight: 600;
  border: none;
  padding: 0;
  margin: 0;
  transition: all 0.3s ease;
}

.btn-draft {
  background: linear-gradient(135deg, #f3f4f6 0%, #e5e7eb 100%);
  color: #6b7280;
  box-shadow: 0 4rpx 12rpx rgba(0, 0, 0, 0.08);
}

.btn-draft:active {
  transform: scale(0.95);
}

.btn-submit {
  background: linear-gradient(135deg, #3b82f6 0%, #1a365d 100%);
  color: #ffffff;
  box-shadow: 0 8rpx 24rpx rgba(59, 130, 246, 0.3);
}

.btn-submit:active {
  transform: scale(0.95);
  box-shadow: 0 4rpx 16rpx rgba(59, 130, 246, 0.4);
}
</style>
