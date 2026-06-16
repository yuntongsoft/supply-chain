<template>
	<view class="progress-page">
		<!-- 搜索框 -->
		<view class="search-section">
			<view class="search-input-wrap">
				<image class="search-icon" src="/static/icon/search.png" mode="aspectFill"></image>
				<input class="search-input" v-model="searchKeyword" placeholder="请输入采购单号" confirm-type="search"
					@confirm="onSearch" />
				<text v-if="searchKeyword" class="clear-icon" @tap="clearSearch">✕</text>
			</view>
		</view>

		<!-- 采购进度概览卡片 -->
		<view class="overview-card">
			<view class="overview-header">
				<text class="overview-title">采购进度概览</text>
				<text class="overview-subtitle">实时跟踪采购全流程</text>
			</view>
			<view class="stats-grid">
				<view class="stat-cell" v-for="stat in statsData" :key="stat.label">
					<text class="stat-number">{{ stat.count }}</text>
					<text class="stat-label">{{ stat.label }}</text>
					<view class="stat-bar" :style="{ width: stat.percent + '%', backgroundColor: stat.color }"></view>
				</view>
			</view>
		</view>

		<!-- Tab 筛选 -->
		<view class="tabs-wrap">
			<scroll-view class="tabs-scroll" scroll-x enhanced show-scrollbar="false">
				<view v-for="tab in orderTabs" :key="tab.value" class="tab-item"
					:class="{ active: currentTab === tab.value }" @tap="switchTab(tab.value)">
					<text class="tab-text">{{ tab.label }}</text>
					<text v-if="getTabCount(tab.value)" class="tab-count">{{ getTabCount(tab.value) }}</text>
				</view>
			</scroll-view>
		</view>

		<!-- 采购单列表 -->
		<scroll-view class="order-list" scroll-y refresher-enabled :refresher-triggered="isRefreshing"
			@refresherrefresh="onRefresh" @scrolltolower="loadMore" :lower-threshold="100">

			<!-- 空状态 -->
			<view v-if="filteredOrders.length === 0 && !loading" class="empty-state">
				<image class="empty-icon" src="/static/icon/empty.png" mode="aspectFill"></image>
				<text class="empty-text">暂无采购单据</text>
			</view>

			<!-- 采购单卡片 -->
			<view v-for="item in filteredOrders" :key="item.id" class="order-card" @tap="goToDetail(item)">
				<!-- 头部信息 -->
				<view class="card-header">
					<view class="header-left">
						<text class="order-no">{{ item.orderNo }}</text>
						<view class="status-tag" :style="getStatusStyle(item.status)">
							{{ getDictLabelStr('purchase_order_status', item.status) }}
						</view>
					</view>
					<view class="header-right">
						<text class="arrow-icon">›</text>
					</view>
				</view>

				<!-- 进度条 -->
				<view class="card-progress">
					<view class="progress-track">
						<view class="progress-fill" :style="{ width: getProgressPercent(item.status) + '%' }"></view>
					</view>
					<text class="progress-text">{{ getProgressPercent(item.status) }}%</text>
				</view>

				<!-- 商品信息 -->
				<view class="card-body">
					<view class="goods-info">
						<text class="goods-name">{{ item.productSummary || '查看详情' }}</text>
						<text class="goods-qty">{{ item.itemCount || 0 }}项商品</text>
					</view>
					<view class="supplier-info">
						<text class="supplier-name">{{ getStatusDesc(item.status) }}</text>
					</view>
				</view>

				<!-- 底部信息 -->
				<view class="card-footer">
					<view class="footer-left">
						<image class="node-icon" :src="getStatusIcon(item.status)" mode="aspectFill"></image>
						<text class="current-node">{{ getCurrentNode(item.status) }}</text>
					</view>
					<text class="update-time">{{ formatTime(item.createTime) }}</text>
				</view>
			</view>

			<!-- 加载更多 -->
			<view v-if="loadingMore" class="load-more-tip">
				<text>加载中...</text>
			</view>
			<view v-else-if="!hasMore && filteredOrders.length > 0 && !loading" class="load-more-tip">
				<text>没有更多数据了</text>
			</view>
		</scroll-view>

		<!-- 自定义 TabBar -->
		<CustomTabBar ref="tabBarRef" />
	</view>
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import CustomTabBar from '../../../components/CustomTabBar.vue'
import { getPurchaseOrderList, getPurchaseOrderStatistics } from '../../../utils/store-api'
import { getDictLabel, getDictItems } from '../../../utils/dict'

const tabBarRef = ref(null)

const loading = ref(false)
const loadingMore = ref(false)
const pageNum = ref(1)
const pageSize = ref(10)
const hasMore = ref(true)

// 数据
const searchKeyword = ref('')
const currentTab = ref('all')
const isRefreshing = ref(false)
const orders = ref([])
const statistics = ref({})

// Tab 选项
const orderTabs = [
	{ value: 'all', label: '全部' },
	...getDictItems('purchase_order_status').map(item => ({
		value: item.itemValue,
		label: item.itemLabel
	}))
]

// 统计数据
const statsData = computed(() => {
	return [
		{ label: '进行中', count: statistics.value.inProgress || 0, percent: statistics.value.inProgressPercent || 0, color: '#3b82f6' },
		{ label: '已完成', count: statistics.value.completed || 0, percent: statistics.value.completedPercent || 0, color: '#10b981' },
		{ label: '异常', count: statistics.value.exception || 0, percent: statistics.value.exceptionPercent || 0, color: '#ef4444' }
	]
})

// 过滤后的订单（状态过滤由前端处理，关键词搜索由后端API处理）
const filteredOrders = computed(() => {
	let list = orders.value
	if (currentTab.value !== 'all') {
		list = list.filter(item => String(item.status) === currentTab.value)
	}
	// 关键词搜索已由后端API处理，无需前端过滤
	return list
})

// 获取 Tab 数量
function getTabCount(tabValue) {
	if (tabValue === 'all') {
		return orders.value.length || null
	}
	const count = orders.value.filter(item => String(item.status) === tabValue).length
	return count > 0 ? count : null
}

// 获取字典标签
function getDictLabelStr(categoryCode, value) {
	return getDictLabel(categoryCode, value, value)
}

// 获取统计数据
async function fetchStatistics() {
	try {
		const res = await getPurchaseOrderStatistics()
		if (res.code === 200 && res.data) {
			statistics.value = res.data
		}
	} catch (e) {
		console.error('获取统计数据失败', e)
	}
}

// 获取采购单列表
async function fetchOrders(isLoadMore = false) {
	if (!isLoadMore) {
		if (loading.value) return
		loading.value = true
		pageNum.value = 1
		hasMore.value = true
	} else {
		if (loadingMore.value || !hasMore.value) return
		loadingMore.value = true
	}

	try {
		const params = {
			pageNum: pageNum.value,
			pageSize: pageSize.value
		}
		if (currentTab.value !== 'all') {
			params.status = currentTab.value
		}
		if (searchKeyword.value) {
			params.keyword = searchKeyword.value.trim()
		}

		const res = await getPurchaseOrderList(params)

		if (res.code === 200 && res.data) {
			const records = res.data.records || []
			const total = res.data.total || 0

			const mappedOrders = records.map(item => ({
				id: item.id,
				orderNo: item.orderNo,
				status: String(item.status),
				productSummary: item.productSummary || '查看详情',
				itemCount: item.itemCount || 0,
				createTime: item.createTime,
				updateTime: item.updateTime
			}))

			if (isLoadMore) {
				orders.value = [...orders.value, ...mappedOrders]
			} else {
				orders.value = mappedOrders
			}

			hasMore.value = orders.value.length < total
			if (hasMore.value && !isLoadMore) {
				pageNum.value++
			}
		} else {
			if (!isLoadMore) orders.value = []
			hasMore.value = false
		}
	} catch (e) {
		console.error('获取采购单列表失败:', e)
		uni.showToast({ title: '网络错误', icon: 'none' })
	} finally {
		if (!isLoadMore) {
			loading.value = false
		} else {
			loadingMore.value = false
		}
	}
}

// 切换 Tab
function switchTab(value) {
	if (currentTab.value === value) return
	currentTab.value = value
	fetchOrders(false)
}

// 搜索
function onSearch() {
	fetchOrders(false)
}

// 清空搜索
function clearSearch() {
	searchKeyword.value = ''
	fetchOrders(false)
}

// 下拉刷新
function onRefresh() {
	isRefreshing.value = true
	Promise.all([fetchStatistics(), fetchOrders(false)]).finally(() => {
		isRefreshing.value = false
		uni.showToast({ title: '刷新成功', icon: 'success' })
	})
}

// 加载更多
function loadMore() {
	if (hasMore.value && !loadingMore.value && !loading.value) {
		fetchOrders(true)
	}
}

// 跳转详情
function goToDetail(item) {
	uni.navigateTo({
		url: `/pages/store/inquiry/purchase-detail?id=${item.id}&orderNo=${item.orderNo}`
	})
}

// 获取状态图标
function getStatusIcon(status) {
	const map = {
		'0': '/static/icon/daiqueren.png',
		'1': '/static/icon/peihuozhong.png',
		'2': '/static/icon/peihuowancheng.png',
		'3': '/static/icon/yunshuzhong.png',
		'4': '/static/icon/daiqiansh.png',
		'5': '/static/icon/caigouwancheng.png',
		'6': '/static/icon/caigouyichang.png'
	}
	return map[status] || '📋'
}

// 获取状态描述
function getStatusDesc(status) {
	const map = {
		'0': '等待供应商确认',
		'1': '供应商配货中',
		'2': '配货已完成',
		'3': '物流运输中',
		'4': '等待门店签收',
		'5': '采购已完成',
		'6': '异常处理中'
	}
	return map[status] || '处理中'
}

// 获取当前环节
function getCurrentNode(status) {
	const map = {
		'0': '待确认',
		'1': '配货中',
		'2': '配货完成',
		'3': '已发货',
		'4': '待收货',
		'5': '已完成',
		'6': '异常'
	}
	return map[status] || '处理中'
}

// 获取进度百分比
function getProgressPercent(status) {
	const map = {
		'0': 10,
		'1': 25,
		'2': 40,
		'3': 60,
		'4': 80,
		'5': 100,
		'6': 50
	}
	return map[status] || 0
}

// 获取状态样式
function getStatusStyle(status) {
	const styleMap = {
		'0': 'background-color: #fef3c7; color: #d97706;',
		'1': 'background-color: #dbeafe; color: #1e40af;',
		'2': 'background-color: #d1fae5; color: #065f46;',
		'3': 'background-color: #ffedd5; color: #9a3412;',
		'4': 'background-color: #e0e7ff; color: #3730a3;',
		'5': 'background-color: #dcfce7; color: #16a34a;',
		'6': 'background-color: #fee2e2; color: #dc2626;'
	}
	return styleMap[status] || 'background-color: #f3f4f6; color: #6b7280;'
}

// 格式化时间（兼容 iOS）
function parseDate(dateStr) {
	if (!dateStr) return null
	let str = dateStr
	if (str.includes('-')) {
		str = str.replace(/-/g, '/')
	}
	const date = new Date(str)
	return isNaN(date.getTime()) ? null : date
}

function formatTime(timeStr) {
	if (!timeStr) return ''
	const date = parseDate(timeStr)
	if (!date) return timeStr

	const now = new Date()
	const diff = now.getTime() - date.getTime()

	if (diff < 24 * 60 * 60 * 1000) {
		const hours = date.getHours().toString().padStart(2, '0')
		const minutes = date.getMinutes().toString().padStart(2, '0')
		return `${hours}:${minutes}`
	}
	if (diff < 48 * 60 * 60 * 1000) {
		return '昨天'
	}

	const month = (date.getMonth() + 1).toString().padStart(2, '0')
	const day = date.getDate().toString().padStart(2, '0')
	return `${month}-${day}`
}

onMounted(() => {
	if (tabBarRef.value) {
		tabBarRef.value.onPageShow()
	}
	fetchStatistics()
	fetchOrders(false)
})

function onPageShow() {
	if (tabBarRef.value) {
		tabBarRef.value.onPageShow()
	}
	fetchStatistics()
	fetchOrders(false)
}

onShow(onPageShow)
</script>

<style scoped>
.progress-page {
	height: 100vh;
	overflow: hidden;
	background-color: #f5f6f8;
	box-sizing: border-box;
	width: 100%;
	padding-bottom: 120rpx;
}

/* 搜索框 */
.search-section {
	padding: 20rpx 24rpx;
	background-color: #ffffff;
	box-sizing: border-box;
	width: 100%;
}

.search-input-wrap {
	display: flex;
	align-items: center;
	background-color: #f3f4f6;
	border-radius: 32rpx;
	padding: 0 24rpx;
	height: 72rpx;
	box-sizing: border-box;
	width: 100%;
}

.search-icon {
	width: 40rpx;
	height: 40rpx;
	margin-right: 12rpx;
	flex-shrink: 0;
}

.search-input {
	flex: 1;
	font-size: 28rpx;
	color: #1f2937;
	height: 72rpx;
	min-width: 0;
}

.clear-icon {
	font-size: 28rpx;
	color: #9ca3af;
	padding: 8rpx;
	flex-shrink: 0;
}

/* 采购进度概览卡片 */
.overview-card {
	margin: 20rpx 24rpx;
	background: linear-gradient(135deg, #1a365d 0%, #2c5282 100%);
	border-radius: 28rpx;
	padding: 28rpx;
	box-shadow: 0 8rpx 24rpx rgba(26, 54, 93, 0.25);
}

.overview-header {
	margin-bottom: 24rpx;
}

.overview-title {
	font-size: 32rpx;
	font-weight: bold;
	color: #ffffff;
	display: block;
	margin-bottom: 6rpx;
}

.overview-subtitle {
	font-size: 22rpx;
	color: rgba(255, 255, 255, 0.7);
}

.stats-grid {
	display: flex;
	gap: 20rpx;
}

.stat-cell {
	flex: 1;
	background-color: rgba(255, 255, 255, 0.12);
	border-radius: 20rpx;
	padding: 20rpx 16rpx;
	text-align: center;
}

.stat-number {
	font-size: 40rpx;
	font-weight: bold;
	color: #ffffff;
	display: block;
	margin-bottom: 8rpx;
}

.stat-label {
	font-size: 22rpx;
	color: rgba(255, 255, 255, 0.8);
	display: block;
	margin-bottom: 12rpx;
}

.stat-bar {
	height: 4rpx;
	border-radius: 2rpx;
	transition: width 0.3s ease;
}

/* Tab 筛选 */
.tabs-wrap {
	background-color: #ffffff;
	padding: 0 16rpx;
	border-bottom: 1rpx solid #f0f0f0;
}

.tabs-scroll {
	display: flex;
	white-space: nowrap;
}

.tab-item {
	display: inline-flex;
	align-items: center;
	gap: 8rpx;
	padding: 24rpx 24rpx;
	position: relative;
}

.tab-text {
	font-size: 28rpx;
	color: #6b7280;
	font-weight: 500;
}

.tab-count {
	font-size: 20rpx;
	color: #9ca3af;
	background-color: #f3f4f6;
	padding: 2rpx 10rpx;
	border-radius: 20rpx;
}

.tab-item.active .tab-text {
	color: #1a365d;
	font-weight: 600;
}

.tab-item.active .tab-count {
	background-color: #1a365d;
	color: #ffffff;
}

.tab-item.active::after {
	content: '';
	position: absolute;
	bottom: 0;
	left: 50%;
	transform: translateX(-50%);
	width: 48rpx;
	height: 4rpx;
	background-color: #1a365d;
	border-radius: 2rpx;
}

/* 采购单列表 */
.order-list {
	padding: 20rpx 24rpx;
	height: calc(100vh - 640rpx);
	box-sizing: border-box;
}

.empty-state {
	display: flex;
	flex-direction: column;
	align-items: center;
	justify-content: center;
	padding: 120rpx 0;
}

.empty-icon {
	width: 150rpx;
	height: 150rpx;
	margin-bottom: 24rpx;
	opacity: 0.6;
}

.empty-text {
	font-size: 28rpx;
	color: #9ca3af;
}

/* 采购单卡片 */
.order-card {
	background-color: #ffffff;
	border-radius: 24rpx;
	padding: 28rpx;
	margin-bottom: 20rpx;
	box-shadow: 0 2rpx 12rpx rgba(0, 0, 0, 0.04);
	transition: all 0.2s;
}

.order-card:active {
	transform: scale(0.98);
}

.card-header {
	display: flex;
	align-items: center;
	justify-content: space-between;
	margin-bottom: 20rpx;
}

.header-left {
	display: flex;
	align-items: center;
	gap: 16rpx;
	flex-wrap: wrap;
	flex: 1;
}

.order-no {
	font-size: 28rpx;
	font-weight: 600;
	color: #1f2937;
}

.status-tag {
	font-size: 22rpx;
	padding: 6rpx 16rpx;
	border-radius: 20rpx;
	font-weight: 500;
}

.header-right {
	display: flex;
	align-items: center;
}

.arrow-icon {
	font-size: 36rpx;
	color: #d1d5db;
}

/* 进度条 */
.card-progress {
	display: flex;
	align-items: center;
	gap: 16rpx;
	margin-bottom: 20rpx;
}

.progress-track {
	flex: 1;
	height: 8rpx;
	background-color: #f0f0f0;
	border-radius: 4rpx;
	overflow: hidden;
}

.progress-fill {
	height: 100%;
	background: linear-gradient(90deg, #1a365d, #2c5282);
	border-radius: 4rpx;
	transition: width 0.3s ease;
}

.progress-text {
	font-size: 24rpx;
	color: #6b7280;
	min-width: 70rpx;
	text-align: right;
}

/* 商品信息 */
.card-body {
	margin-bottom: 20rpx;
}

.goods-info {
	display: flex;
	align-items: center;
	justify-content: space-between;
	margin-bottom: 12rpx;
}

.goods-name {
	font-size: 26rpx;
	color: #374151;
	flex: 1;
	overflow: hidden;
	text-overflow: ellipsis;
	white-space: nowrap;
}

.goods-qty {
	font-size: 24rpx;
	color: #9ca3af;
	margin-left: 16rpx;
	flex-shrink: 0;
}

.supplier-info {
	display: flex;
	align-items: center;
	gap: 8rpx;
}

.supplier-name {
	font-size: 24rpx;
	color: #6b7280;
}

/* 底部信息 */
.card-footer {
	display: flex;
	align-items: center;
	justify-content: space-between;
	padding-top: 16rpx;
	border-top: 1rpx solid #f0f0f0;
}

.footer-left {
	display: flex;
	align-items: center;
	gap: 8rpx;
}

.node-icon {
	width: 40rpx;
	height: 40rpx;
}

.current-node {
	font-size: 24rpx;
	color: #374151;
}

.update-time {
	font-size: 22rpx;
	color: #9ca3af;
}

/* 加载更多 */
.load-more-tip {
	text-align: center;
	padding: 24rpx 0;
	font-size: 24rpx;
	color: #9ca3af;
}
</style>