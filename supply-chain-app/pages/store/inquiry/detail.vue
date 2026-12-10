<template>
	<view class="request-detail">
		<!-- 加载状态 -->
		<view v-if="loading" class="loading-state">
			<view class="loading-content">
				<view class="loading-spinner" />
				<text class="loading-text">加载中...</text>
			</view>
		</view>

		<template v-else>
			<!-- 基本信息卡片 -->
			<view class="info-card">
				<view class="card-header">
					<view class="header-left">
						<text class="req-no">{{ detailData.requestNo || '-' }}</text>
						<text class="req-summary">{{ detailData.productSummary || '查看详情' }}</text>
					</view>
					<view class="status-tag" :style="getStatusTagStyle(detailData.status)">
						{{ getStatusText(detailData.status) }}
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
							<view class="item-price-row">
								<text class="item-price">¥{{ formatUnitPrice(itemUnitPrice(item), '0.00') }}</text>
								<text class="item-price-unit">/{{ getDictLabelStr('product_unit', item.unit) || '件' }}</text>
								<text class="item-price-note" v-if="isBelowMinQty(item)">供货价¥{{ formatUnitPrice(item.supplyPrice, '0.00') }}满{{ item.supplyMinQty }}件</text>
							</view>
						</view>
						<view class="item-amount">
							<view class="item-qty">
								<text class="qty-value">{{ item.quantity || 0 }}</text>
								<text class="qty-unit">{{ getDictLabelStr('product_unit', item.unit) || '件' }}</text>
							</view>
							<!-- 明细补行小计，金额可自证（单价 x 数量） -->
							<text class="item-subtotal">小计 ¥{{ formatPrice(itemUnitPrice(item) * (Number(item.quantity) || 0)) }}</text>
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

			<!-- 待审核状态可撤回 -->
			<view class="action-bar" v-if="String(detailData.status) === '0'">
				<button class="btn-withdraw" :disabled="withdrawing" @tap="handleWithdraw">撤回要货单</button>
			</view>
		</template>
	</view>
</template>

<script setup>
import { ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { getPurchaseRequestDetail, withdrawPurchaseRequest } from '../../../utils/store-api'
import { getDictLabel, formatUnitPrice } from '../../../utils/dict'

const loading = ref(false)
const detailData = ref({})
const itemsData = ref([])
const timelineData = ref([])
const estimatedTotalPrice = ref(0)
const withdrawing = ref(false)

function getDictLabelStr(categoryCode, value) {
	return getDictLabel(categoryCode, value, value)
}

// 字典未收录「已撤回」状态时用本地文案兜底
const AUDIT_STATUS_FALLBACK = { '0': '待审核', '1': '已通过', '2': '已驳回', '3': '已撤回' }

function getStatusText(status) {
	if (status === null || status === undefined || status === '') return '—'
	const fallback = AUDIT_STATUS_FALLBACK[String(status)] || String(status)
	return getDictLabel('audit_status', status, fallback)
}

// 撤回待审核要货单
function handleWithdraw() {
	// 连点会重复发撤回请求，先锁住
	if (withdrawing.value) return
	uni.showModal({
		title: '撤回要货单',
		content: '撤回后该要货单将不再进入审核流程，确认撤回？',
		confirmColor: '#e5484d',
		success: async (res) => {
			if (!res.confirm || withdrawing.value) return
			withdrawing.value = true
			uni.showLoading({ title: '撤回中...', mask: true })
			let error = null
			try {
				await withdrawPurchaseRequest(detailData.value.id)
			} catch (e) {
				error = e
			} finally {
				// 先关 loading 再弹 toast，否则 loading 会把 toast 一起关掉
				uni.hideLoading()
				withdrawing.value = false
			}
			if (!error) {
				uni.showToast({ title: '已撤回', icon: 'success' })
				setTimeout(() => uni.navigateBack(), 1200)
			} else if (!error.code) {
				// request 层已弹后端 msg，这里只兜本地异常
				uni.showToast({ title: error.msg || '撤回失败', icon: 'none' })
			}
		}
	})
}

// 同商品多行合计数量：后端供货单按商品合计判断起订量，前端预估必须同口径，
// 否则同一商品拆两行时每行都够不上起订，门店会看到比实际供货更低的预估价
function qtyOfProduct(item) {
	if (!item) return 0
	const pid = item.productId
	if (pid === null || pid === undefined) return Number(item.quantity) || 0
	let total = 0
	itemsData.value.forEach(it => {
		if (it && it.productId === pid) total += Number(it.quantity) || 0
	})
	return total
}

// 单价口径与供货单一致：后端已按「门店专属价 > 加盟商通用价 + 起订量」匹配过，
// 这里只需判断返回的供货价起订量是否已被当前数量满足（未满足时后端给的是升级提示价）
function itemUnitPrice(item) {
	if (!item) return 0
	const qty = qtyOfProduct(item)
	const minQty = Number(item.supplyMinQty) || 1
	if (item.supplyPrice !== null && item.supplyPrice !== undefined && qty >= minQty) {
		return Number(item.supplyPrice) || 0
	}
	return Number(item.referencePrice) || 0
}

// 有供货价但要货量没到起订量时，提示门店多要几件能拿到的价
function isBelowMinQty(item) {
	if (!item || item.supplyPrice === null || item.supplyPrice === undefined) return false
	const qty = qtyOfProduct(item)
	const minQty = Number(item.supplyMinQty) || 1
	return qty < minQty
}

// 计算预估总价
function calculateEstimatedTotal() {
	let total = 0
	itemsData.value.forEach(item => {
		const price = itemUnitPrice(item)
		const quantity = Number(item.quantity) || 0
		total += price * quantity
	})
	estimatedTotalPrice.value = total
}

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
		// request 层已弹后端 msg，这里只兜本地异常；保留后端 msg 优先
		if (!e || !e.code) {
			uni.showToast({
				title: (e && e.msg) || '网络请求失败，请稍后重试',
				icon: 'none'
			})
		}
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
		'0': 'background-color: #fff4e5; color: #b45309;',
		'1': 'background-color: #e9f9f1; color: #0e9f6e;',
		'2': 'background-color: #fdeceb; color: #e5484d;',
		'3': 'background-color: #e8edff; color: #3b5bdb;',
		'4': 'background-color: #e8edff; color: #3b5bdb;',
		'5': 'background-color: #fff4e5; color: #b45309;',
		'6': 'background-color: #e9f9f1; color: #0e9f6e;',
		'7': 'background-color: #f3f4f6; color: #8a94a6;'
	}
	return styleMap[String(status)] || 'background-color: #f3f4f6; color: #8a94a6;'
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

.loading-spinner {
	width: 56rpx;
	height: 56rpx;
	border: 6rpx solid #e5e8ef;
	border-top-color: #3b5bdb;
	border-radius: 50%;
	animation: spin 0.8s linear infinite;
}

@keyframes spin {
	to { transform: rotate(360deg); }
}

.loading-text {
	font-size: 27rpx;
	color: #9aa3b2;
}

@keyframes pulse {
	0%, 100% { opacity: 1; transform: scale(1); }
	50% { opacity: 0.5; transform: scale(0.95); }
}

/* 基本信息卡片 */
.info-card {
	margin: 20rpx 24rpx 0;
	background-color: #ffffff;
	border-radius: 24rpx;
	padding: 30rpx 32rpx;
	box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.05);
	box-sizing: border-box;
}

.card-header {
	display: flex;
	justify-content: space-between;
	align-items: flex-start;
	margin-bottom: 24rpx;
}

.header-left {
	display: flex;
	flex-direction: column;
	gap: 10rpx;
	flex: 1;
	min-width: 0;
}

.req-no {
	font-size: 27rpx;
	font-weight: 600;
	color: #1f2937;
	letter-spacing: 0.5rpx;
}

.req-summary {
	font-size: 24rpx;
	color: #9aa3b2;
	overflow: hidden;
	text-overflow: ellipsis;
	white-space: nowrap;
}

.status-tag {
	font-size: 22rpx;
	padding: 8rpx 20rpx;
	border-radius: 999rpx;
	font-weight: 500;
	flex-shrink: 0;
	margin-left: 20rpx;
}

.stats-row {
	display: flex;
	justify-content: space-around;
	align-items: center;
	text-align: center;
	border-top: 1rpx solid #f3f5f9;
	padding-top: 24rpx;
}

.stat-item {
	flex: 1;
	display: flex;
	flex-direction: column;
	gap: 8rpx;
}

.stat-value {
	font-size: 29rpx;
	font-weight: 700;
	color: #1f2937;
	font-variant-numeric: tabular-nums;
}

.stat-label {
	font-size: 22rpx;
	color: #8a94a6;
}

/* 商品明细 */
.items-section {
	margin: 20rpx 24rpx 0;
	background-color: #ffffff;
	border-radius: 24rpx;
	padding: 30rpx 32rpx;
	box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.05);
	box-sizing: border-box;
}

.section-header {
	display: flex;
	justify-content: space-between;
	align-items: baseline;
	margin-bottom: 22rpx;
}

.section-title {
	font-size: 28rpx;
	font-weight: 600;
	color: #1f2937;
}

.section-count {
	font-size: 22rpx;
	color: #9aa3b2;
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
	padding: 22rpx 24rpx;
	background-color: #f5f7fb;
	border-radius: 18rpx;
}

.item-info {
	display: flex;
	flex-direction: column;
	gap: 8rpx;
	flex: 1;
	min-width: 0;
}

.item-name {
	font-size: 27rpx;
	font-weight: 600;
	color: #1f2937;
	overflow: hidden;
	text-overflow: ellipsis;
	white-space: nowrap;
}

.item-spec {
	font-size: 22rpx;
	color: #9aa3b2;
}

/* 供货价：单价取自供货价格本，与总部最终开单价格同口径 */
.item-price-row {
	display: flex;
	align-items: baseline;
	gap: 4rpx;
	flex-wrap: wrap;
}

.item-price {
	font-size: 26rpx;
	font-weight: 700;
	color: #1f2d3d;
	font-variant-numeric: tabular-nums;
}

.item-price-unit {
	font-size: 20rpx;
	color: #9aa3b2;
}

.item-price-note {
	margin-left: 8rpx;
	font-size: 20rpx;
	color: #c2410c;
}

.item-qty {
	display: flex;
	align-items: baseline;
	gap: 6rpx;
	flex-shrink: 0;
}

/* 行小计与数量右对齐堆叠 */
.item-amount {
	display: flex;
	flex-direction: column;
	align-items: flex-end;
	gap: 6rpx;
	flex-shrink: 0;
	margin-left: 20rpx;
}

.item-subtotal {
	font-size: 22rpx;
	color: #8a94a6;
	font-variant-numeric: tabular-nums;
}

.qty-value {
	font-size: 32rpx;
	font-weight: 800;
	color: #3b5bdb;
	font-variant-numeric: tabular-nums;
}

.qty-unit {
	font-size: 22rpx;
	color: #8a94a6;
}

.empty-items {
	text-align: center;
	padding: 56rpx 0;
	color: #9aa3b2;
	font-size: 25rpx;
}

/* 备注区域 */
.remark-section {
	margin: 20rpx 24rpx 0;
	background-color: #ffffff;
	border-radius: 24rpx;
	padding: 30rpx 32rpx;
	box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.05);
	box-sizing: border-box;
}

.remark-content {
	font-size: 25rpx;
	color: #4b5563;
	line-height: 1.7;
	background-color: #f5f7fb;
	padding: 24rpx;
	border-radius: 18rpx;
}

/* 时间轴 */
.timeline-container {
	margin: 20rpx 24rpx 0;
	background-color: #ffffff;
	border-radius: 24rpx;
	padding: 30rpx 32rpx;
	box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.05);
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
	background-color: #d5dae3;
	z-index: 2;
}

.timeline-dot::after {
	content: '';
	position: absolute;
	left: 7rpx;
	top: 20rpx;
	width: 2rpx;
	height: calc(100% + 16rpx);
	background-color: #eceff4;
}

.timeline-item.active .timeline-dot {
	background-color: #3b5bdb;
	box-shadow: 0 0 0 6rpx rgba(59, 91, 219, 0.15);
}

.timeline-content {
	padding-left: 16rpx;
}

.timeline-title {
	font-size: 27rpx;
	font-weight: 600;
	color: #1f2937;
	display: block;
	margin-bottom: 8rpx;
}

.timeline-item:not(.active) .timeline-title {
	color: #9aa3b2;
	font-weight: 500;
}

.timeline-time {
	font-size: 22rpx;
	color: #9aa3b2;
	display: block;
	margin-bottom: 6rpx;
}

.timeline-detail {
	font-size: 24rpx;
	color: #4b5563;
	display: block;
	line-height: 1.6;
}

.timeline-related {
	font-size: 22rpx;
	color: #9aa3b2;
	display: inline-block;
	margin-top: 8rpx;
}

/* 底部占位 */
.bottom-placeholder {
	height: 20rpx;
}

/* 待审核撤回按钮 */
.action-bar {
	position: fixed;
	left: 0;
	right: 0;
	bottom: 0;
	padding: 16rpx 24rpx;
	padding-bottom: calc(16rpx + env(safe-area-inset-bottom));
	background-color: #ffffff;
	box-shadow: 0 -4rpx 16rpx rgba(17, 24, 39, 0.06);
	box-sizing: border-box;
}

.btn-withdraw {
	height: 84rpx;
	border-radius: 999rpx;
	font-size: 28rpx;
	font-weight: 600;
	display: flex;
	align-items: center;
	justify-content: center;
	padding: 0;
	border: none;
	background-color: #fdeceb;
	color: #e5484d;
}
</style>