<template>
  <view class="abnormal-detail">
    <!-- 基本信息 -->
    <view class="section">
      <view class="section-title">基本信息</view>
      <view class="info-card">
        <view class="info-row">
          <text class="label">采购单号：</text>
          <text class="value">{{ detail.orderNo }}</text>
        </view>
        <view class="info-row">
          <text class="label">供应商：</text>
          <text class="value">{{ detail.supplierName }}</text>
        </view>
        <view class="info-row">
          <text class="label">异常类型：</text>
          <text class="value">{{ getDictLabelStr('abnormal_type',detail.abnormalType)  }}</text>
        </view>
        <view class="info-row">
          <text class="label">异常状态：</text>
          <text class="value status" :class="'status-' + detail.abnormalStatus">
            {{ getDictLabelStr('abnormal_status',detail.abnormalStatus) }}
          </text>
        </view>
        <view class="info-row">
          <text class="label">提交时间：</text>
          <text class="value">{{ formatTime(detail.createTime) }}</text>
        </view>
      </view>
    </view>

    <!-- 异常描述 -->
    <view class="section">
      <view class="section-title">异常描述</view>
      <view class="desc-card">{{ detail.description || '无' }}</view>
    </view>

    <!-- 证据图片 -->
    <view v-if="evidenceImages.length > 0" class="section">
      <view class="section-title">证据图片</view>
      <view class="image-grid">
        <image 
          v-for="(img, index) in evidenceImages" 
          :key="index"
          :src="img" 
          mode="aspectFill"
          @click="previewImage(index)"
          class="evidence-img"
        />
      </view>
    </view>

    <!-- 供应商响应 -->
    <view v-if="detail.supplierResponse" class="section">
      <view class="section-title">供应商响应</view>
      <view class="response-card">
        <view class="response-content">{{ detail.supplierResponse }}</view>
        <view class="response-time">响应时间：{{ formatTime(detail.supplierResponseTime) }}</view>
      </view>
    </view>

    <!-- 管理员处理 -->
    <view v-if="detail.adminHandleTime" class="section">
      <view class="section-title">管理员处理</view>
      <view class="handle-card">
        <view class="info-row">
          <text class="label">处理方式：</text>
          <text class="value">{{ getDictLabelStr('handle_method',detail.handleMethod)  }}</text>
        </view>
        <view v-if="detail.refundAmount > 0" class="info-row">
          <text class="label">退款金额：</text>
          <text class="value amount">¥{{ detail.refundAmount.toFixed(2) }}</text>
        </view>
        <view v-if="detail.compensationAmount > 0" class="info-row">
          <text class="label">赔偿金额：</text>
          <text class="value amount">¥{{ detail.compensationAmount.toFixed(2) }}</text>
        </view>
        <view v-if="detail.adminRemark" class="info-row">
          <text class="label">备注：</text>
          <text class="value">{{ detail.adminRemark }}</text>
        </view>
        <view class="info-row">
          <text class="label">处理时间：</text>
          <text class="value">{{ formatTime(detail.adminHandleTime) }}</text>
        </view>
      </view>
    </view>

    <!-- 底部操作按钮 -->
    <view v-if="detail.abnormalStatus === '0'" class="footer-actions">
      <button class="btn-respond" @click="showRespondDialog">立即响应</button>
    </view>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getAbnormalDetail, supplierRespondAbnormal, getFilePreviewUrl } from '@/utils/supplier-api.js'
import { getDictLabel } from '../../../utils/dict'

const abnormalId = ref(null)
const detail = ref({})
const evidenceImages = ref([])

onLoad((options) => {
  abnormalId.value = options.id
  loadDetail()
})

function getDictLabelStr(categoryCode, value){
  return getDictLabel(categoryCode, value, value)
}

async function loadDetail() {
  try {
    const res = await getAbnormalDetail(abnormalId.value)
    detail.value = res.data
    
    // ⭐ 解析证据图片并获取预览地址
    if (detail.value.evidenceImages) {
      try {
        const imageIds = JSON.parse(detail.value.evidenceImages)
        // 批量获取图片预览地址
        evidenceImages.value = await Promise.all(
          imageIds.map(async (id) => {
            try {
              const urlRes = await getFilePreviewUrl(id)
              return urlRes.data
            } catch (err) {
              console.error('获取图片预览地址失败:', err)
              return ''
            }
          })
        ).then(urls => urls.filter(url => url)) // 过滤掉失败的
      } catch (e) {
        // 如果解析失败，尝试直接使用（可能是单个ID）
        try {
          const urlRes = await getFilePreviewUrl(detail.value.evidenceImages)
          evidenceImages.value = [urlRes.data]
        } catch (err) {
          evidenceImages.value = []
        }
      }
    }
  } catch (error) {
    console.error('加载异常详情失败:', error)
    uni.showToast({ title: '加载失败', icon: 'none' })
  }
}

function showRespondDialog() {
  uni.showModal({
    title: '响应异常',
    editable: true,
    placeholderText: '请输入您的处理方案...',
    success: async (res) => {
      if (res.confirm && res.content) {
        await submitResponse(res.content)
      }
    }
  })
}

async function submitResponse(response) {
  try {
    uni.showLoading({ title: '提交中...' })
    await supplierRespondAbnormal(abnormalId.value, { response })
    uni.hideLoading()
    uni.showToast({ title: '响应成功', icon: 'success' })
    
    setTimeout(() => {
      loadDetail()
    }, 1500)
  } catch (error) {
    uni.hideLoading()
    console.error('响应失败:', error)
    uni.showToast({ title: error.message || '响应失败', icon: 'none' })
  }
}

function previewImage(index) {
  uni.previewImage({
    urls: evidenceImages.value,
    current: index
  })
}

function formatTime(time) {
  if (!time) return ''
  return time.replace('T', ' ').substring(0, 16)
}
</script>

<style scoped>
.abnormal-detail {
  min-height: 100vh;
  background-color: #f9fafb;
  padding-bottom: 140rpx;
}

.section {
  margin: 24rpx;
}

.section-title {
  font-size: 32rpx;
  font-weight: bold;
  color: #1f2937;
  margin-bottom: 20rpx;
  padding-left: 10rpx;
  border-left: 6rpx solid #1a365d;
}

.info-card, .desc-card, .response-card, .handle-card {
  background: white;
  border-radius: 24rpx;
  padding: 32rpx;
  box-shadow: 0 2rpx 8rpx rgba(0,0,0,0.04);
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
  color: #6b7280;
  min-width: 160rpx;
}

.value {
  color: #1f2937;
  flex: 1;
}

.value.status {
  padding: 4rpx 16rpx;
  border-radius: 8rpx;
  font-size: 24rpx;
}

.status-0 {
  background: #fff3e0;
  color: #ff9800;
}

.status-1 {
  background: #dbeafe;
  color: #1a365d;
}

.status-2 {
  background: #d1fae5;
  color: #065f46;
}

.amount {
  color: #f5576c;
  font-weight: bold;
}

.desc-card {
  line-height: 1.8;
  color: #6b7280;
  font-size: 28rpx;
}

.image-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 20rpx;
}

.evidence-img {
  width: 100%;
  height: 200rpx;
  border-radius: 12rpx;
  background: #f3f4f6;
}

.response-card {
  background: #eff6ff;
}

.response-content {
  color: #1f2937;
  font-size: 28rpx;
  line-height: 1.8;
  margin-bottom: 20rpx;
}

.response-time {
  color: #6b7280;
  font-size: 24rpx;
  text-align: right;
}

.handle-card {
  background: #ecfdf5;
}

.footer-actions {
  position: fixed;
  bottom: 0;
  left: 0;
  right: 0;
  padding: 20rpx 24rpx;
  background: white;
  box-shadow: 0 -2rpx 8rpx rgba(0,0,0,0.08);
}

.btn-respond {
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
</style>
