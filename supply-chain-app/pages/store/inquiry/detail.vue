<template>
	<view class="request-detail">
		<!-- 加载状态 -->
		<view v-if="loading" class="loading-state">
			<view class="loading-content">
				<text class="loading-icon">⏳</text>
				<text class="loading-text">加载中...</text>
			</view>
		</view>

		<template v-else>
			<!-- 基本信息卡片 -->
			<view class="info-card">
				<view class="card-header">
					<view class="header-left">
						<text class="req-no">{{ detailData.requestNo || '-' }}</text>
						<text class="req-summary">{{ detailData.goodsSummary || '查看详情' }}</text>
					</view>
					<view class="status-tag" :style="getStatusTagStyle(detailData.status)">
						{{ getDictLabelStr('audit_status', detailData.status) }}
					</view>
				</view>
				<view class="stats-row">
					<view class="stat-item">
						<text class="stat-value">{{ detailData.supplierCount || 0 }}</text>
						<text class="stat-label">涉及供应商</text>
					</view>
					<view class="stat-item" v-if="detailData.expectedArrivalTime">
						<text class="stat-value">{{ formatDate(detailData.expectedArrivalTime) }}</text>
						<text class="stat-label">期望到货</text>
					</view>
					<view class="stat-item">
						<text class="stat-value">¥{{ formatPrice(estimatedTotalPrice) }}</text>
						<text class="stat-label">预估总价</text>
					</view>
				</view>
			</view>

			<!-- 商品明细 -->
			<view class="items-section">
				<view class="section-header">
					<text class="section-title">商品明细</text>
					<text class="section-count">共 {{ itemsData.length }} 项</text>
				</view>
				<view class="items-list">
					<view v-for="(item, index) in itemsData" :key="index" class="item-card">
						<view class="item-info">
							<text class="item-name">{{ item.productName || '-' }}</text>
							<view class="item-spec-row">
								<text class="item-spec">规格: {{ item.specification || '-' }}</text>
							</view>
						</view>
						<view class="item-qty">
							<text class="qty-value">{{ item.quantity || 0 }}</text>
							<text class="qty-unit">{{ getDictLabelStr('product_unit', item.unit) || '件' }}</text>
						</view>
					</view>
				</view>
				
				<!-- 空状态 -->
				<view v-if="itemsData.length === 0" class="empty-items">
					<text>暂无商品明细</text>
				</view>
			</view>

			<!-- 备注信息 -->
			<view class="remark-section" v-if="detailData.remark">
				<view class="section-header">
					<text class="section-title">备注信息</text>
				</view>
				<view class="remark-content">
					{{ detailData.remark }}
				</view>
			</view>

			<!-- 时间轴 -->
			<view class="timeline-container" v-if="timelineData.length > 0">
				<view class="section-header">
					<text class="section-title">操作记录</text>
				</view>
				<view class="timeline-list">
					<view v-for="(item, index) in timelineData" :key="index" class="timeline-item"
						:class="{ active: item.active }">
						<view class="timeline-dot"></view>
						<view class="timeline-content">
							<text class="timeline-title">{{ item.title || '操作记录' }}</text>
							<text v-if="item.time" class="timeline-time">{{ formatDateTime(item.time) }}</text>
							<text v-if="item.detail" class="timeline-detail">{{ item.detail }}</text>
							<text v-if="item.relatedNo" class="timeline-related">单号：{{ item.relatedNo }}</text>
						</view>
					</view>
				</view>
			</view>
			
			<!-- 底部占位 -->
			<view class="bottom-placeholder"></view>
		</template>
	</view>
</template>

<script setup>
import { ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getPurchaseRequestDetail } from '../../../utils/store-api'
import { getDictLabel } from '../../../utils/dict'

const loading = ref(false)
const detailData = ref({})
const itemsData = ref([])
const timelineData = ref([])
const estimatedTotalPrice = ref(0)

function getDictLabelStr(categoryCode, value) {
	return getDictLabel(categoryCode, value, value)
}

// 计算预估总价
function calculateEstimatedTotal() {
	let total = 0
	itemsData.value.forEach(item => {
		const price = Number(item.referencePrice) || 0
		const quantity = Number(item.quantity) || 0
		total += price * quantity
	})
	estimatedTotalPrice.value = total
}

// 获取详情
async function fetchDetail(id) {
	loading.value = true
	try {
		const res = await getPurchaseRequestDetail(id)
		if (res.code === 200 && res.data) {
			detailData.value = res.data
			itemsData.value = res.data.items || []
			timelineData.value = res.data.timeline || []
			calculateEstimatedTotal()
		} else {
			uni.showToast({
				title: res.msg || '获取详情失败',
				icon: 'none'
			})
		}
	} catch (e) {
		console.error('获取详情失败', e)
		uni.showToast({
			title: '网络错误',
			icon: 'none'
		})
	} finally {
		loading.value = false
	}
}

// 解析日期（兼容 iOS）
function parseDate(dateStr) {
	if (!dateStr) return null
	let str = dateStr
	if (str.includes('-')) {
		str = str.replace(/-/g, '/')
	}
	const date = new Date(str)
	return isNaN(date.getTime()) ? null : date
}

function formatDate(dateStr) {
	if (!dateStr) return '-'
	const date = parseDate(dateStr)
	if (!date) return dateStr
	const month = (date.getMonth() + 1).toString().padStart(2, '0')
	const day = date.getDate().toString().padStart(2, '0')
	return `${month}-${day}`
}

function formatDateTime(dateStr) {
	if (!dateStr) return ''
	const date = parseDate(dateStr)
	if (!date) return dateStr
	const month = (date.getMonth() + 1).toString().padStart(2, '0')
	const day = date.getDate().toString().padStart(2, '0')
	const hours = date.getHours().toString().padStart(2, '0')
	const minutes = date.getMinutes().toString().padStart(2, '0')
	return `${month}-${day} ${hours}:${minutes}`
}

function formatPrice(price) {
	if (!price && price !== 0) return '0.00'
	return Number(price).toFixed(2)
}

// 状态样式
function getStatusTagStyle(status) {
	const styleMap = {
		'0': 'background-color: #fef3c7; color: #d97706;',
		'1': 'background-color: #dcfce7; color: #16a34a;',
		'2': 'background-color: #fee2e2; color: #dc2626;',
		'3': 'background-color: #dbeafe; color: #2563eb;',
		'4': 'background-color: #e0e7ff; color: #4338ca;',
		'5': 'background-color: #fed7aa; color: #ea580c;',
		'6': 'background-color: #d1fae5; color: #065f46;',
		'7': 'background-color: #fce7f3; color: #db2777;'
	}
	return styleMap[String(status)] || 'background-color: #f3f4f6; color: #6b7280;'
}

onLoad((options) => {
	if (options.id) {
		fetchDetail(options.id)
	}
})
</script>

<style scoped>
.request-detail {
	min-height: 100vh;
	background-color: #f5f6f8;
	padding-bottom: 40rpx;
	box-sizing: border-box;
	width: 100%;
}

/* 加载状态 */
.loading-state {
	display: flex;
	justify-content: center;
	align-items: center;
	min-height: 100vh;
	background-color: #f5f6f8;
}

.loading-content {
	display: flex;
	flex-direction: column;
	align-items: center;
	gap: 20rpx;
}

.loading-icon {
	font-size: 60rpx;
	animation: pulse 1s ease-in-out infinite;
}

.loading-text {
	font-size: 28rpx;
	color: #9ca3af;
}

@keyframes pulse {
	0%, 100% { opacity: 1; transform: scale(1); }
	50% { opacity: 0.5; transform: scale(0.95); }
}

/* 基本信息卡片 */
.info-card {
	margin: 24rpx;
	background-color: #ffffff;
	border-radius: 24rpx;
	padding: 32rpx;
	box-shadow: 0 2rpx 12rpx rgba(0, 0, 0, 0.04);
	box-sizing: border-box;
}

.card-header {
	display: flex;
	justify-content: space-between;
	align-items: flex-start;
	margin-bottom: 28rpx;
}

.header-left {
	display: flex;
	flex-direction: column;
	gap: 10rpx;
	flex: 1;
	min-width: 0;
}

.req-no {
	font-size: 30rpx;
	font-weight: bold;
	color: #1f2937;
}

.req-summary {
	font-size: 24rpx;
	color: #9ca3af;
	overflow: hidden;
	text-overflow: ellipsis;
	white-space: nowrap;
}

.status-tag {
	font-size: 22rpx;
	padding: 8rpx 20rpx;
	border-radius: 24rpx;
	font-weight: bold;
	flex-shrink: 0;
	margin-left: 20rpx;
}

.stats-row {
	display: flex;
	justify-content: space-around;
	align-items: center;
	text-align: center;
	border-top: 1rpx solid #f0f0f0;
	padding-top: 28rpx;
}

.stat-item {
	flex: 1;
	display: flex;
	flex-direction: column;
	gap: 8rpx;
}

.stat-value {
	font-size: 28rpx;
	font-weight: bold;
	color: #1f2937;
}

.stat-label {
	font-size: 22rpx;
	color: #9ca3af;
}

/* 商品明细 */
.items-section {
	margin: 24rpx;
	background-color: #ffffff;
	border-radius: 24rpx;
	padding: 32rpx;
	box-shadow: 0 2rpx 12rpx rgba(0, 0, 0, 0.04);
	box-sizing: border-box;
}

.section-header {
	display: flex;
	justify-content: space-between;
	align-items: baseline;
	margin-bottom: 24rpx;
}

.section-title {
	font-size: 30rpx;
	font-weight: bold;
	color: #1f2937;
}

.section-count {
	font-size: 22rpx;
	color: #9ca3af;
}

.items-list {
	display: flex;
	flex-direction: column;
	gap: 16rpx;
}

.item-card {
	display: flex;
	justify-content: space-between;
	align-items: center;
	padding: 20rpx;
	background-color: #f9fafb;
	border-radius: 16rpx;
}

.item-info {
	display: flex;
	flex-direction: column;
	gap: 8rpx;
	flex: 1;
	min-width: 0;
}

.item-name {
	font-size: 28rpx;
	font-weight: 500;
	color: #1f2937;
	overflow: hidden;
	text-overflow: ellipsis;
	white-space: nowrap;
}

.item-spec {
	font-size: 22rpx;
	color: #9ca3af;
}

.item-qty {
	display: flex;
	align-items: baseline;
	gap: 6rpx;
	flex-shrink: 0;
	margin-left: 20rpx;
}

.qty-value {
	font-size: 30rpx;
	font-weight: bold;
	color: #1a365d;
}

.qty-unit {
	font-size: 22rpx;
	color: #6b7280;
}

.empty-items {
	text-align: center;
	padding: 60rpx 0;
	color: #9ca3af;
	font-size: 26rpx;
}

/* 备注区域 */
.remark-section {
	margin: 24rpx;
	background-color: #ffffff;
	border-radius: 24rpx;
	padding: 32rpx;
	box-shadow: 0 2rpx 12rpx rgba(0, 0, 0, 0.04);
	box-sizing: border-box;
}

.remark-content {
	font-size: 26rpx;
	color: #6b7280;
	line-height: 1.6;
	background-color: #f9fafb;
	padding: 24rpx;
	border-radius: 16rpx;
}

/* 时间轴 */
.timeline-container {
	margin: 24rpx;
	background-color: #ffffff;
	border-radius: 24rpx;
	padding: 32rpx;
	box-shadow: 0 2rpx 12rpx rgba(0, 0, 0, 0.04);
	box-sizing: border-box;
}

.timeline-list {
	padding-left: 28rpx;
}

.timeline-item {
	position: relative;
	padding-bottom: 36rpx;
}

.timeline-item:last-child {
	padding-bottom: 0;
}

.timeline-item:last-child .timeline-dot::after {
	display: none;
}

.timeline-dot {
	position: absolute;
	left: -28rpx;
	top: 6rpx;
	width: 16rpx;
	height: 16rpx;
	border-radius: 50%;
	background-color: #d1d5db;
	z-index: 2;
}

.timeline-dot::after {
	content: '';
	position: absolute;
	left: 7rpx;
	top: 20rpx;
	width: 2rpx;
	height: calc(100% + 16rpx);
	background-color: #e5e7eb;
}

.timeline-item.active .timeline-dot {
	background-color: #3b82f6;
	box-shadow: 0 0 0 6rpx rgba(59, 130, 246, 0.15);
}

.timeline-content {
	padding-left: 16rpx;
}

.timeline-title {
	font-size: 28rpx;
	font-weight: 500;
	color: #1f2937;
	display: block;
	margin-bottom: 8rpx;
}

.timeline-item:not(.active) .timeline-title {
	color: #9ca3af;
}

.timeline-time {
	font-size: 22rpx;
	color: #9ca3af;
	display: block;
	margin-bottom: 6rpx;
}

.timeline-detail {
	font-size: 24rpx;
	color: #6b7280;
	display: block;
	line-height: 1.5;
}

.timeline-related {
	font-size: 22rpx;
	color: #9ca3af;
	display: inline-block;
	margin-top: 8rpx;
}

/* 底部占位 */
.bottom-placeholder {
	height: 20rpx;
}
</style>