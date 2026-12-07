<template>
	<view class="new-order-page">
		<!-- 期望到货时间 -->
		<view class="form-item">
			<view class="form-label">期望到货时间</view>
			<picker mode="date" :value="formData.expectedArrivalTime" :start="minDate" @change="onDateChange">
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

		<!-- 补货建议：规则建议每日生成，与 AI 开关无关 -->
		<view v-if="pendingSuggestions.length > 0" class="suggest-bar">
			<view class="suggest-copy">
				<text class="suggest-title">补货建议 {{ pendingSuggestions.length }} 条</text>
				<text class="suggest-sub">按近期销量与库存测算，填充后仍可修改</text>
			</view>
			<view class="suggest-btn" @tap="applySuggestions">按建议填充</view>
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
				<view class="goods-info">
					<text class="goods-name">{{ goods.productName }}</text>
					<text class="goods-spec">规格: {{ goods.specification || '-' }}</text>
					<view class="goods-suggest" v-if="suggestionIds[goods.id]">
						<text class="goods-suggest-flag">已按建议填充</text>
					</view>
					<view class="goods-suggest pending" v-else-if="suggestionText(goods.id)">
						<text>{{ suggestionText(goods.id) }}</text>
					</view>
					<view class="goods-price-row" v-if="goods.supplyPrice !== null && goods.supplyPrice !== undefined">
						<text class="goods-price">¥{{ formatSupplyPrice(goods.supplyPrice) }}</text>
						<text class="goods-price-unit">/{{ getUnitLabel(goods.unit) || '件' }}</text>
						<text class="goods-min-qty" v-if="Number(goods.supplyMinQty) > 1">起订{{ formatSupplyPrice(goods.supplyMinQty) }}{{ getUnitLabel(goods.unit) || '件' }}</text>
					</view>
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
		createPurchaseRequest,
		getReplenishmentSuggestions
	} from '../../../utils/store-api'
	import {
		getDictItems,
		getUnitLabel,
		formatQty
	} from '../../../utils/dict'

	const loading = ref(false)
	const loadingMore = ref(false)
	const hasMore = ref(true)
	const currentPage = ref(1)
	const pageSize = 20

	// 0 表示「全部」，不使用真实分类 id，避免与后端分类主键冲突
	const selectedCategory = ref(0)
	const categories = ref([{
		id: 0,
		categoryName: '全部'
	}])

	const urgentLevels = (() => {
		const items = getDictItems('urgency_level').map(item => ({
			value: item.itemValue,
			label: item.itemLabel
		}))
		// 字典未加载/为空时也要有可选项，否则模板取 [0] 会崩溃
		return items.length > 0 ? items : [{ value: 'NORMAL', label: '普通' }]
	})()

	const urgentIndex = ref(0)

	// 后端 @Future 只接受晚于当前时刻，日期选择器限制不能选过去的日期
	const minDate = (() => {
		const d = new Date()
		return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
	})()

	const formData = ref({
		expectedArrivalTime: '',
		remark: ''
	})

	const allGoods = ref([])
	const cart = ref({})
	// 单件商品数量上限，避免误输 99999 直接进入要货单
	const MAX_ITEM_QTY = 9999
	// 最近一次测算的补货建议；接口也会带回已忽略/已采纳的行，页面只对待处理行给数量与填充
	const suggestions = ref([])
	const suggestionIds = ref({})

	// 计算属性
	const filteredGoods = computed(() => {
		if (selectedCategory.value === 0) return allGoods.value
		return allGoods.value.filter(g => g.categoryId === selectedCategory.value)
	})

	const cartTotal = computed(() => {
		return Object.keys(cart.value).length
	})

	const cartTotalQty = computed(() => {
		return Object.values(cart.value).reduce((sum, qty) => sum + qty, 0)
	})

	const pendingSuggestions = computed(() =>
		suggestions.value.filter(item => item.status === 1 && Number(item.suggestedQty) > 0))

	function suggestionOf(productId) {
		return suggestions.value.find(item => item.productId === productId)
	}

	/**
	 * 待处理行的句子在这里拼：服务端给的 unit 是字典码，直接接在数量后面会读成「建议补货 201」，
	 * 单位一律过 getUnitLabel，与商品行下面的单位用同一套映射
	 */
	function suggestionText(productId) {
		const item = suggestionOf(productId)
		if (!item || item.status !== 1 || item.suggestedQty == null) return ''
		return `建议补货 ${formatQty(item.suggestedQty)}${getUnitLabel(item.unit, '件')}`
	}

	// 供货价金额展示：统一两位小数，避免 5.2 / 5.20 两种形态混排
	function formatSupplyPrice(price) {
		const num = Number(price)
		return isNaN(num) ? '0.00' : num.toFixed(2)
	}

	async function fetchSuggestions() {
		try {
			const res = await getReplenishmentSuggestions()
			if (res.code === 200) {
				suggestions.value = res.data || []
			}
		} catch (e) {
			console.error('获取补货建议失败', e)
		}
	}

	// 只填当前已加载的商品：列表按分类分页拉取，没加载的建议行填进购物车后门店在页面上看不到，
	// 提交时却带着 suggestionId 一起进要货单，等于凭空多出一条没核对过的数量。
	function applySuggestions() {
		const loaded = new Set(allGoods.value.map(goods => goods.id))
		const pending = pendingSuggestions.value
		let filled = 0
		pending.forEach(item => {
			if (!loaded.has(item.productId)) return
			// 建议数量可能带小数，购物车按整数件下单，向上取整后回填
			const qty = Math.min(MAX_ITEM_QTY, Math.max(1, Math.ceil(Number(item.suggestedQty) || 0)))
			cart.value[item.productId] = qty
			suggestionIds.value[item.productId] = item.id
			filled++
		})
		if (filled === 0) {
			uni.showToast({
				title: '当前列表没有可填充的建议',
				icon: 'none'
			})
			return
		}
		const skipped = pending.length - filled
		uni.showToast({
			title: skipped > 0 ? `已填入 ${filled} 种，另有 ${skipped} 条不在列表` :
				`已填入 ${filled} 种商品，可继续调整`,
			icon: 'none'
		})
	}

	// 商品被移出清单后不再携带建议 ID，否则提交时会采纳一条没买的数量
	function dropSuggestion(goodsId) {
		if (!suggestionIds.value[goodsId]) return
		const next = { ...suggestionIds.value }
		delete next[goodsId]
		suggestionIds.value = next
	}

	async function fetchCategories() {
		try {
			const res = await getProductCategories()
			if (res.code === 200 && res.data) {
				// 确保有"全部"选项；真实分类全部保留
				const allOption = {
					id: 0,
					categoryName: '全部'
				}
				categories.value = [allOption, ...res.data]
			}
		} catch (e) {
			console.error('获取分类失败', e)
		}
	}

	let goodsSeq = 0
	async function fetchGoods(isRefresh = false) {
		// 刷新（含切换分类）始终发起新请求，旧请求靠下面的 seq 比对丢弃，
		// 否则上一个分类还在加载时切换分类会被 loading 直接吞掉
		if (!isRefresh && (!hasMore.value || loadingMore.value || loading.value)) return

		const seq = ++goodsSeq
		if (isRefresh) {
			loading.value = true
			loadingMore.value = false
			currentPage.value = 1
			hasMore.value = true
			allGoods.value = []
		} else {
			loadingMore.value = true
		}

		try {
			const params = {
				pageNum: currentPage.value,
				pageSize: pageSize
			}
			// 只有选择了具体分类时才传递categoryId参数
			if (selectedCategory.value !== 0) {
				params.categoryId = selectedCategory.value
			}

			const res = await getProductList(params)
			if (seq !== goodsSeq) return

			if (res.code === 200 && res.data) {
				const records = res.data.records || res.data || []
				const total = res.data.total || 0

				if (isRefresh) {
					allGoods.value = records
				} else {
					allGoods.value = [...allGoods.value, ...records]
				}

				// 页码推进到下一次要请求的位置：刷新时从第 1 页拉完后立即推到 2，
				// 加载更多时接续往后。原写法只在「加载更多」分支递增，首次刷新完仍停在 1，
				// 第一次触底会把第 1 页重拉一遍，列表里前 20 条出现两份。
				currentPage.value++

				// 后端返回空页时直接收尾，避免 total 偏大时反复拉同一页
				hasMore.value = records.length > 0 && allGoods.value.length < total
			} else {
				hasMore.value = false
			}
		} catch (e) {
			if (seq !== goodsSeq) return
			console.error('获取商品失败', e)
			hasMore.value = false
			// request 层已弹后端 msg，这里只兜本地异常
			if (!e || !e.code) {
				uni.showToast({
					title: '加载失败',
					icon: 'none'
				})
			}
		} finally {
			if (seq === goodsSeq) {
				loading.value = false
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

	function getCartQty(goodsId) {
		return cart.value[goodsId] || 0
	}

	// 增加数量
	function increaseQty(goods) {
		const next = (cart.value[goods.id] || 0) + 1
		if (next > MAX_ITEM_QTY) {
			uni.showToast({
				title: `单件商品最多 ${MAX_ITEM_QTY}`,
				icon: 'none'
			})
			return
		}
		cart.value[goods.id] = next
	}

	// 减少数量
	function decreaseQty(goods) {
		if (cart.value[goods.id] && cart.value[goods.id] > 0) {
			cart.value[goods.id]--
			if (cart.value[goods.id] === 0) {
				delete cart.value[goods.id]
				dropSuggestion(goods.id)
			}
		}
	}

	// 非正数量给出明确提示，而不是静默从购物车移除
	function onQtyInput(event, goods) {
		const raw = String(event.detail.value === undefined || event.detail.value === null ? '' : event.detail.value).trim()
		if (raw === '') {
			// 清空输入框时保留原数量，避免边输入边删除导致误删行
			return
		}
		let val = parseInt(raw, 10)
		if (isNaN(val) || val <= 0) {
			delete cart.value[goods.id]
			dropSuggestion(goods.id)
			uni.showToast({
				title: '数量需大于 0，已从清单移除',
				icon: 'none'
			})
			return
		}
		if (val > MAX_ITEM_QTY) {
			val = MAX_ITEM_QTY
			uni.showToast({
				title: `单件商品最多 ${MAX_ITEM_QTY}`,
				icon: 'none'
			})
		}
		cart.value[goods.id] = val
	}

	// 清空购物车
	function clearCart() {
		if (cartTotal.value === 0) return
		uni.showModal({
			title: '确认清空',
			content: '确定要清空所有已选商品吗？',
			confirmColor: '#e5484d',
			success: (res) => {
				if (res.confirm) {
					cart.value = {}
					suggestionIds.value = {}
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
			confirmColor: '#3b5bdb',
			success: async (res) => {
				if (res.confirm) {
					const submitData = {
						// 选「今天」时拼 00:00:00 会被后端 @Future 判定为过去时间，统一按当日 23:59:59 提交
						expectedArrivalTime: formData.value.expectedArrivalTime + ' 23:59:59',
						urgentLevel: urgentLevels[urgentIndex.value].value,
						remark: formData.value.remark,
						items: items.map(([goodsId, quantity]) => {
							const suggestionId = suggestionIds.value[goodsId]
							return suggestionId
								? { productId: parseInt(goodsId), quantity, suggestionId }
								: { productId: parseInt(goodsId), quantity }
						})
					}

					try {
						uni.showLoading({
							title: '提交中...',
							mask: true
						})
						const res = await createPurchaseRequest(submitData)
						uni.hideLoading()
						if (res.code === 200) {
							uni.showToast({
								title: '提交成功',
								icon: 'success'
							})
							setTimeout(() => {
								// 直接打开/刷新表单页时没有历史栈，navigateBack 会原地重载，改为回到要货首页
								if (getCurrentPages().length > 1) {
									uni.navigateBack()
								} else {
									uni.reLaunch({ url: '/pages/store/index/index' })
								}
							}, 1500)
						} else {
							uni.showToast({
								title: res.msg || '提交失败',
								icon: 'none'
							})
						}
					} catch (e) {
						uni.hideLoading()
						console.error('提交失败', e)
						// request 层已弹后端 msg，这里只兜本地异常；保留后端 msg 优先
						if (!e || !e.code) {
							uni.showToast({
								title: (e && e.msg) || '网络请求失败，请稍后重试',
								icon: 'none'
							})
						}
					}
				}
			}
		})
	}

	onMounted(() => {
		fetchCategories()
		fetchSuggestions()
		fetchGoods(true)
	})
</script>

<style scoped>
	.new-order-page {
		height: 100vh;
		overflow: hidden;
		background-color: #f5f6f8;
		padding-bottom: 180rpx;
		box-sizing: border-box;
		width: 100%;
	}

	/* 表单项（白卡分组） */
	.form-item {
		background-color: #ffffff;
		padding: 26rpx 28rpx;
		margin: 0 24rpx;
		border-bottom: 1rpx solid #f3f5f9;
	}

	.form-item:first-child {
		margin-top: 20rpx;
		border-radius: 24rpx 24rpx 0 0;
	}

	.form-item:nth-child(3) {
		border-radius: 0 0 24rpx 24rpx;
		border-bottom: none;
		box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.05);
	}

	.form-label {
		font-size: 24rpx;
		color: #8a94a6;
		margin-bottom: 12rpx;
	}

	.form-input {
		display: flex;
		align-items: center;
		justify-content: space-between;
		font-size: 27rpx;
		font-weight: 500;
		color: #1f2937;
	}

	.form-input .placeholder {
		color: #9aa3b2;
		font-weight: 400;
	}

	.arrow {
		font-size: 32rpx;
		color: #c3cad6;
	}

	.input-placeholder {
		color: #9aa3b2;
	}

	.form-textarea {
		width: 100%;
		min-height: 120rpx;
		font-size: 26rpx;
		color: #1f2937;
		line-height: 1.6;
		box-sizing: border-box;
	}

	/* 补货建议横幅 */
	.suggest-bar {
		display: flex;
		align-items: center;
		justify-content: space-between;
		margin: 20rpx 24rpx 0;
		padding: 22rpx 24rpx;
		background: #eef3ff;
		border-radius: 20rpx;
	}

	.suggest-copy {
		display: flex;
		flex-direction: column;
		gap: 6rpx;
	}

	.suggest-title {
		font-size: 26rpx;
		font-weight: 600;
		color: #1f2a44;
	}

	.suggest-sub {
		font-size: 22rpx;
		color: #6b7890;
	}

	.suggest-btn {
		flex-shrink: 0;
		padding: 12rpx 26rpx;
		border-radius: 999rpx;
		background: linear-gradient(135deg, #4f6ef7, #3b5bdb);
		color: #ffffff;
		font-size: 24rpx;
		font-weight: 600;
		box-shadow: 0 4rpx 10rpx rgba(59, 91, 219, 0.22);
	}

	/* 分类筛选（胶囊 pill） */
	.category-scroll {
		background-color: #f5f6f8;
		padding: 20rpx 24rpx 4rpx;
		white-space: nowrap;
		box-sizing: border-box;
		width: 100%;
	}

	.category-tag {
		display: inline-flex;
		padding: 12rpx 28rpx;
		margin-right: 14rpx;
		background-color: #eceff4;
		border-radius: 999rpx;
		font-size: 24rpx;
		color: #6b7280;
		flex-shrink: 0;
	}

	.category-tag.active {
		background-color: #ffffff;
		color: #3b5bdb;
		font-weight: 600;
		box-shadow: 0 2rpx 10rpx rgba(17, 24, 39, 0.08);
	}

	/* 商品列表 */
	.goods-list {
		height: calc(100vh - 730rpx);
		padding: 12rpx 24rpx 20rpx;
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
		opacity: 0.45;
	}

	.empty-text {
		font-size: 27rpx;
		color: #8a94a6;
	}

	.load-more-tip {
		text-align: center;
		padding: 24rpx 0;
		font-size: 24rpx;
		color: #9aa3b2;
	}

	/* 商品卡片 */
	.goods-card {
		background-color: #ffffff;
		border-radius: 24rpx;
		padding: 24rpx;
		margin-bottom: 20rpx;
		display: flex;
		gap: 20rpx;
		box-sizing: border-box;
		box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.05);
	}

	.goods-info {
		flex: 1;
		display: flex;
		flex-direction: column;
		justify-content: space-between;
		min-width: 0;
	}

	.goods-name {
		font-size: 27rpx;
		font-weight: 600;
		color: #1f2937;
		overflow: hidden;
		text-overflow: ellipsis;
		white-space: nowrap;
	}

	.goods-spec {
		font-size: 23rpx;
		color: #8a94a6;
		margin-top: 8rpx;
	}

	.goods-suggest {
		margin-top: 6rpx;
	}

	.goods-suggest-flag {
		display: inline-flex;
		padding: 2rpx 12rpx;
		border-radius: 8rpx;
		background: #eef3ff;
		color: #3b5bdb;
		font-size: 20rpx;
	}

	.goods-suggest.pending text {
		font-size: 21rpx;
		color: #3b5bdb;
	}

	/* 供货价：取自总部供货价格本，门店选品时就能看到拿货价与起订量 */
	.goods-price-row {
		display: flex;
		align-items: baseline;
		flex-wrap: wrap;
		gap: 4rpx;
		margin-top: 6rpx;
	}

	.goods-price {
		font-size: 28rpx;
		font-weight: 700;
		color: #d9480f;
		font-variant-numeric: tabular-nums;
	}

	.goods-price-unit {
		font-size: 20rpx;
		color: #9aa3b2;
	}

	.goods-min-qty {
		margin-left: 8rpx;
		font-size: 20rpx;
		color: #9aa3b2;
	}

	.goods-bottom {
		display: flex;
		align-items: center;
		justify-content: space-between;
		margin-top: 12rpx;
	}

	.goods-unit {
		font-size: 23rpx;
		color: #9aa3b2;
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
		border-radius: 50%;
		background-color: #f2f4f8;
		color: #6b7280;
		font-size: 30rpx;
		display: flex;
		align-items: center;
		justify-content: center;
		padding: 0;
		margin: 0;
		border: none;
	}

	.qty-btn.plus {
		background: linear-gradient(135deg, #4f6ef7, #3b5bdb);
		color: #ffffff;
		box-shadow: 0 4rpx 10rpx rgba(59, 91, 219, 0.22);
	}

	.qty-btn[disabled] {
		opacity: 0.45;
	}

	.qty-input {
		width: 80rpx;
		height: 56rpx;
		text-align: center;
		font-size: 27rpx;
		font-weight: 600;
		background-color: #f2f4f8;
		border-radius: 14rpx;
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
		box-shadow: 0 -4rpx 16rpx rgba(17, 24, 39, 0.06);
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
		font-size: 25rpx;
		color: #4b5563;
	}

	.cart-count {
		color: #3b5bdb;
		font-weight: 700;
		font-size: 30rpx;
		font-variant-numeric: tabular-nums;
	}

	.cart-total-qty {
		font-size: 23rpx;
		color: #9aa3b2;
	}

	.clear-btn {
		font-size: 24rpx;
		color: #8a94a6;
		padding: 8rpx 16rpx;
	}

	.btn-submit {
		width: 100%;
		height: 84rpx;
		border-radius: 999rpx;
		font-size: 28rpx;
		font-weight: 600;
		display: flex;
		align-items: center;
		justify-content: center;
		padding: 0;
		border: none;
		background: linear-gradient(135deg, #4f6ef7, #3b5bdb);
		color: #ffffff;
		box-shadow: 0 8rpx 20rpx rgba(59, 91, 219, 0.26);
	}

	.btn-submit[disabled] {
		background: #c9d0dc;
		color: #ffffff;
		box-shadow: none;
	}
</style>