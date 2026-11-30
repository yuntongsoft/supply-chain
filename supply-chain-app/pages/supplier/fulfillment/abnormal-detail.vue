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
          @tap="previewImage(index)"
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
          <text class="value amount">¥{{ Number(detail.refundAmount || 0).toFixed(2) }}</text>
        </view>
        <view v-if="detail.compensationAmount > 0" class="info-row">
          <text class="label">赔偿金额：</text>
          <text class="value amount">¥{{ Number(detail.compensationAmount || 0).toFixed(2) }}</text>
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
    <view v-if="['0', '4'].includes(detail.abnormalStatus)" class="footer-actions">
      <button class="btn-respond" @tap="showRespondDialog">立即响应</button>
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
    // 统一成字符串状态码，模板按 '0' / '4' 判断是否可响应
    detail.value = { ...res.data, abnormalStatus: String(res.data?.abnormalStatus ?? '') }
    
    // 解析证据图片并获取预览地址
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
    // request 层已弹后端 msg，这里只兜本地异常
    if (!error || !error.code) uni.showToast({ title: '加载失败', icon: 'none' })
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
    // request 层已弹后端 msg，这里只兜本地异常
    if (!error || !error.code) uni.showToast({ title: error.message || '响应失败', icon: 'none' })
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
  background-color: #f5f6f8;
  padding: 12rpx 0 160rpx;
  box-sizing: border-box;
}

.section {
  margin: 0 24rpx 24rpx;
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

.info-card, .desc-card, .response-card, .handle-card {
  background: #ffffff;
  border-radius: 24rpx;
  padding: 28rpx;
  box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.05);
}

.info-row {
  display: flex;
  align-items: flex-start;
  margin-bottom: 18rpx;
  font-size: 25rpx;
  line-height: 1.6;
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
  word-break: break-all;
}

.value.status {
  flex: none;
  display: inline-block;
  align-self: flex-start;
  padding: 6rpx 20rpx;
  border-radius: 999rpx;
  font-size: 22rpx;
  font-weight: 500;
  line-height: 1.4;
}

.status-0 {
  background: #fff4e5;
  color: #b45309;
}

.status-1 {
  background: #e8edff;
  color: #3b5bdb;
}

.status-2 {
  background: #e9f9f1;
  color: #0e9f6e;
}

.status-3 {
  background: #f3f4f6;
  color: #8a94a6;
}

.status-4 {
  background: #fdeceb;
  color: #e5484d;
}

.amount {
  color: #e5484d;
  font-weight: 600;
}

.desc-card {
  line-height: 1.7;
  color: #4b5563;
  font-size: 27rpx;
}

.image-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16rpx;
}

.evidence-img {
  width: 100%;
  height: 200rpx;
  border-radius: 18rpx;
  background: #f2f4f8;
}

.response-content {
  color: #1f2937;
  font-size: 26rpx;
  line-height: 1.7;
  margin-bottom: 16rpx;
}

.response-time {
  color: #9aa3b2;
  font-size: 22rpx;
  text-align: right;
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

.btn-respond {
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
</style>
