<template>
  <view class="page">
    <!-- 状态筛选 -->
    <view class="tabs-wrap">
      <view class="tabs">
        <view v-for="tab in statusTabs" :key="tab.value" class="tab"
          :class="{ active: currentStatus === tab.value }" @tap="changeStatus(tab.value)">
          <text class="tab-label">{{ tab.label }}</text>
        </view>
      </view>
    </view>

    <!-- 订单列表 -->
    <view class="order-list">
      <view v-for="order in orders" :key="order.id" class="card" @tap="viewOrderProgress(order)">
        <view class="card-head">
          <text class="order-summary">{{ order.summary }}</text>
          <text class="tag" :class="tagClassOf(order.status)">{{ order.statusLabel }}</text>
        </view>
        <view class="card-meta">
          <text class="order-no">{{ order.orderNo }}</text>
          <text class="order-time">{{ order.submitTime }}</text>
        </view>
        <view class="card-foot">
          <view class="foot-right">
            <text class="items-count">{{ order.itemsCount }} 项商品</text>
            <text v-if="String(order.status) === '2'" class="reject-link"
              @tap.stop="showRejectReason(order)">查看原因</text>
          </view>
        </view>
      </view>

      <!-- 加载状态 -->
      <view v-if="loadingMore" class="load-tip">加载中...</view>
      <view v-else-if="!hasMore && orders.length > 0" class="load-tip">没有更多数据了</view>

      <!-- 空态 -->
      <EmptyState v-if="orders.length === 0 && !loading && !loadingMore"
        title="暂无要货记录" desc="新建后由总部审核，再汇总进询价或直接采购" />
    </view>

    <view class="bottom-space"></view>

    <!-- 新建要货：右下角浮动，不占列表空间 -->
    <view class="fab" hover-class="fab-hover" :hover-stay-time="60" @tap="switchToNewOrder">
      <ScIcon name="plus" :size="44" color="#ffffff" :stroke="2.5" />
    </view>

    <!-- 自定义 TabBar -->
    <CustomTabBar ref="tabBarRef" />
  </view>
</template>

<script setup>
import {
	ref,
	computed
} from 'vue'
import {
	onLoad,
	onShow,
	onPullDownRefresh,
	onReachBottom
} from '@dcloudio/uni-app'
import CustomTabBar from '../../../components/CustomTabBar.vue'
import EmptyState from '../../../components/EmptyState.vue'
import ScIcon from '../../../components/ScIcon.vue'
import {
	ackPurchaseRequestReject,
	getPurchaseRequestList
} from '../../../utils/store-api'
import {
	getDictLabel,
	getDictItems
} from '../../../utils/dict'

const tabBarRef = ref(null)
const currentStatus = ref('all')
const loading = ref(false)
const loadingMore = ref(false)
const orders = ref([])
const pageNum = ref(1)
const pageSize = 6
const total = ref(0)
// 请求序号：切换筛选时丢弃过期响应，避免旧列表覆盖新筛选结果
let listSeq = 0

const hasMore = computed(() => orders.value.length < total.value)

// 状态筛选选项
const allStatusItems = getDictItems('purchase_request_status')
const statusTabs = [{
		value: 'all',
		label: '全部'
	},
	...allStatusItems.map(item => ({
		value: item.itemValue,
		label: item.itemLabel
	}))
]

// 状态标签色调按 purchase_request_status 码值映射（0 待审核 / 1 审核通过 / 2 审核驳回 / 3 已撤回），
// 不按中文文案匹配——字典改词即错色
function tagClassOf(status) {
	return { 0: 'tag-orange', 1: 'tag-green', 2: 'tag-red', 3: 'tag-gray' }[String(status)] || 'tag-blue'
}

function getDictLabelStr(categoryCode, value) {
	return getDictLabel(categoryCode, value, value)
}

async function fetchOrders(isLoadMore = false) {
	if (isLoadMore) {
		if (loadingMore.value || !hasMore.value) return
		loadingMore.value = true
	} else {
		loading.value = true
		orders.value = []
		total.value = 0
	}

	const seq = ++listSeq
	const requestPage = isLoadMore ? pageNum.value + 1 : 1

	try {
		// 构建请求参数
		const params = {
			pageNum: requestPage,
			pageSize: pageSize,
		}
		// 只有非 'all' 时才添加 status 参数
		if (currentStatus.value !== 'all') {
			params.status = currentStatus.value
		}

		const res = await getPurchaseRequestList(params)

		if (seq !== listSeq) return

		if (res.code === 200 && res.data) {
			const records = res.data.records || []
			total.value = res.data.total || 0

			const mappedOrders = records.map(item => {
				// 不同商品单位不同（斤/罐/瓶），数量不能相加，只展示商品种数
				const itemsCount = item.items?.length || 0

				return {
					id: item.id,
					orderNo: item.requestNo,
					summary: item.items && item.items.length > 0 ? item.items[0].productName + ' 等' + item
						.items.length + '项' : '查看详情',
					submitTime: formatTime(item.submitTime || item.createTime),
					status: item.status,
					statusLabel: getDictLabelStr('purchase_request_status', item.status),
					rejectReason: item.rejectReason || '',
					itemsCount: itemsCount
				}
			})

			if (isLoadMore) {
				orders.value = [...orders.value, ...mappedOrders]
			} else {
				orders.value = mappedOrders
			}
			pageNum.value = requestPage
		}
	} catch (e) {
		if (seq !== listSeq) return
		console.error('获取订单失败', e)
		// request 层已弹后端 msg，这里只兜本地异常
		if (!e || !e.code) {
			uni.showToast({
				title: '加载失败',
				icon: 'none'
			})
		}
	} finally {
		if (isLoadMore) {
			loadingMore.value = false
		} else if (seq === listSeq) {
			loading.value = false
		}
	}
}

function loadMore() {
	if (hasMore.value && !loadingMore.value && !loading.value) {
		fetchOrders(true)
	}
}

function resetAndRefresh() {
	pageNum.value = 1
	total.value = 0
	return fetchOrders(false)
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
	resetAndRefresh()
}

function onRefresh() {
	resetAndRefresh().finally(() => {
		uni.stopPullDownRefresh()
		uni.showToast({
			title: '刷新成功',
			icon: 'success'
		})
	})
}

// 页面级下拉刷新
onPullDownRefresh(() => {
	onRefresh()
})

// 页面级触底加载
onReachBottom(() => {
	loadMore()
})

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
		confirmColor: '#3b5bdb',
		// 关掉弹窗才算看完：首页「要货被驳回」待办据此清零，没写进去就继续留着下次提醒
		success: () => {
			ackPurchaseRequestReject(order.id).catch(() => {})
		}
	})
}

// onShow 首次进入也会触发，不再额外 onMounted 拉取，避免双请求
function onPageShow() {
	if (tabBarRef.value) {
		tabBarRef.value.onPageShow()
	}
	resetAndRefresh()
}

// 首页待办的「被驳回」带着 status 跳进来：只置筛选，列表交给紧随的 onShow，避免多拉一次
onLoad((options) => {
	const status = options && options.status
	if (status === undefined || status === null || status === '') return
	const hit = statusTabs.find((tab) => String(tab.value) === String(status))
	if (hit) currentStatus.value = hit.value
})

onShow(onPageShow)
</script>

<style scoped>
.page {
  min-height: 100vh;
  background: #f5f6f8;
  box-sizing: border-box;
  /* 顶部留白交给吸顶的筛选条：放在 .page 上，列表会从它上方的缝隙穿过去 */
  padding: 0 24rpx calc(200rpx + env(safe-area-inset-bottom));
}

/* ========== 状态筛选 ========== */
/* 与收货、履约列表同一套分段 tab；本页是页面级滚动，额外让它吸顶 */
.tabs-wrap {
  position: sticky;
  top: 0;
  z-index: 10;
  background: #f5f6f8;
  padding: 16rpx 0 8rpx;
}

.tabs {
  display: flex;
  gap: 6rpx;
  padding: 6rpx;
  background: #eceff4;
  border-radius: 20rpx;
}

.tab {
  flex: 1;
  min-width: 0;
  height: 64rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 16rpx;
  transition: background 0.2s;
}

.tab.active {
  background: #ffffff;
  box-shadow: 0 2rpx 10rpx rgba(17, 24, 39, 0.08);
}

.tab-label {
  font-size: 24rpx;
  color: #6b7280;
  white-space: nowrap;
}

.tab.active .tab-label {
  color: #3b5bdb;
  font-weight: 600;
}

.order-list {
  padding-top: 8rpx;
}

.card {
  background: #ffffff;
  border-radius: 16rpx;
  padding: 24rpx 26rpx;
  margin-bottom: 18rpx;
  border: 1rpx solid #edeff3;
}

.card:active {
  transform: scale(0.98);
}

.card-head {
  display: flex;
  align-items: flex-start;
  gap: 16rpx;
}

.order-summary {
  flex: 1;
  min-width: 0;
  font-size: 28rpx;
  font-weight: 600;
  color: #1f2937;
  line-height: 1.4;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 状态标签 */
.tag {
  padding: 6rpx 16rpx;
  border-radius: 999rpx;
  font-size: 22rpx;
  font-weight: 500;
  flex-shrink: 0;
  line-height: 1.5;
}

.tag-blue { background: #e8edff; color: #3b5bdb; }
.tag-green { background: #e9f9f1; color: #0e9f6e; }
.tag-orange { background: #fff4e5; color: #b45309; }
.tag-red { background: #fdeceb; color: #e5484d; }
.tag-gray { background: #f3f4f6; color: #8a94a6; }

/* 单号 / 时间 */
.card-meta {
  display: flex;
  justify-content: space-between;
  gap: 16rpx;
  margin-top: 10rpx;
}

.order-no,
.order-time {
  font-size: 22rpx;
  color: #9aa3b2;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 底部 */
.card-foot {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 16rpx;
  margin-top: 20rpx;
  padding-top: 20rpx;
  border-top: 1rpx solid #f3f5f9;
}

.foot-right {
  display: flex;
  align-items: center;
  gap: 20rpx;
}

.items-count {
  font-size: 22rpx;
  color: #9aa3b2;
}

.reject-link {
  font-size: 22rpx;
  color: #e5484d;
}

/* 加载提示 */
.load-tip {
  text-align: center;
  padding: 32rpx 0;
  font-size: 24rpx;
  color: #9aa3b2;
}

/* 新建要货浮动按钮：抬到自定义 TabBar（108rpx）之上 */
.fab {
  position: fixed;
  right: 32rpx;
  bottom: calc(168rpx + env(safe-area-inset-bottom));
  width: 96rpx;
  height: 96rpx;
  border-radius: 50%;
  background: linear-gradient(135deg, #4f76f6, #3b5bdb);
  box-shadow: 0 12rpx 28rpx rgba(59, 91, 219, 0.35);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 880;
  transition: transform 0.12s ease;
}

.fab-hover {
  transform: scale(0.94);
}

/* 底部导航占位 */
.bottom-space {
  height: calc(140rpx + env(safe-area-inset-bottom));
}
</style>
