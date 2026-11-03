<template>
  <view class="page">
    <!-- ========== 深色 Hero ========== -->
    <view class="hero">
      <image class="hero-bg" src="/static/images/hero-store.jpg" mode="aspectFill" />
      <view class="hero-mask"></view>
      <view class="status-pad" :style="statusPadStyle"></view>

      <view class="hero-content">
        <!-- 顶部：门店名 + 消息 -->
        <view class="hero-top" :style="heroRowStyle">
          <view class="wh-pill">
            <image class="wh-ic" src="/static/icon/store_white.png" mode="aspectFit" />
            <text class="wh-name">{{ currentStore }}</text>
          </view>
          <view class="hero-actions" :style="heroActionsStyle">
            <view class="round-btn" @tap="goMessage">
              <image src="/static/icon/bell_white.png" mode="aspectFit" />
            </view>
          </view>
        </view>

        <!-- 标题 + 状态 -->
        <view class="hero-title-row">
          <text class="hero-title">门店要货</text>
        </view>

        <text class="hero-greet">{{ greeting }} · {{ dateText }}</text>

        <!-- 统计行 -->
        <view class="hero-stats">
          <view class="hs" v-for="s in heroStats" :key="s.label">
          <text class="hs-label">{{ s.label }}</text>
            <view class="hs-value">
              <text class="hs-num">{{ s.value }}</text>
              <text class="hs-unit">单</text>
            </view>
          </view>
        </view>
      </view>
    </view>

    <!-- ========== 新建要货（上浮卡） ========== -->
    <view class="quick-card">
      <view class="quick-cta" @tap="switchToNewOrder">
        <view class="cta-left">
          <text class="cta-title">新建要货单</text>
        </view>
        <view class="cta-plus">+</view>
      </view>
    </view>

    <!-- ========== 我的要货单 ========== -->
    <view class="section list-section">
      <view class="list-head">
        <view class="sec-head">
          <view class="sec-title-wrap">
            <view class="sec-accent"></view>
            <text class="sec-title">我的要货单</text>
            <text v-if="total > 0" class="sec-count">{{ total }} 笔</text>
          </view>
          <view class="sec-more" @tap="goProgress">
            <text>全部记录</text>
            <view class="go-caret"></view>
          </view>
        </view>

        <!-- 状态筛选 -->
        <view class="filter-shell">
          <scroll-view class="filter-bar" scroll-x enhanced show-scrollbar="false">
            <view class="filter-inner">
              <view v-for="tab in statusTabs" :key="tab.value" class="filter-chip"
                :class="{ active: currentStatus === tab.value }" @tap="changeStatus(tab.value)">
                {{ tab.label }}
              </view>
            </view>
          </scroll-view>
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
            <text class="order-time">{{ order.createTime }}</text>
          </view>
          <view class="card-foot">
            <view class="qty">
              <text class="qty-label">数量：</text>
              <text class="qty-num">{{ order.totalQty }}</text>
            </view>
            <view class="foot-right">
              <text class="items-count">{{ order.itemsCount }} 项商品</text>
              <text v-if="order.status === 'rejected'" class="reject-link"
                @tap.stop="showRejectReason(order)">查看原因</text>
            </view>
          </view>
        </view>

        <!-- 加载状态 -->
        <view v-if="loadingMore" class="load-tip">加载中...</view>
        <view v-else-if="!hasMore && orders.length > 0" class="load-tip">没有更多数据了</view>

        <!-- 空态 -->
        <EmptyState v-if="orders.length === 0 && !loading && !loadingMore"
          title="暂无要货记录" />
      </view>
    </view>

    <view class="bottom-space"></view>

    <!-- 自定义 TabBar -->
    <CustomTabBar ref="tabBarRef" />
  </view>
</template>

<script setup>
import {
	ref,
	computed,
	onMounted,
	watch
} from 'vue'
import {
	onShow,
	onPullDownRefresh,
	onReachBottom
} from '@dcloudio/uni-app'
import CustomTabBar from '../../../components/CustomTabBar.vue'
import EmptyState from '../../../components/EmptyState.vue'
import {
	getStoreInfo,
	getPurchaseRequestList
} from '../../../utils/store-api'
import {
	getDictLabel,
	getDictItems
} from '../../../utils/dict'
import { applyStatusBar, getHeaderActionsStyle, getHeaderRowStyle, getStatusPadStyle } from '../../../utils/nav.js'

// hero 顶部主色：状态栏底色与之一致，避免系统色与页面色拼接
const HERO_TOP_COLOR = '#2a1408'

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
// 请求序号：切换筛选时丢弃过期响应，避免旧列表覆盖新筛选结果
let listSeq = 0

// 各状态单数：0 待审核 / 1 审核通过 / 2 审核驳回
const stats = ref({ pending: 0, approved: 0, rejected: 0 })

// 右上按钮避让小程序原生胶囊（App/H5 返回空串，布局不变）
const heroActionsStyle = ref(getHeaderActionsStyle())
// 状态栏占位用真实高度，避免固定 25px 把头部基准顶偏
const statusPadStyle = ref(getStatusPadStyle())
// 顶部行高与胶囊一致，铃铛与胶囊同高
const heroRowStyle = ref(getHeaderRowStyle())

// 问候语
const greeting = computed(() => {
	const h = new Date().getHours()
	if (h < 6) return '凌晨好'
	if (h < 12) return '早上好'
	if (h < 14) return '中午好'
	if (h < 18) return '下午好'
	return '晚上好'
})

const dateText = computed(() => {
	const d = new Date()
	const week = ['周日', '周一', '周二', '周三', '周四', '周五', '周六'][d.getDay()]
	return `${d.getMonth() + 1}月${d.getDate()}日 ${week}`
})

// Hero 统计
const heroStats = computed(() => [
	{ label: '待审核', value: stats.value.pending },
	{ label: '审核通过', value: stats.value.approved },
	{ label: '审核驳回', value: stats.value.rejected }
])

function goMessage() {
	uni.navigateTo({ url: '/pages/store/inquiry/message' })
}

function goProgress() {
	uni.reLaunch({ url: '/pages/store/inquiry/index', fail: () => uni.navigateTo({ url: '/pages/store/inquiry/index' }) })
}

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

// 状态标签色调按 purchase_request_status 码值映射（0 待审核 / 1 审核通过 / 2 审核驳回 / 3 已撤回），
// 不按中文文案匹配——字典改词即错色
function tagClassOf(status) {
	return { 0: 'tag-orange', 1: 'tag-green', 2: 'tag-red', 3: 'tag-gray' }[String(status)] || 'tag-blue'
}

// 监听筛选变化，重置列表并重新加载
watch(currentStatus, () => {
	resetAndRefresh()
})

function getDictLabelStr(categoryCode, value) {
	return getDictLabel(categoryCode, value, value)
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

async function fetchStats() {
	try {
		const [pendingRes, approvedRes, rejectedRes] = await Promise.all([
			getPurchaseRequestList({ pageNum: 1, pageSize: 1, status: '0' }).catch(() => null),
			getPurchaseRequestList({ pageNum: 1, pageSize: 1, status: '1' }).catch(() => null),
			getPurchaseRequestList({ pageNum: 1, pageSize: 1, status: '2' }).catch(() => null)
		])
		const totalOf = (r) => r?.data?.total || 0
		stats.value = {
			pending: totalOf(pendingRes),
			approved: totalOf(approvedRes),
			rejected: totalOf(rejectedRes)
		}
	} catch (e) {
		console.error('获取统计失败', e)
	}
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
				let totalQty = 0
				let itemsCount = item.items?.length || 0  // 添加商品种类数量

				if (item.items && item.items.length > 0) {
					totalQty = item.items.reduce((sum, detail) => {
						return sum + (parseFloat(detail.quantity) || 0)
					}, 0)
				}

				return {
					id: item.id,
					orderNo: item.requestNo,
					summary: item.items && item.items.length > 0 ? item.items[0].productName + ' 等' + item
						.items.length + '项' : '查看详情',
					createTime: formatTime(item.createTime),
					status: item.status,
					statusLabel: getDictLabelStr('purchase_request_status', item.status),
					totalQty: totalQty,
					rejectReason: item.rejectReason || '',
					itemsCount: itemsCount  // 添加商品种类数量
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
	Promise.all([fetchStoreInfo(), fetchOrders(false), fetchStats()]).finally(() => {
		isRefreshing.value = false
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
		confirmColor: '#3b5bdb'
	})
}

onMounted(async () => {
	if (tabBarRef.value) {
		tabBarRef.value.onPageShow()
	}
	await fetchStoreInfo()
	await fetchOrders(false)
	fetchStats()
})

function onPageShow() {
	if (tabBarRef.value) {
		tabBarRef.value.onPageShow()
	}
	// 状态栏底色与 hero 顶部同色，避免两种色调拼接
	applyStatusBar({ background: HERO_TOP_COLOR, light: true })
	resetAndRefresh()
	fetchStats()
}

onShow(onPageShow)
</script>

<style scoped>
.page {
  min-height: 100vh;
  background: #f5f6f8;
  box-sizing: border-box;
  padding-bottom: calc(200rpx + env(safe-area-inset-bottom));
}

/* ========== Hero ========== */
.hero {
  position: relative;
  overflow: hidden;
  background: #2a1408;
}

/* 小程序 WXSS 不支持本地路径背景图，改用 image 图层铺底（H5/App 同样生效） */
.hero-bg {
  position: absolute;
  left: 0;
  top: 0;
  width: 100%;
  height: 100%;
}

.hero-mask {
  position: absolute;
  left: 0;
  right: 0;
  top: 0;
  bottom: 0;
  background: linear-gradient(104deg, rgba(45, 20, 8, 0.93) 0%, rgba(140, 66, 20, 0.72) 46%, rgba(226, 128, 54, 0.30) 100%);
}

.status-pad {
  height: var(--status-bar-height);
}

/* #ifdef H5 */
/* H5 没有状态栏，补一点顶部留白，避免标题贴边 */
.status-pad {
  height: 16px;
}
/* #endif */

.hero-content {
  position: relative;
  z-index: 1;
  padding: 16rpx 32rpx 0;
}

/* #ifdef MP-WEIXIN */
/* 顶部行高由胶囊决定，去掉这里的上内边距，避免把整行压低 */
.hero-content {
  padding-top: 0;
}
/* #endif */

/* 顶部行 */
.hero-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.wh-pill {
  display: flex;
  align-items: center;
  gap: 10rpx;
  height: 60rpx;
  padding: 0 20rpx 0 18rpx;
  background: rgba(255, 255, 255, 0.08);
  border: 1rpx solid rgba(255, 255, 255, 0.14);
  border-radius: 30rpx;
  max-width: 62%;
}

.wh-pill:active {
  background: rgba(255, 255, 255, 0.16);
}

.wh-ic {
  width: 26rpx;
  height: 26rpx;
  flex-shrink: 0;
}

.wh-name {
  font-size: 24rpx;
  font-weight: 500;
  color: #e8edf7;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.hero-actions {
  display: flex;
  gap: 18rpx;
}

.round-btn {
  width: 64rpx;
  height: 64rpx;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.08);
  border: 1rpx solid rgba(255, 255, 255, 0.14);
  display: flex;
  align-items: center;
  justify-content: center;
  box-sizing: border-box;
}

.round-btn:active {
  background: rgba(255, 255, 255, 0.18);
}

.round-btn image {
  width: 30rpx;
  height: 30rpx;
}

/* 标题 */
.hero-title-row {
  display: flex;
  align-items: center;
  gap: 18rpx;
  margin-top: 40rpx;
}

.hero-title {
  font-size: 44rpx;
  font-weight: 600;
  color: #ffffff;
  letter-spacing: 1rpx;
  line-height: 1.2;
}

.hero-greet {
  display: block;
  margin-top: 16rpx;
  font-size: 24rpx;
  color: rgba(255, 255, 255, 0.55);
}

/* Hero 统计 */
.hero-stats {
  display: flex;
  margin-top: 40rpx;
  padding-bottom: 100rpx;
}

.hs {
  flex: 1;
}

.hs + .hs {
  border-left: 1rpx solid rgba(255, 255, 255, 0.14);
  padding-left: 32rpx;
}

.hs-label {
  display: block;
  font-size: 24rpx;
  color: rgba(255, 255, 255, 0.62);
}

.hs-value {
  display: flex;
  align-items: baseline;
  gap: 6rpx;
  margin-top: 12rpx;
}

.hs-num {
  font-size: 48rpx;
  font-weight: 600;
  color: #ffffff;
  line-height: 1.1;
  font-variant-numeric: tabular-nums;
}

.hs-unit {
  font-size: 22rpx;
  color: rgba(255, 255, 255, 0.45);
}

/* ========== 新建要货（上浮卡） ========== */
.quick-card {
  position: relative;
  margin: -64rpx 24rpx 0;
  background: #ffffff;
  border-radius: 16rpx;
  padding: 18rpx;
  border: 1rpx solid #f0eae4;
  box-shadow: 0 2rpx 8rpx rgba(30, 15, 5, 0.05);
}

.quick-cta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 26rpx 28rpx;
  border-radius: 12rpx;
  background: #0a2a66;
}

.quick-cta:active {
  opacity: 0.92;
}

.cta-left {
  display: flex;
  flex-direction: column;
}

.cta-title {
  font-size: 32rpx;
  font-weight: 700;
  color: #ffffff;
}

.cta-plus {
  width: 64rpx;
  height: 64rpx;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.18);
  color: #ffffff;
  font-size: 40rpx;
  font-weight: 300;
  display: flex;
  align-items: center;
  justify-content: center;
  line-height: 1;
  flex-shrink: 0;
}

/* ========== 区块 ========== */
.section {
  margin-top: 28rpx;
  padding: 0 24rpx;
}

.sec-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 2rpx 18rpx;
}

.sec-title-wrap {
  display: flex;
  align-items: center;
  gap: 12rpx;
  min-width: 0;
}

.sec-accent {
  width: 6rpx;
  height: 30rpx;
  border-radius: 999rpx;
  background: linear-gradient(180deg, #6d8bfb, #3b5bdb);
  flex-shrink: 0;
}

.sec-title {
  font-size: 32rpx;
  font-weight: 700;
  color: #1f2937;
  letter-spacing: 0.5rpx;
}

.sec-count {
  font-size: 20rpx;
  font-weight: 600;
  color: #3b5bdb;
  background: #e8edff;
  padding: 3rpx 12rpx;
  border-radius: 999rpx;
}

.sec-more {
  display: flex;
  align-items: center;
  gap: 4rpx;
  padding: 8rpx 14rpx 8rpx 18rpx;
  border-radius: 999rpx;
  background: #f4f6fa;
  flex-shrink: 0;
}

.sec-more text {
  font-size: 22rpx;
  color: #6b7280;
}

.go-caret {
  width: 10rpx;
  height: 10rpx;
  border-top: 2rpx solid #9aa3b2;
  border-right: 2rpx solid #9aa3b2;
  transform: rotate(45deg);
}

/* ========== 我的要货单 ========== */
.list-section {
  padding-bottom: 8rpx;
}

.list-head {
  background: #ffffff;
  border-radius: 20rpx;
  border: 1rpx solid #eef0f4;
  box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.04);
  padding: 24rpx 22rpx 20rpx;
  margin-bottom: 20rpx;
}

.filter-shell {
  background: #f2f4f8;
  border-radius: 999rpx;
  padding: 6rpx;
}

.filter-bar {
  white-space: nowrap;
}

.filter-inner {
  display: inline-flex;
  gap: 6rpx;
}

.filter-chip {
  padding: 12rpx 26rpx;
  border-radius: 999rpx;
  background: transparent;
  color: #6b7280;
  font-size: 24rpx;
  line-height: 1;
  transition: all 0.15s ease;
}

.filter-chip.active {
  background: #ffffff;
  color: #3b5bdb;
  font-weight: 600;
  box-shadow: 0 2rpx 8rpx rgba(17, 24, 39, 0.10);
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
  justify-content: space-between;
  gap: 16rpx;
  margin-top: 20rpx;
  padding-top: 20rpx;
  border-top: 1rpx solid #f3f5f9;
}

.qty {
  display: flex;
  align-items: baseline;
  gap: 2rpx;
}

.qty-label {
  font-size: 22rpx;
  color: #9aa3b2;
}

.qty-num {
  font-size: 32rpx;
  font-weight: 700;
  color: #1f2937;
  font-variant-numeric: tabular-nums;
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

/* 底部导航占位 */
.bottom-space {
  height: calc(140rpx + env(safe-area-inset-bottom));
}
</style>
