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
      <button class="btn-respond" @tap="openRespond">立即响应</button>
    </view>

    <!-- 响应面板：草稿要先看过再填进输入框，showModal 的输入框没法预填正文 -->
    <view v-if="respondVisible" class="sheet-mask" @tap="closeRespond">
      <view class="sheet" @tap.stop>
        <view class="sheet-title">响应异常</view>

        <view v-if="aiReady" class="draft-box">
          <view class="draft-head">
            <text class="draft-title">AI 回复草稿</text>
            <text v-if="draftTime" class="draft-meta">{{ draftTime }}</text>
          </view>
          <text v-if="drafting" class="draft-text">正在起草，通常需要十几秒…</text>
          <text v-else-if="draftReply" class="draft-text">{{ draftReply }}</text>
          <text v-else class="draft-text">{{ draftHint }}</text>
          <view class="draft-actions">
            <button class="btn-draft" :loading="drafting" @tap="generateDraft">
              {{ draftReply ? '重新起草' : 'AI 起草' }}
            </button>
            <button v-if="draftReply" class="btn-use" @tap="useDraft">填入下方输入框</button>
          </view>
          <text class="draft-foot">草稿不会自动发出，填入后可以改，点提交才算回复</text>
        </view>

        <textarea
          v-model="respondText"
          class="sheet-input"
          placeholder="请输入您的处理方案..."
          :maxlength="500"
        />

        <view class="sheet-actions">
          <button class="btn-cancel" @tap="closeRespond">取消</button>
          <button class="btn-send" :loading="submitting" @tap="submitResponse">提交回复</button>
        </view>
      </view>
    </view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getAbnormalDetail, supplierRespondAbnormal, getFilePreviewUrl, draftAbnormalReply } from '@/utils/supplier-api.js'
import { getDictLabel } from '../../../utils/dict'
import { isAiTaskReady, loadSupplierAiEntrances } from '../../../utils/supplier-ai-entrance'

const abnormalId = ref(null)
const detail = ref({})
const evidenceImages = ref([])

// 回复面板与草稿：aiReady 只决定起草入口出不出现，关闸时响应照旧手工填
const respondVisible = ref(false)
const respondText = ref('')
const submitting = ref(false)
const drafting = ref(false)
const draftReply = ref('')
const draftTaskId = ref(null)
const draftApplied = ref(false)
const draftTime = ref('')
const draftHint = ref('点「AI 起草」按本次异常写一段回复，填入后可以改')
const aiReady = computed(() => isAiTaskReady('abnormal_reply'))

onLoad((options) => {
  abnormalId.value = options.id
  loadDetail()
  // 判定只在进页面时取一次，不缓存到本地：管理员关闸后入口要当场消失
  loadSupplierAiEntrances()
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

function openRespond() {
  respondText.value = ''
  draftReply.value = ''
  draftTaskId.value = null
  draftApplied.value = false
  draftTime.value = ''
  draftHint.value = '点「AI 起草」按本次异常写一段回复，填入后可以改'
  respondVisible.value = true
}

function closeRespond() {
  if (drafting.value || submitting.value) return
  respondVisible.value = false
}

async function generateDraft() {
  if (drafting.value) return
  drafting.value = true
  // 重新起草后上一版的「填入」不算数：不清掉标记就会把新句柄写给没被填过的草稿
  draftApplied.value = false
  try {
    const res = await draftAbnormalReply(abnormalId.value)
    const data = res.data || {}
    if (data.aiReason === 'READY' && data.replyDraft) {
      draftReply.value = data.replyDraft
      draftTaskId.value = data.aiTaskId || null
      draftTime.value = formatTime(data.generatedTime)
    } else {
      draftReply.value = ''
      draftTaskId.value = null
      // 网关给的原因已经是可读中文，页面不再按错误码编第二套说法
      draftHint.value = data.aiMessage || '这一轮没有写出可用的回复，可以再起一次，或自己填'
    }
  } catch (error) {
    console.error('AI 起草失败:', error)
    draftHint.value = (error && (error.msg || error.message)) || '起草失败，可以稍后再试一次'
  } finally {
    drafting.value = false
  }
}

function useDraft() {
  respondText.value = draftReply.value
  // 只有点过填入才带回写句柄，读过没用上不该算采纳
  draftApplied.value = true
}

async function submitResponse() {
  const response = respondText.value.trim()
  if (!response) {
    uni.showToast({ title: '请输入回复内容', icon: 'none' })
    return
  }
  try {
    submitting.value = true
    uni.showLoading({ title: '提交中...' })
    await supplierRespondAbnormal(abnormalId.value, {
      response,
      aiTaskId: draftApplied.value ? draftTaskId.value : null
    })
    uni.hideLoading()
    respondVisible.value = false
    uni.showToast({ title: '响应成功', icon: 'success' })

    setTimeout(() => {
      loadDetail()
    }, 1500)
  } catch (error) {
    uni.hideLoading()
    console.error('响应失败:', error)
    // request 层已弹后端 msg，这里只兜本地异常
    if (!error || !error.code) uni.showToast({ title: error.message || '响应失败', icon: 'none' })
  } finally {
    submitting.value = false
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

.sheet-mask {
  position: fixed;
  top: 0;
  right: 0;
  bottom: 0;
  left: 0;
  z-index: 90;
  display: flex;
  align-items: flex-end;
  background: rgba(17, 24, 39, 0.45);
}

.sheet {
  width: 100%;
  box-sizing: border-box;
  background: #ffffff;
  border-radius: 28rpx 28rpx 0 0;
  padding: 28rpx 28rpx 40rpx;
}

.sheet-title {
  font-size: 30rpx;
  font-weight: 600;
  color: #1f2937;
  margin-bottom: 20rpx;
}

.draft-box {
  border: 1rpx solid #dfe4f5;
  background: #f8f9ff;
  border-radius: 18rpx;
  padding: 20rpx;
  margin-bottom: 20rpx;
}

.draft-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10rpx;
}

.draft-title {
  font-size: 25rpx;
  font-weight: 600;
  color: #3b5bdb;
}

.draft-meta {
  font-size: 22rpx;
  color: #9aa3b2;
}

.draft-text {
  display: block;
  font-size: 26rpx;
  line-height: 1.7;
  color: #1f2937;
}

.draft-actions {
  display: flex;
  gap: 16rpx;
  margin-top: 18rpx;
}

.btn-draft,
.btn-use,
.btn-cancel,
.btn-send {
  margin: 0;
  border: none;
  border-radius: 999rpx;
  font-size: 26rpx;
}

.btn-draft {
  flex: 1;
  height: 68rpx;
  line-height: 68rpx;
  background: #e8edff;
  color: #3b5bdb;
}

.btn-use {
  flex: 1;
  height: 68rpx;
  line-height: 68rpx;
  background: #3b5bdb;
  color: #ffffff;
}

.draft-foot {
  display: block;
  margin-top: 14rpx;
  font-size: 22rpx;
  color: #8a94a6;
}

.sheet-input {
  width: 100%;
  min-height: 200rpx;
  box-sizing: border-box;
  background: #f7f8fa;
  border-radius: 18rpx;
  padding: 20rpx;
  font-size: 27rpx;
  line-height: 1.6;
  color: #1f2937;
}

.sheet-actions {
  display: flex;
  gap: 20rpx;
  margin-top: 24rpx;
}

.btn-cancel,
.btn-send {
  flex: 1;
  height: 88rpx;
  line-height: 88rpx;
  font-size: 30rpx;
}

.btn-cancel {
  background: #f3f4f6;
  color: #4b5563;
}

.btn-send {
  background: linear-gradient(135deg, #4f6ef7, #3b5bdb);
  color: #ffffff;
  font-weight: 600;
}
</style>
