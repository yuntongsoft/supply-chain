<template>
	<view class="progress-page">
		<!-- 顶部：搜索 + 概览 + 筛选 -->
		<view class="top-panel">
			<view class="search-section">
				<view class="search-input-wrap">
					<image class="search-icon" src="/static/icon/search.png" mode="aspectFit"></image>
					<input class="search-input" v-model="searchKeyword" placeholder="请输入采购单号" confirm-type="search"
						@confirm="onSearch" />
					<image v-if="searchKeyword" class="clear-icon" src="/static/icon/close.png" mode="aspectFit" @tap="clearSearch" />
				</view>
			</view>

			<!-- 采购进度概览 -->
			<view class="stats-row">
				<template v-for="(stat, idx) in statsData" :key="stat.label">
					<view class="stat">
						<text class="stat-num" :class="stat.count ? stat.tone : 'zero'">{{ stat.count }}</text>
						<text class="stat-label">{{ stat.label }}</text>
					</view>
					<view v-if="idx < statsData.length - 1" class="stat-line"></view>
				</template>
			</view>

			<!-- Tab 筛选 -->
			<view class="tabs-wrap">
				<view class="tabs-shell">
					<scroll-view class="tabs-scroll" scroll-x enhanced show-scrollbar="false">
						<view class="tabs-inner">
							<view v-for="tab in orderTabs" :key="tab.value" class="tab-item"
								:class="{ active: currentTab === tab.value }" @tap="switchTab(tab.value)">
								<text class="tab-text">{{ tab.label }}</text>
							</view>
						</view>
					</scroll-view>
				</view>
			</view>
		</view>

		<!-- 采购单列表 -->
		<scroll-view class="order-list" scroll-y refresher-enabled :refresher-triggered="isRefreshing"
			@refresherrefresh="onRefresh" @scrolltolower="loadMore" :lower-threshold="100">

			<!-- 空状态 -->
			<EmptyState v-if="filteredOrders.length === 0 && !loading" title="暂无采购单据" />

			<!-- 采购单卡片 -->
			<view v-for="item in filteredOrders" :key="item.id" class="order-card" @tap="goToDetail(item)">
				<!-- 头部信息 -->
				<view class="card-header">
					<text class="order-no">{{ item.orderNo }}</text>
					<view class="sc-arrow"></view>
				</view>

				<!-- 商品 + 进度 -->
				<view class="card-body">
					<view class="goods-info">
						<text class="goods-name">{{ item.productSummary || '查看详情' }}</text>
						<text class="goods-qty">{{ item.itemCount || 0 }} 项商品</text>
					</view>
					<view class="card-progress">
						<view class="progress-track">
							<view class="progress-fill" :class="getProgressClass(item.status)"
								:style="{ width: getProgressPercent(item.status) + '%' }"></view>
						</view>
						<text class="progress-text" :class="getProgressClass(item.status)">
							{{ getProgressPercent(item.status) }}%
						</text>
					</view>
				</view>

				<!-- 底部信息 -->
				<view class="card-footer">
					<view class="footer-left">
						<image class="node-icon" :src="getStatusIcon(item.status)" mode="aspectFit"></image>
						<text class="current-node" :class="getProgressClass(item.status)">{{ getCurrentNode(item.status) }}</text>
					</view>
					<text class="update-time">更新 {{ getDisplayTime(item) }}</text>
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
import EmptyState from '../../../components/EmptyState.vue'
import { getPurchaseOrderList, getPurchaseOrderStatistics } from '../../../utils/store-api'
import { getDictItems } from '../../../utils/dict'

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
		{ label: '进行中', count: statistics.value.inProgress || 0, tone: 'ongoing' },
		{ label: '已完成', count: statistics.value.completed || 0, tone: 'completed' },
		{ label: '异常', count: statistics.value.exception || 0, tone: 'exception' }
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
		// request 层已弹后端 msg，这里只兜本地异常
		if (!e || !e.code) uni.showToast({ title: '网络错误', icon: 'none' })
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
		'0': '/static/icon/daiqueren_blue.png',
		'1': '/static/icon/peihuozhong_blue.png',
		'2': '/static/icon/peihuowancheng_blue.png',
		'3': '/static/icon/yunshuzhong_blue.png',
		'4': '/static/icon/daiqiansh_blue.png',
		'5': '/static/icon/caigouwancheng_green.png',
		'6': '/static/icon/caigouyichang_red.png',
		'7': '/static/icon/caigouwancheng_blue.png',
		'8': '/static/icon/caigouyichang_red.png'
	}
	return map[status] || '/static/icon/daiqueren_blue.png'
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
		'6': '异常',
		'7': '部分收货',
		'8': '部分异常'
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
		'6': 50,
		'7': 90,
		'8': 50
	}
	return map[status] || 0
}

// 进度配色：完成绿、异常红，其余品牌蓝
function getProgressClass(status) {
	if (status === '5') return 'done'
	if (status === '6' || status === '8') return 'exception'
	return ''
}

// 底部时间取最近更新时间，缺失时退回创建时间
function getDisplayTime(item) {
	return formatTime(item.updateTime || item.createTime)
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
	display: flex;
	flex-direction: column;
	height: 100vh;
	overflow: hidden;
	background-color: #f5f6f8;
	box-sizing: border-box;
	width: 100%;
	padding-bottom: calc(120rpx + env(safe-area-inset-bottom));
}

/* 顶部面板：搜索 + 概览 + 筛选 */
.top-panel {
	flex-shrink: 0;
	background: #ffffff;
	border-radius: 0 0 28rpx 28rpx;
	box-shadow: 0 6rpx 20rpx rgba(17, 24, 39, 0.04);
	padding-bottom: 18rpx;
}

/* 搜索框 */
.search-section {
	padding: 16rpx 24rpx 8rpx;
	box-sizing: border-box;
	width: 100%;
}

.search-input-wrap {
	display: flex;
	align-items: center;
	background-color: #f2f4f8;
	border-radius: 999rpx;
	padding: 0 24rpx;
	height: 72rpx;
	box-sizing: border-box;
	width: 100%;
}

.search-icon {
	width: 34rpx;
	height: 34rpx;
	margin-right: 12rpx;
	flex-shrink: 0;
	opacity: 0.45;
}

.search-input {
	flex: 1;
	font-size: 25rpx;
	color: #1f2937;
	height: 72rpx;
	min-width: 0;
}

.clear-icon {
	width: 26rpx;
	height: 26rpx;
	padding: 8rpx;
	flex-shrink: 0;
}

/* 采购进度概览 */
.stats-row {
	display: flex;
	align-items: center;
	margin: 4rpx 24rpx 0;
	padding: 12rpx 0 18rpx;
}

.stat {
	flex: 1;
	display: flex;
	flex-direction: column;
	align-items: center;
}

.stat-num {
	font-size: 42rpx;
	font-weight: 700;
	color: #1f2937;
	line-height: 1.1;
	font-variant-numeric: tabular-nums;
}

.stat-num.ongoing {
	color: #3b5bdb;
}

.stat-num.completed {
	color: #0e9f6e;
}

.stat-num.exception {
	color: #e5484d;
}

.stat-num.zero {
	color: #c2c9d4;
}

.stat-label {
	font-size: 22rpx;
	color: #8a94a6;
	margin-top: 8rpx;
}

.stat-line {
	width: 1rpx;
	height: 44rpx;
	background: #eef0f4;
	flex-shrink: 0;
}

/* Tab 筛选（胶囊滚动） */
.tabs-wrap {
	padding: 0 24rpx;
}

.tabs-shell {
	background: #f2f4f8;
	border-radius: 999rpx;
	padding: 6rpx;
}

.tabs-scroll {
	white-space: nowrap;
}

.tabs-scroll ::-webkit-scrollbar {
	display: none;
	width: 0;
	height: 0;
}

.tabs-inner {
	display: inline-flex;
	gap: 6rpx;
}

.tab-item {
	flex-shrink: 0;
	padding: 11rpx 24rpx;
	border-radius: 999rpx;
	background: transparent;
	transition: all 0.15s ease;
}

.tab-text {
	font-size: 24rpx;
	color: #6b7280;
	white-space: nowrap;
}

.tab-item.active {
	background: #ffffff;
	box-shadow: 0 2rpx 8rpx rgba(17, 24, 39, 0.10);
}

.tab-item.active .tab-text {
	color: #3b5bdb;
	font-weight: 600;
}

/* 采购单列表 */
.order-list {
	flex: 1;
	min-height: 0;
	padding: 20rpx 0 40rpx;
	box-sizing: border-box;
}

.order-card {
	background-color: #ffffff;
	border-radius: 24rpx;
	margin: 0 24rpx 20rpx;
	overflow: hidden;
	box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.05);
	transition: transform 0.2s;
}

.order-card:active {
	transform: scale(0.98);
}

.card-header {
	display: flex;
	align-items: center;
	justify-content: space-between;
	gap: 16rpx;
	padding: 24rpx 26rpx 18rpx;
	border-bottom: 1rpx solid #f5f6f9;
}

.order-no {
	flex: 1;
	min-width: 0;
	font-size: 27rpx;
	font-weight: 600;
	color: #1f2937;
	letter-spacing: 0.5rpx;
	overflow: hidden;
	text-overflow: ellipsis;
	white-space: nowrap;
}

/* 商品 + 进度 */
.card-body {
	padding: 18rpx 26rpx;
}

.goods-info {
	display: flex;
	align-items: center;
	justify-content: space-between;
	gap: 16rpx;
}

.goods-name {
	flex: 1;
	min-width: 0;
	font-size: 26rpx;
	font-weight: 500;
	color: #1f2937;
	line-height: 1.4;
	overflow: hidden;
	text-overflow: ellipsis;
	white-space: nowrap;
}

.goods-qty {
	flex-shrink: 0;
	font-size: 21rpx;
	color: #9aa3b2;
}

.card-progress {
	display: flex;
	align-items: center;
	gap: 14rpx;
	margin-top: 16rpx;
}

.progress-track {
	flex: 1;
	height: 10rpx;
	background-color: #eef1f6;
	border-radius: 999rpx;
	overflow: hidden;
}

.progress-fill {
	height: 100%;
	background: linear-gradient(90deg, #6d8bfb, #3b5bdb);
	border-radius: 999rpx;
	transition: width 0.3s ease;
}

.progress-fill.done {
	background: linear-gradient(90deg, #34d399, #0e9f6e);
}

.progress-fill.exception {
	background: linear-gradient(90deg, #fb8a8a, #e5484d);
}

.progress-text {
	min-width: 64rpx;
	text-align: right;
	font-size: 23rpx;
	font-weight: 600;
	color: #3b5bdb;
	font-variant-numeric: tabular-nums;
}

.progress-text.done {
	color: #0e9f6e;
}

.progress-text.exception {
	color: #e5484d;
}

/* 底部信息 */
.card-footer {
	display: flex;
	align-items: center;
	justify-content: space-between;
	gap: 16rpx;
	padding: 14rpx 26rpx 18rpx;
	background: #fbfcfd;
	border-top: 1rpx solid #f5f6f9;
}

.footer-left {
	display: flex;
	align-items: center;
	gap: 8rpx;
	min-width: 0;
}

.node-icon {
	width: 32rpx;
	height: 32rpx;
	flex-shrink: 0;
}

.current-node {
	font-size: 23rpx;
	color: #3b5bdb;
	font-weight: 500;
}

.current-node.done {
	color: #0e9f6e;
}

.current-node.exception {
	color: #e5484d;
}

.update-time {
	flex-shrink: 0;
	font-size: 21rpx;
	color: #9aa3b2;
}

/* 加载更多 */
.load-more-tip {
	text-align: center;
	padding: 32rpx 0;
	font-size: 24rpx;
	color: #9aa3b2;
}
</style>