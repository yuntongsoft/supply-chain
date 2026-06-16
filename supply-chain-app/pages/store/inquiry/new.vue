<template>
	<view class="new-order-page">
		<!-- 期望到货时间 -->
		<view class="form-item">
			<view class="form-label">期望到货时间</view>
			<picker mode="date" :value="formData.expectedArrivalTime" @change="onDateChange">
				<view class="form-input">
					<text :class="{ placeholder: !formData.expectedArrivalTime }">
						{{ formData.expectedArrivalTime || '请选择日期' }}
					</text>
					<text class="arrow">›</text>
				</view>
			</picker>
		</view>

		<!-- 紧急程度 -->
		<view class="form-item">
			<view class="form-label">紧急程度</view>
			<picker :value="urgentIndex" :range="urgentLevels.map(item => item.label)" @change="onUrgentChange">
				<view class="form-input">
					<text :class="{ placeholder: urgentIndex === 0 }">{{ urgentLevels[urgentIndex].label }}</text>
					<text class="arrow">›</text>
				</view>
			</picker>
		</view>

		<!-- 备注 -->
		<view class="form-item">
			<view class="form-label">备注</view>
			<textarea class="form-textarea" v-model="formData.remark" placeholder="选填，可填写特殊说明"
				placeholder-class="input-placeholder" :maxlength="500" auto-height />
		</view>

		<!-- 分类筛选 -->
		<scroll-view class="category-scroll" scroll-x enhanced show-scrollbar="false">
			<view v-for="cat in categories" :key="cat.id" class="category-tag"
				:class="{ active: selectedCategory === cat.id }" @tap="selectCategory(cat.id)">
				{{ cat.categoryName }}
			</view>
		</scroll-view>

		<!-- 商品列表 -->
		<scroll-view class="goods-list" scroll-y @scrolltolower="loadMore" :enhanced="true" :show-scrollbar="false"
			:lower-threshold="100">
			<view v-if="filteredGoods.length === 0 && !loading" class="empty-state">
				<image class="empty-icon" src="/static/icon/empty.png" mode="aspectFill"></image>
				<text class="empty-text">暂无可选商品</text>
			</view>
			<view v-for="goods in filteredGoods" :key="goods.id" class="goods-card">
				<image class="goods-img" :src="goods.image || '/static/icon/goods.png'" mode="aspectFill"></image>
				<view class="goods-info">
					<text class="goods-name">{{ goods.productName }}</text>
					<text class="goods-spec">规格: {{ goods.specification || '-' }}</text>
					<view class="goods-bottom">
						<text class="goods-unit">单位: {{ getUnitLabel(goods.unit) || '-' }}</text>
						<view class="qty-control">
							<button class="qty-btn" :disabled="getCartQty(goods.id) <= 0"
								@tap="decreaseQty(goods)">−</button>
							<input class="qty-input" type="number" :value="getCartQty(goods.id)"
								@input="onQtyInput($event, goods)" />
							<button class="qty-btn plus" @tap="increaseQty(goods)">＋</button>
						</view>
					</view>
				</view>
			</view>
			<view v-if="loadingMore" class="load-more-tip">
				<text>加载中...</text>
			</view>
			<view v-if="!hasMore && filteredGoods.length > 0 && !loading" class="load-more-tip">
				<text>没有更多商品了</text>
			</view>
		</scroll-view>

		<!-- 底部操作栏 -->
		<view class="bottom-bar">
			<view class="cart-summary">
				<view class="summary-left">
					<text class="summary-text">已选 <text class="cart-count">{{ cartTotal }}</text> 种商品</text>
					<text class="cart-total-qty">共 {{ cartTotalQty }} 件</text>
				</view>
				<text class="clear-btn" @tap="clearCart">清空</text>
			</view>
			<button class="btn-submit" @tap="submitOrder" :disabled="cartTotal === 0">提交审核</button>
		</view>
	</view>
</template>

<script setup>
	import {
		ref,
		computed,
		onMounted
	} from 'vue'
	import {
		getProductList,
		getProductCategories,
		createPurchaseRequest
	} from '../../../utils/store-api'
	import {
		getDictLabel,
		getDictItems
	} from '../../../utils/dict'

	const loading = ref(false)
	const loadingMore = ref(false)
	const hasMore = ref(true)
	const currentPage = ref(1)
	const pageSize = 20

	const selectedCategory = ref(1)
	const categories = ref([{
		id: 1,
		categoryName: '全部'
	}])

	const urgentLevels = getDictItems('urgency_level').map(item => ({
		value: item.itemValue,
		label: item.itemLabel
	}))

	const urgentIndex = ref(0)

	const formData = ref({
		expectedArrivalTime: '',
		remark: ''
	})

	const allGoods = ref([])
	const cart = ref({})

	// 计算属性
	const filteredGoods = computed(() => {
		if (selectedCategory.value === 1) return allGoods.value
		return allGoods.value.filter(g => g.categoryId === selectedCategory.value)
	})

	const cartTotal = computed(() => {
		return Object.keys(cart.value).length
	})

	const cartTotalQty = computed(() => {
		return Object.values(cart.value).reduce((sum, qty) => sum + qty, 0)
	})

	// 获取单位标签
	function getUnitLabel(unitCode) {
		return getDictLabel('product_unit', unitCode, unitCode)
	}

	// 获取分类列表
	async function fetchCategories() {
		try {
			const res = await getProductCategories()
			if (res.code === 200 && res.data) {
				// 确保有"全部"选项
				const allOption = {
					id: 1,
					categoryName: '全部'
				}
				categories.value = [allOption, ...res.data.filter(c => c.id !== 1)]
			}
		} catch (e) {
			console.error('获取分类失败', e)
		}
	}

	// 获取商品列表
	async function fetchGoods(isRefresh = false) {
		if (isRefresh) {
			if (loading.value) return
			loading.value = true
			currentPage.value = 1
			hasMore.value = true
			allGoods.value = []
		} else {
			if (!hasMore.value || loadingMore.value || loading.value) return
			loadingMore.value = true
		}

		try {
			const params = {
				pageNum: currentPage.value,
				pageSize: pageSize
			}
			// 只有当分类ID不为1时才传递categoryId参数
			if (selectedCategory.value !== 1) {
				params.categoryId = selectedCategory.value
			}

			const res = await getProductList(params)

			if (res.code === 200 && res.data) {
				const records = res.data.records || res.data || []
				const total = res.data.total || 0

				if (isRefresh) {
					allGoods.value = records
				} else {
					allGoods.value = [...allGoods.value, ...records]
				}

				// 判断是否还有更多数据
				hasMore.value = allGoods.value.length < total

				if (hasMore.value && !isRefresh) {
					currentPage.value++
				}
			} else {
				hasMore.value = false
			}
		} catch (e) {
			console.error('获取商品失败', e)
			hasMore.value = false
			uni.showToast({
				title: '加载失败',
				icon: 'none'
			})
		} finally {
			if (isRefresh) {
				loading.value = false
			} else {
				loadingMore.value = false
			}
		}
	}

	// 加载更多
	function loadMore() {
		if (hasMore.value && !loadingMore.value && !loading.value) {
			fetchGoods(false)
		}
	}

	// 刷新列表（切换分类时）
	function refreshGoods() {
		fetchGoods(true)
	}

	// 选择分类
	function selectCategory(id) {
		if (selectedCategory.value === id) return
		selectedCategory.value = id
		refreshGoods()
	}

	// 日期选择
	function onDateChange(e) {
		formData.value.expectedArrivalTime = e.detail.value
	}

	// 紧急程度选择
	function onUrgentChange(e) {
		urgentIndex.value = e.detail.value
	}

	// 获取购物车数量
	function getCartQty(goodsId) {
		return cart.value[goodsId] || 0
	}

	// 增加数量
	function increaseQty(goods) {
		if (!cart.value[goods.id]) cart.value[goods.id] = 0
		cart.value[goods.id]++
	}

	// 减少数量
	function decreaseQty(goods) {
		if (cart.value[goods.id] && cart.value[goods.id] > 0) {
			cart.value[goods.id]--
			if (cart.value[goods.id] === 0) {
				delete cart.value[goods.id]
			}
		}
	}

	// 输入数量
	function onQtyInput(event, goods) {
		let val = parseInt(event.detail.value)
		if (isNaN(val) || val <= 0) {
			delete cart.value[goods.id]
		} else {
			cart.value[goods.id] = val
		}
	}

	// 清空购物车
	function clearCart() {
		if (cartTotal.value === 0) return
		uni.showModal({
			title: '确认清空',
			content: '确定要清空所有已选商品吗？',
			confirmColor: '#dc2626',
			success: (res) => {
				if (res.confirm) {
					cart.value = {}
					uni.showToast({
						title: '已清空',
						icon: 'success'
					})
				}
			}
		})
	}

	// 提交订单
	function submitOrder() {
		const items = Object.entries(cart.value)
		if (items.length === 0) {
			uni.showToast({
				title: '请至少选择一件商品',
				icon: 'none'
			})
			return
		}

		if (!formData.value.expectedArrivalTime) {
			uni.showToast({
				title: '请选择期望到货时间',
				icon: 'none'
			})
			return
		}

		uni.showModal({
			title: '确认提交',
			content: `共 ${items.length} 种商品，${cartTotalQty.value} 件，确认提交审核？`,
			confirmColor: '#1a365d',
			success: async (res) => {
				if (res.confirm) {
					const submitData = {
						expectedArrivalTime: formData.value.expectedArrivalTime + ' 00:00:00',
						urgentLevel: urgentLevels[urgentIndex.value].value,
						remark: formData.value.remark,
						items: items.map(([goodsId, quantity]) => ({
							productId: parseInt(goodsId),
							quantity: quantity
						}))
					}

					try {
						uni.showLoading({
							title: '提交中...',
							mask: true
						})
						const res = await createPurchaseRequest(submitData)
						if (res.code === 200) {
							uni.showToast({
								title: '提交成功',
								icon: 'success'
							})
							setTimeout(() => {
								uni.navigateBack()
							}, 1500)
						} else {
							uni.showToast({
								title: res.msg || '提交失败',
								icon: 'none'
							})
						}
					} catch (e) {
						console.error('提交失败', e)
						uni.showToast({
							title: '网络错误',
							icon: 'none'
						})
					} finally {
						uni.hideLoading()
					}
				}
			}
		})
	}

	onMounted(() => {
		fetchCategories()
		fetchGoods(true)
	})
</script>

<style scoped>
	.new-order-page {
		height: 100vh;
		overflow: hidden;
		background-color: #f9fafb;
		padding-bottom: 180rpx;
		box-sizing: border-box;
		width: 100%;
	}

	/* 表单项 */
	.form-item {
		background-color: #ffffff;
		padding: 24rpx;
		border-bottom: 1rpx solid #f3f4f6;
	}

	.form-label {
		font-size: 26rpx;
		color: #6b7280;
		margin-bottom: 12rpx;
	}

	.form-input {
		display: flex;
		align-items: center;
		justify-content: space-between;
		font-size: 28rpx;
		color: #1f2937;
	}

	.form-input .placeholder {
		color: #9ca3af;
	}

	.arrow {
		font-size: 32rpx;
		color: #9ca3af;
	}

	.input-placeholder {
		color: #9ca3af;
	}

	.form-textarea {
		width: 100%;
		min-height: 120rpx;
		font-size: 28rpx;
		color: #1f2937;
		line-height: 1.5;
		box-sizing: border-box;
	}

	/* 分类筛选 */
	.category-scroll {
		background-color: #ffffff;
		padding: 20rpx 24rpx;
		white-space: nowrap;
		border-bottom: 1rpx solid #f3f4f6;
		box-sizing: border-box;
		width: 100%;
	}

	.category-tag {
		display: inline-flex;
		padding: 12rpx 28rpx;
		margin-right: 16rpx;
		background-color: #f3f4f6;
		border-radius: 32rpx;
		font-size: 26rpx;
		color: #6b7280;
		flex-shrink: 0;
	}

	.category-tag.active {
		background-color: #1a365d;
		color: #ffffff;
	}

	/* 商品列表 */
	.goods-list {
		height: calc(100vh - 730rpx);
		padding: 20rpx 24rpx;
		box-sizing: border-box;
		width: 100%;
	}

	.empty-state {
		display: flex;
		flex-direction: column;
		align-items: center;
		justify-content: center;
		padding: 100rpx 0;
	}

	.empty-icon {
		width: 150rpx;
		height: 150rpx;
		margin-bottom: 20rpx;
	}

	.empty-text {
		font-size: 28rpx;
		color: #9ca3af;
	}

	.load-more-tip {
		text-align: center;
		padding: 24rpx 0;
		font-size: 24rpx;
		color: #9ca3af;
	}

	/* 商品卡片 */
	.goods-card {
		background-color: #ffffff;
		border-radius: 20rpx;
		padding: 24rpx;
		margin-bottom: 20rpx;
		display: flex;
		gap: 20rpx;
		box-sizing: border-box;
		box-shadow: 0 2rpx 8rpx rgba(0, 0, 0, 0.02);
	}

	.goods-img {
		width: 160rpx;
		height: 160rpx;
		border-radius: 16rpx;
		background-color: #f3f4f6;
		flex-shrink: 0;
		padding: 20rpx;
	}

	.goods-info {
		flex: 1;
		display: flex;
		flex-direction: column;
		justify-content: space-between;
		min-width: 0;
	}

	.goods-name {
		font-size: 28rpx;
		font-weight: bold;
		color: #1f2937;
		overflow: hidden;
		text-overflow: ellipsis;
		white-space: nowrap;
	}

	.goods-spec {
		font-size: 24rpx;
		color: #6b7280;
		margin-top: 8rpx;
	}

	.goods-bottom {
		display: flex;
		align-items: center;
		justify-content: space-between;
		margin-top: 12rpx;
	}

	.goods-unit {
		font-size: 24rpx;
		color: #9ca3af;
		margin-top: 0;
	}

	/* 数量控制 */
	.qty-control {
		display: flex;
		align-items: center;
		gap: 16rpx;
	}

	.qty-btn {
		width: 56rpx;
		height: 56rpx;
		border-radius: 28rpx;
		background-color: #f3f4f6;
		color: #374151;
		font-size: 32rpx;
		display: flex;
		align-items: center;
		justify-content: center;
		padding: 0;
		margin: 0;
		border: none;
	}

	.qty-btn.plus {
		background-color: #1a365d;
		color: #ffffff;
	}

	.qty-btn[disabled] {
		opacity: 0.5;
	}

	.qty-input {
		width: 80rpx;
		height: 56rpx;
		text-align: center;
		font-size: 28rpx;
		background-color: #f3f4f6;
		border-radius: 8rpx;
		color: #1f2937;
	}

	/* 底部操作栏 */
	.bottom-bar {
		position: fixed;
		bottom: 0;
		left: 0;
		right: 0;
		background-color: #ffffff;
		padding: 20rpx 24rpx;
		padding-bottom: calc(20rpx + env(safe-area-inset-bottom));
		box-shadow: 0 -4rpx 12rpx rgba(0, 0, 0, 0.05);
		box-sizing: border-box;
	}

	.cart-summary {
		display: flex;
		align-items: center;
		justify-content: space-between;
		margin-bottom: 16rpx;
	}

	.summary-left {
		display: flex;
		align-items: baseline;
		gap: 16rpx;
	}

	.summary-text {
		font-size: 26rpx;
		color: #374151;
	}

	.cart-count {
		color: #1a365d;
		font-weight: 600;
		font-size: 32rpx;
	}

	.cart-total-qty {
		font-size: 24rpx;
		color: #9ca3af;
	}

	.clear-btn {
		font-size: 24rpx;
		color: #9ca3af;
		padding: 8rpx 16rpx;
	}

	.btn-submit {
		width: 100%;
		height: 80rpx;
		border-radius: 40rpx;
		font-size: 28rpx;
		display: flex;
		align-items: center;
		justify-content: center;
		padding: 0;
		border: none;
		background-color: #1a365d;
		color: #ffffff;
	}

	.btn-submit[disabled] {
		background-color: #cbd5e1;
		color: #ffffff;
	}
</style>