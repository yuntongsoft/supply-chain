<template>
	<view class="store-home">
		<!-- 顶部门店信息 -->
		<view class="header-section">
			<view class="store-info-wrap">
				<view class="store-avatar">{{ currentStore.charAt(0) || '店' }}</view>
				<view class="store-info">
					<text class="store-name">{{ currentStore }}</text>
				</view>
			</view>
		</view>

		<!-- 快捷入口：新建要货单 -->
		<view class="quick-action" @tap="switchToNewOrder">
			<view class="action-content">
				<text class="action-title">新建要货单</text>
				<text class="action-desc">快速提报门店物资需求</text>
			</view>
			<view class="action-icon">
				<text>＋</text>
			</view>
		</view>

		<!-- 最近要货列表 -->
		<view class="orders-section">
			<view class="section-header">
				<text class="section-title">最近要货</text>
				<view class="filter-tabs">
					<text v-for="tab in statusTabs" :key="tab.value" class="tab-item"
						:class="{ active: currentStatus === tab.value }"
						@tap="changeStatus(tab.value)">{{ tab.label }}</text>
				</view>
			</view>

			<!-- 订单列表（支持滚动加载更多） -->
			<scroll-view 
				class="orders-list" 
				:style="{ height: scrollViewHeight + 'px' }"
				scroll-y 
				:scroll-with-animation="true"
				refresher-enabled 
				:refresher-triggered="isRefreshing"
				@refresherrefresh="onRefresh" 
				@scrolltolower="loadMore"
				:lower-threshold="100">
				<view v-for="order in filteredOrders" :key="order.id" class="order-card"
					@tap="viewOrderProgress(order)">
					<view class="card-left">
						<view class="goods-icon-wrap" :style="getGoodsCountStyle(order)">
							<text class="goods-count">{{ order.itemsCount }}</text>
							<text class="goods-unit">项</text>
						</view>
						<view class="order-info">
							<text class="order-summary">{{ order.summary }}</text>
							<text class="order-no">单号: {{ order.orderNo }}</text>
							<text class="order-time">提交时间: {{ order.createTime }}</text>
						</view>
					</view>
					<view class="card-right">
						<view class="status-badge" :style="getStatusBadgeStyle(order.status)">
							{{ order.statusLabel }}
						</view>
						<text
							class="total-qty">{{ order.totalQty }}{{ getDictLabelStr('product_unit', order.unit) }}</text>
						<text v-if="order.status === 'rejected'" class="reject-hint"
							@tap.stop="showRejectReason(order)">查看原因</text>
					</view>
				</view>

				<!-- 加载更多提示 -->
				<view v-if="loadingMore" class="load-more-tip">
					<text>加载中...</text>
				</view>
				<view v-else-if="!hasMore && filteredOrders.length > 0" class="load-more-tip">
					<text>没有更多数据了</text>
				</view>

				<!-- 空状态 -->
				<view v-if="filteredOrders.length === 0 && !loading && !loadingMore" class="empty-state">
					<image class="empty-icon" src="/static/icon/empty.png" mode="aspectFill"></image>
					<text class="empty-text">暂无要货记录</text>
				</view>
				
				<!-- 底部占位，避免被 TabBar 遮挡 -->
				<view class="bottom-placeholder"></view>
			</scroll-view>
		</view>

		<!-- 底部悬浮按钮（新建） -->
		<view class="fab-btn" @tap="switchToNewOrder">
			<text>＋</text>
		</view>

		<!-- 自定义 TabBar -->
		<CustomTabBar ref="tabBarRef" />
	</view>
</template>

<script setup>
	import {
		ref,
		computed,
		onMounted,
		watch,
		nextTick
	} from 'vue'
	import {
		onShow
	} from '@dcloudio/uni-app'
	import CustomTabBar from '../../../components/CustomTabBar.vue'
	import {
		getStoreInfo,
		getPurchaseRequestList
	} from '../../../utils/store-api'
	import {
		getDictLabel,
		getDictItems
	} from '../../../utils/dict'

	const tabBarRef = ref(null)
	const currentStore = ref('门店')
	const currentStatus = ref('all')
	const isRefreshing = ref(false)
	const loading = ref(false)
	const loadingMore = ref(false)
	const orders = ref([])
	const pageNum = ref(1)
	const pageSize = 6
	const total = ref(0)
	const scrollViewHeight = ref(0)

	const hasMore = computed(() => orders.value.length < total.value)

	// 状态筛选选项
	const allStatusItems = getDictItems('purchase_request_status')
	const statusTabs = [{
			value: 'all',
			label: '全部'
		},
		...allStatusItems.slice(0, 3).map(item => ({
			value: item.itemValue,
			label: item.itemLabel
		}))
	]

	const filteredOrders = computed(() => {
		if (currentStatus.value === 'all') return orders.value
		return orders.value.filter(o => String(o.status) === currentStatus.value)
	})
	function getGoodsCountStyle(order) {
		// 根据商品数量显示不同颜色
		if (order.itemsCount <= 3) {
			return 'background-color: #dbeafe; color: #2563eb;'  // 少：蓝色
		} else if (order.itemsCount <= 6) {
			return 'background-color: #fed7aa; color: #ea580c;'  // 中：橙色
		} else {
			return 'background-color: #fce7f3; color: #db2777;'  // 多：粉色
		}
	}
	// 监听筛选变化，重置列表并重新加载
	watch(currentStatus, () => {
		resetAndRefresh()
	})

	function getDictLabelStr(categoryCode, value) {
		return getDictLabel(categoryCode, value, value)
	}

	// 计算 scroll-view 高度
	function calcScrollViewHeight() {
		return new Promise((resolve) => {
			// 获取系统信息
			const systemInfo = uni.getSystemInfoSync()
			const windowHeight = systemInfo.windowHeight
			
			// 使用 createSelectorQuery 获取各元素实际高度
			const query = uni.createSelectorQuery()
			
			// 获取顶部区域高度
			query.select('.header-section').boundingClientRect()
			query.select('.quick-action').boundingClientRect()
			query.select('.section-header').boundingClientRect()
			
			query.exec((res) => {
				const headerHeight = res[0]?.height || 0
				const quickActionHeight = res[1]?.height || 0
				const sectionHeaderHeight = res[2]?.height || 0
				
				// 获取 TabBar 高度（CustomTabBar 通常是 100rpx = 50px）
				let tabBarHeight = 60
				
				// #ifdef MP-WEIXIN
				// 微信小程序可以尝试获取 CustomTabBar 的实际高度
				const tabBarQuery = uni.createSelectorQuery()
				tabBarQuery.select('.custom-tabbar').boundingClientRect()
				tabBarQuery.exec((tabBarRes) => {
					if (tabBarRes[0]?.height) {
						tabBarHeight = tabBarRes[0].height
					}
				})
				// #endif
				
				// 计算可用高度：窗口高度 - 顶部区域 - 快捷入口 - 标题栏 - TabBar高度 - 缓冲边距
				let height = windowHeight - headerHeight - quickActionHeight - sectionHeaderHeight - tabBarHeight - 20
				
				scrollViewHeight.value = Math.max(height, 300) // 最小高度 300px
				resolve(scrollViewHeight.value)
			})
		})
	}

	async function fetchStoreInfo() {
		try {
			const res = await getStoreInfo()
			if (res.code === 200 && res.data) {
				currentStore.value = res.data.storeName || '门店'
			}
		} catch (e) {
			console.error('获取门店信息失败', e)
		}
	}

	async function fetchOrders(isLoadMore = false) {
		if (!isLoadMore) {
			if (loading.value) return
			loading.value = true
			pageNum.value = 1
			orders.value = []
		} else {
			if (loadingMore.value || !hasMore.value) return
			loadingMore.value = true
		}

		try {
			// 构建请求参数
			const params = {
				pageNum: pageNum.value,
				pageSize: pageSize,
			}
			// 只有非 'all' 时才添加 status 参数
			if (currentStatus.value !== 'all') {
				params.status = currentStatus.value
			}
			
			const res = await getPurchaseRequestList(params)
			
			if (res.code === 200 && res.data) {
				const records = res.data.records || []
				total.value = res.data.total || 0

				const mappedOrders = records.map(item => {
					let totalQty = 0
					let firstUnit = ''
					let itemsCount = item.items?.length || 0  // 添加商品种类数量
	
					if (item.items && item.items.length > 0) {
						totalQty = item.items.reduce((sum, detail) => {
							return sum + (parseFloat(detail.quantity) || 0)
						}, 0)
						firstUnit = item.items[0].unit || '件'
					}
	
					return {
						id: item.id,
						orderNo: item.requestNo,
						summary: item.items && item.items.length > 0 ? item.items[0].productName + ' 等' + item
							.items.length + '项' : '查看详情',
						createTime: formatTime(item.createTime),
						status: item.status,
						statusLabel: getDictLabelStr('audit_status', item.status),
						totalQty: totalQty,
						unit: firstUnit,
						rejectReason: item.rejectReason || '',
						itemsCount: itemsCount  // 添加商品种类数量
					}
				})

				if (isLoadMore) {
					orders.value = [...orders.value, ...mappedOrders]
				} else {
					orders.value = mappedOrders
				}
			}
		} catch (e) {
			console.error('获取订单失败', e)
			uni.showToast({
				title: '加载失败',
				icon: 'none'
			})
		} finally {
			if (!isLoadMore) {
				loading.value = false
			} else {
				loadingMore.value = false
			}
		}
	}

	function loadMore() {
		if (hasMore.value && !loadingMore.value && !loading.value) {
			pageNum.value++
			fetchOrders(true)
		}
	}

	function resetAndRefresh() {
		if (loading.value) return
		pageNum.value = 1
		total.value = 0
		fetchOrders(false)
	}

	function formatTime(timeStr) {
		if (!timeStr) return ''
		
		// 将 "yyyy-MM-dd HH:mm:ss" 格式转换为 iOS 支持的格式
		let dateStr = timeStr
		// 将 "2026-06-06 13:56:16" 转换为 "2026/06/06 13:56:16"
		if (timeStr.includes('-')) {
			dateStr = timeStr.replace(/-/g, '/')
		}
		
		const date = new Date(dateStr)
		
		// 检查日期是否有效
		if (isNaN(date.getTime())) {
			console.error('无效日期格式:', timeStr)
			return timeStr
		}
		
		const now = new Date()
		const diff = now.getTime() - date.getTime()
	
		if (diff < 24 * 60 * 60 * 1000) {
			const hours = date.getHours().toString().padStart(2, '0')
			const minutes = date.getMinutes().toString().padStart(2, '0')
			return `今天 ${hours}:${minutes}`
		}
		if (diff < 48 * 60 * 60 * 1000) {
			const hours = date.getHours().toString().padStart(2, '0')
			const minutes = date.getMinutes().toString().padStart(2, '0')
			return `昨天 ${hours}:${minutes}`
		}
	
		const month = (date.getMonth() + 1).toString().padStart(2, '0')
		const day = date.getDate().toString().padStart(2, '0')
		return `${month}-${day}`
	}
	
	function changeStatus(value) {
		if (currentStatus.value === value) return
		currentStatus.value = value
	}

	function onRefresh() {
		isRefreshing.value = true
		Promise.all([fetchStoreInfo(), fetchOrders(false)]).finally(() => {
			isRefreshing.value = false
			uni.showToast({
				title: '刷新成功',
				icon: 'success'
			})
		})
	}

	function switchToNewOrder() {
		uni.navigateTo({
			url: '/pages/store/inquiry/new'
		})
	}

	function viewOrderProgress(order) {
		uni.navigateTo({
			url: `/pages/store/inquiry/detail?id=${order.id}&requestNo=${order.orderNo}`
		})
	}

	function showRejectReason(order) {
		uni.showModal({
			title: '驳回原因',
			content: order.rejectReason || '暂无驳回原因',
			showCancel: false,
			confirmColor: '#1a365d'
		})
	}

	function getCategoryStyle(category) {
		return 'background-color: #dbeafe; color: #2563eb;'
	}

	function getCategoryIcon(category) {
		return '📦'
	}

	function getStatusBadgeStyle(status) {
		const styleMap = {
			'0': 'background-color: #fef3c7; color: #d97706;',
			'1': 'background-color: #dcfce7; color: #16a34a;',
			'2': 'background-color: #fee2e2; color: #dc2626;'
		}
		return styleMap[status] || 'background-color: #f3f4f6; color: #6b7280;'
	}

	onMounted(async () => {
		if (tabBarRef.value) {
			tabBarRef.value.onPageShow()
		}
		await fetchStoreInfo()
		await fetchOrders(false)
		// 等待 DOM 渲染完成后计算高度
		await nextTick()
		await calcScrollViewHeight()
	})

	function onPageShow() {
		if (tabBarRef.value) {
			tabBarRef.value.onPageShow()
		}
		resetAndRefresh()
		// 页面显示时重新计算高度
		nextTick(() => {
			calcScrollViewHeight()
		})
	}

	onShow(onPageShow)
</script>

<style scoped>
	/* 外层容器固定高度，禁止滚动 */
	.store-home {
		height: 100vh;
		display: flex;
		flex-direction: column;
		background-color: #f9fafb;
		width: 100%;
		overflow: hidden;
	}

	/* 顶部门店信息 - 固定不滚动 */
	.header-section {
		background: linear-gradient(135deg, #1a365d 0%, #2c5282 100%);
		padding: 24rpx;
		display: flex;
		align-items: center;
		justify-content: space-between;
		box-sizing: border-box;
		width: 100%;
		flex-shrink: 0;
	}

	.store-info-wrap {
		display: flex;
		align-items: center;
		gap: 16rpx;
	}

	.store-avatar {
		width: 64rpx;
		height: 64rpx;
		border-radius: 32rpx;
		background-color: rgba(255, 255, 255, 0.2);
		display: flex;
		align-items: center;
		justify-content: center;
		font-size: 28rpx;
		color: #ffffff;
		font-weight: bold;
		flex-shrink: 0;
	}

	.store-info {
		display: flex;
		flex-direction: column;
	}

	.store-name {
		font-size: 32rpx;
		font-weight: bold;
		color: #ffffff;
	}

	/* 快捷操作 - 固定不滚动 */
	.quick-action {
		margin: 24rpx;
		background: linear-gradient(135deg, #3b82f6 0%, #1d4ed8 100%);
		border-radius: 24rpx;
		padding: 32rpx;
		display: flex;
		justify-content: space-between;
		align-items: center;
		box-shadow: 0 8rpx 24rpx rgba(59, 130, 246, 0.3);
		box-sizing: border-box;
		flex-shrink: 0;
	}

	.action-content {
		display: flex;
		flex-direction: column;
		gap: 8rpx;
		flex: 1;
		min-width: 0;
	}

	.action-title {
		font-size: 32rpx;
		font-weight: bold;
		color: #ffffff;
	}

	.action-desc {
		font-size: 24rpx;
		color: rgba(255, 255, 255, 0.8);
	}

	.action-icon {
		width: 80rpx;
		height: 80rpx;
		border-radius: 40rpx;
		background-color: rgba(255, 255, 255, 0.2);
		display: flex;
		align-items: center;
		justify-content: center;
		font-size: 48rpx;
		color: #ffffff;
		flex-shrink: 0;
	}

	/* 订单区域 - 占据剩余空间，内部滚动 */
	.orders-section {
		flex: 1;
		display: flex;
		flex-direction: column;
		padding: 0 24rpx;
		box-sizing: border-box;
		min-height: 0;
		overflow: hidden;
	}

	.section-header {
		display: flex;
		justify-content: space-between;
		align-items: center;
		margin-bottom: 20rpx;
		padding-top: 8rpx;
		flex-shrink: 0;
	}

	.section-title {
		font-size: 32rpx;
		font-weight: bold;
		color: #1f2937;
	}

	.filter-tabs {
		display: flex;
		gap: 16rpx;
	}

	.tab-item {
		font-size: 24rpx;
		color: #9ca3af;
		padding: 8rpx 20rpx;
		border-radius: 20rpx;
		background-color: #f3f4f6;
		flex-shrink: 0;
	}

	.tab-item.active {
		background-color: #1a365d;
		color: #ffffff;
	}

	/* 滚动列表 - 动态高度 */
	.orders-list {
		width: 100%;
	}

	.load-more-tip {
		text-align: center;
		font-size: 24rpx;
		color: #9ca3af;
		padding: 24rpx 0;
	}

	.order-card {
		background-color: #ffffff;
		border-radius: 24rpx;
		padding: 28rpx;
		margin-bottom: 20rpx;
		display: flex;
		justify-content: space-between;
		box-shadow: 0 2rpx 8rpx rgba(0, 0, 0, 0.04);
		border: 1rpx solid #f3f4f6;
		box-sizing: border-box;
	}

	.card-left {
		display: flex;
		gap: 20rpx;
		flex: 1;
		min-width: 0;
	}

	.goods-icon-wrap {
		width: 80rpx;
		height: 80rpx;
		border-radius: 16rpx;
		display: flex;
		flex-direction: column;
		align-items: center;
		justify-content: center;
		flex-shrink: 0;
	}
	
	.goods-count {
		font-size: 32rpx;
		font-weight: bold;
		line-height: 1;
	}
	
	.goods-unit {
		font-size: 20rpx;
		margin-top: 4rpx;
	}

	.order-info {
		display: flex;
		flex-direction: column;
		gap: 8rpx;
		flex: 1;
		min-width: 0;
	}

	.order-summary {
		font-size: 28rpx;
		font-weight: bold;
		color: #1f2937;
		overflow: hidden;
		text-overflow: ellipsis;
		white-space: nowrap;
	}

	.order-no {
		font-size: 22rpx;
		color: #9ca3af;
	}

	.order-time {
		font-size: 20rpx;
		color: #d1d5db;
	}

	.card-right {
		display: flex;
		flex-direction: column;
		align-items: flex-end;
		gap: 12rpx;
		flex-shrink: 0;
	}

	.status-badge {
		font-size: 20rpx;
		padding: 6rpx 16rpx;
		border-radius: 16rpx;
		font-weight: bold;
	}

	.total-qty {
		font-size: 28rpx;
		font-weight: bold;
		color: #1f2937;
	}

	.reject-hint {
		font-size: 20rpx;
		color: #ef4444;
		text-decoration: underline;
	}

	/* 空状态 */
	.empty-state {
		display: flex;
		flex-direction: column;
		align-items: center;
		padding: 160rpx 0;
	}

	.empty-icon {
		width: 150rpx;
		height: 150rpx;
		margin-bottom: 24rpx;
	}

	.empty-text {
		font-size: 28rpx;
		color: #9ca3af;
	}

	/* 底部占位，避免被 TabBar 遮挡 */
	.bottom-placeholder {
		height: 120rpx;
	}

	/* 底部悬浮按钮 */
	.fab-btn {
		position: fixed;
		bottom: 180rpx;
		right: 40rpx;
		width: 100rpx;
		height: 100rpx;
		border-radius: 50rpx;
		background: linear-gradient(135deg, #3b82f6 0%, #1d4ed8 100%);
		color: #ffffff;
		font-size: 56rpx;
		display: flex;
		align-items: center;
		justify-content: center;
		box-shadow: 0 8rpx 24rpx rgba(59, 130, 246, 0.4);
		z-index: 100;
	}
</style>