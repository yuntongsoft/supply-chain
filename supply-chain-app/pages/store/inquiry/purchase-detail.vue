<template>
	<view class="purchase-detail">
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
						<text class="order-no">{{ detailData.orderNo || '-' }}</text>
						<text class="order-summary">{{ detailData.productSummary || '查看详情' }}</text>
					</view>
					<view class="status-tag" :style="getStatusTagStyle(detailData.status)">
						{{ getStatusLabel(detailData.status) }}
					</view>
				</view>
				<view class="stats-row">
					<view class="stat-item">
						<text class="stat-value">{{ detailData.supplierName || '-' }}</text>
						<text class="stat-label">供应商</text>
					</view>
					<view class="stat-item">
						<text class="stat-value">{{ detailData.itemCount || 0 }}</text>
						<text class="stat-label">商品数量</text>
					</view>
					<view class="stat-item">
						<text class="stat-value">¥{{ formatPrice(detailData.totalAmount) }}</text>
						<text class="stat-label">订单金额</text>
					</view>
				</view>
			</view>

			<!-- 物流信息卡片（如果有） -->
			<view class="logistics-card" v-if="detailData.logisticsNo">
				<view class="logistics-header">
					<text class="logistics-icon">🚚</text>
					<text class="logistics-title">物流信息</text>
				</view>
				<view class="logistics-content">
					<view class="logistics-item">
						<text class="logistics-label">物流单号：</text>
						<text class="logistics-value">{{ detailData.logisticsNo }}</text>
					</view>
					<view class="logistics-item" v-if="detailData.logisticsCompany">
						<text class="logistics-label">承运公司：</text>
						<text class="logistics-value">{{ detailData.logisticsCompany }}</text>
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
							<text class="qty-unit">{{ getUnitLabel(item.unit) || '件' }}</text>
						</view>
					</view>
				</view>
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
					<text class="section-title">采购进度</text>
				</view>
				<view class="timeline-list">
					<view v-for="(item, index) in timelineData" :key="index" class="timeline-item"
						:class="{ active: item.active }">
						<view class="timeline-dot"></view>
						<view class="timeline-content">
							<text class="timeline-title">{{ item.title }}</text>
							<text v-if="item.time" class="timeline-time">{{ item.time }}</text>
							<text v-if="item.detail" class="timeline-detail">{{ item.detail }}</text>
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
import { getPurchaseOrderDetail } from '../../../utils/store-api'
import { getDictLabel, getDictItems } from '../../../utils/dict'

const loading = ref(false)
const detailData = ref({})
const itemsData = ref([])
const timelineData = ref([])
const orderId = ref(null)

// 获取单位标签
function getUnitLabel(unitCode) {
	return getDictLabel('product_unit', unitCode, unitCode)
}

// 获取状态标签
function getStatusLabel(status) {
	return getDictLabel('purchase_order_status', status, status)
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

// 格式化日期时间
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

// 格式化价格
function formatPrice(price) {
	if (!price && price !== 0) return '0.00'
	return Number(price).toFixed(2)
}

// 获取详情
async function fetchDetail(id) {
	loading.value = true
	try {
		const res = await getPurchaseOrderDetail(id)
		if (res.code === 200 && res.data) {
			detailData.value = res.data
			itemsData.value = res.data.items || []
			buildTimeline(res.data)
		} else {
			uni.showToast({ title: res.msg || '获取详情失败', icon: 'none' })
		}
	} catch (e) {
		console.error('获取采购单详情失败:', e)
		uni.showToast({ title: '网络错误', icon: 'none' })
	} finally {
		loading.value = false
	}
}

// 构建时间轴
function buildTimeline(data) {
	const timeline = []
	const status = String(data.status)
	const createTime = data.createTime
	const updateTime = data.updateTime

	// 采购单创建
	timeline.push({
		title: '采购单创建',
		time: formatDateTime(createTime),
		detail: '采购单已生成，等待供应商确认',
		active: true
	})

	// 根据状态构建时间轴
	if (status === '0') {
		timeline.push({
			title: '待确认',
			time: '',
			detail: '等待供应商确认订单',
			active: false
		})
	} else if (status === '1') {
		timeline.push({
			title: '配货中',
			time: formatDateTime(updateTime),
			detail: '供应商正在配货中',
			active: true
		})
		timeline.push({
			title: '待发货',
			time: '',
			detail: '配货完成后将安排发货',
			active: false
		})
	} else if (status === '2') {
		timeline.push({
			title: '配货完成',
			time: formatDateTime(updateTime),
			detail: '供应商已完成配货',
			active: true
		})
		timeline.push({
			title: '待发货',
			time: '',
			detail: '等待供应商发货',
			active: false
		})
	} else if (status === '3') {
		timeline.push({
			title: '配货完成',
			time: '',
			detail: '供应商已完成配货',
			active: true
		})
		timeline.push({
			title: '已发货',
			time: formatDateTime(updateTime),
			detail: '商品已发出，运输中',
			active: true
		})
		timeline.push({
			title: '待收货',
			time: '',
			detail: '等待门店签收',
			active: false
		})
	} else if (status === '4') {
		timeline.push({
			title: '配货完成',
			time: '',
			detail: '供应商已完成配货',
			active: true
		})
		timeline.push({
			title: '已发货',
			time: '',
			detail: '商品已发出',
			active: true
		})
		timeline.push({
			title: '待收货',
			time: formatDateTime(updateTime),
			detail: '商品已到达，等待门店签收',
			active: true
		})
	} else if (status === '5') {
		timeline.push({
			title: '配货完成',
			time: '',
			detail: '供应商已完成配货',
			active: true
		})
		timeline.push({
			title: '已发货',
			time: '',
			detail: '商品已发出',
			active: true
		})
		timeline.push({
			title: '已收货',
			time: formatDateTime(updateTime),
			detail: '门店已签收',
			active: true
		})
		timeline.push({
			title: '采购完成',
			time: formatDateTime(updateTime),
			detail: '采购流程已完结',
			active: true
		})
	} else if (status === '6') {
		timeline.push({
			title: '异常处理',
			time: formatDateTime(updateTime),
			detail: data.exceptionReason || '采购过程中出现异常，请联系客服',
			active: true
		})
	}

	timelineData.value = timeline
}

// 获取状态样式
function getStatusTagStyle(status) {
	const styleMap = {
		'0': 'background-color: #dbeafe; color: #1e40af;',
		'1': 'background-color: #fef3c7; color: #d97706;',
		'2': 'background-color: #d1fae5; color: #065f46;',
		'3': 'background-color: #ffedd5; color: #9a3412;',
		'4': 'background-color: #e0e7ff; color: #3730a3;',
		'5': 'background-color: #dcfce7; color: #16a34a;',
		'6': 'background-color: #fee2e2; color: #dc2626;'
	}
	return styleMap[String(status)] || 'background-color: #f3f4f6; color: #6b7280;'
}

onLoad((options) => {
	if (options.id) {
		orderId.value = options.id
		fetchDetail(options.id)
	}
})
</script>

<style scoped>
.purchase-detail {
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
	border-radius: 28rpx;
	padding: 32rpx;
	box-shadow: 0 4rpx 20rpx rgba(0, 0, 0, 0.04);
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

.order-no {
	font-size: 30rpx;
	font-weight: bold;
	color: #1f2937;
}

.order-summary {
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
	font-weight: 500;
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

/* 物流信息卡片 */
.logistics-card {
	margin: 0 24rpx 24rpx;
	background-color: #ffffff;
	border-radius: 28rpx;
	padding: 28rpx;
	box-shadow: 0 4rpx 20rpx rgba(0, 0, 0, 0.04);
	box-sizing: border-box;
}

.logistics-header {
	display: flex;
	align-items: center;
	gap: 12rpx;
	margin-bottom: 20rpx;
	padding-bottom: 16rpx;
	border-bottom: 1rpx solid #f0f0f0;
}

.logistics-icon {
	font-size: 32rpx;
}

.logistics-title {
	font-size: 28rpx;
	font-weight: bold;
	color: #1f2937;
}

.logistics-content {
	display: flex;
	flex-direction: column;
	gap: 12rpx;
}

.logistics-item {
	display: flex;
	align-items: center;
	flex-wrap: wrap;
}

.logistics-label {
	font-size: 24rpx;
	color: #9ca3af;
	width: 140rpx;
}

.logistics-value {
	font-size: 26rpx;
	color: #374151;
	flex: 1;
}

/* 通用标题 */
.section-header {
	display: flex;
	justify-content: space-between;
	align-items: baseline;
	margin-bottom: 20rpx;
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

/* 商品明细 */
.items-section {
	margin: 0 24rpx 24rpx;
	background-color: #ffffff;
	border-radius: 28rpx;
	padding: 28rpx;
	box-shadow: 0 4rpx 20rpx rgba(0, 0, 0, 0.04);
	box-sizing: border-box;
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
	border-radius: 20rpx;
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
	margin: 0 24rpx 24rpx;
	background-color: #ffffff;
	border-radius: 28rpx;
	padding: 28rpx;
	box-shadow: 0 4rpx 20rpx rgba(0, 0, 0, 0.04);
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
	margin: 0 24rpx 24rpx;
	background-color: #ffffff;
	border-radius: 28rpx;
	padding: 28rpx;
	box-shadow: 0 4rpx 20rpx rgba(0, 0, 0, 0.04);
	box-sizing: border-box;
}

.timeline-list {
	padding-left: 28rpx;
}

.timeline-item {
	position: relative;
	padding-bottom: 40rpx;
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
	height: calc(100% + 20rpx);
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

/* 底部占位 */
.bottom-placeholder {
	height: 40rpx;
}
</style>