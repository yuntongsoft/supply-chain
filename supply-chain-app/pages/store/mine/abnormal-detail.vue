<template>
  <view class="abnormal-detail">
    <scroll-view scroll-y class="detail-scroll">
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
            <text class="value">{{ getDictLabelStr('abnormal_type', detail.abnormalType) }}</text>
          </view>
          <view class="info-row">
            <text class="label">异常状态：</text>
            <text class="value status" :class="'status-' + detail.abnormalStatus">
              {{ getDictLabelStr('abnormal_status', detail.abnormalStatus) }}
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
        <view class="section-title">管理员处理结果</view>
        <view class="handle-card">
          <view class="info-row">
            <text class="label">处理方式：</text>
            <text class="value">{{ getDictLabelStr('handle_method', detail.handleMethod) }}</text>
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
    </scroll-view>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getAbnormalDetail, getFilePreviewUrl } from '@/utils/store-api.js'
import { getDictLabel } from '../../../utils/dict'

const abnormalId = ref(null)
const detail = ref({})
const evidenceImages = ref([])

const getDictLabelStr = (categoryCode, value) => {
  return getDictLabel(categoryCode, value, value)
}

const formatTime = (time) => {
  if (!time) return ''
  return time.replace('T', ' ').substring(0, 16)
}

const previewImage = (index) => {
  uni.previewImage({
    urls: evidenceImages.value,
    current: index
  })
}

const loadDetail = async () => {
  try {
    const res = await getAbnormalDetail(abnormalId.value)
    detail.value = res.data

    // 解析证据图片并获取预览地址
    if (detail.value.evidenceImages) {
      try {
        const imageIds = JSON.parse(detail.value.evidenceImages)
        // 批量获取图片预览地址
        const urls = await Promise.all(
            imageIds.map(async (id) => {
              try {
                const urlRes = await getFilePreviewUrl(id)
                return urlRes.data
              } catch (err) {
                console.error('获取图片预览地址失败:', err)
                return ''
              }
            })
        )
        evidenceImages.value = urls.filter(url => url) // 过滤掉失败的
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

onLoad((options) => {
  abnormalId.value = options.id
  loadDetail()
})
</script>

<style scoped>
.abnormal-detail {
  min-height: 100vh;
  background-color: #f5f5f5;
}

.detail-scroll {
  height: 100vh;
  padding: 20rpx;
}

.section {
  margin-bottom: 20rpx;
}

.section-title {
  font-size: 32rpx;
  font-weight: bold;
  color: #333;
  margin-bottom: 20rpx;
  padding-left: 10rpx;
  border-left: 6rpx solid #667eea;
}

.info-card, .desc-card, .response-card, .handle-card {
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
  background: #e3f2fd;
  color: #2196f3;
}

.status-2 {
  background: #e8f5e9;
  color: #4caf50;
}

.amount {
  color: #f5576c;
  font-weight: bold;
}

.desc-card {
  line-height: 1.8;
  color: #666;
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
  background: #f5f5f5;
}

.response-card {
  background: #e3f2fd;
}

.response-content {
  color: #333;
  font-size: 28rpx;
  line-height: 1.8;
  margin-bottom: 20rpx;
}

.response-time {
  color: #999;
  font-size: 24rpx;
  text-align: right;
}

.handle-card {
  background: #e8f5e9;
}
</style>