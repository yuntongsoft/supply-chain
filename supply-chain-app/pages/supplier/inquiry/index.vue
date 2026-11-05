<template>
  <view class="page">
    <!-- ========== 深色 Hero ========== -->
    <view class="hero">
      <image class="hero-bg" src="/static/images/hero-supplier.jpg" mode="aspectFill" />
      <view class="hero-mask"></view>
      <view class="status-pad" :style="statusPadStyle"></view>

      <view class="hero-content">
        <!-- 顶部：供应商名 + 消息 -->
        <view class="hero-top" :style="heroRowStyle">
          <view class="wh-pill">
            <image class="wh-ic" src="/static/icon/warehouse_white.png" mode="aspectFit" />
            <text class="wh-name">{{ supplierName }}</text>
          </view>
          <view class="hero-actions" :style="heroActionsStyle">
            <view class="round-btn" @tap="goNotice">
              <image src="/static/icon/bell_white.png" mode="aspectFit" />
            </view>
          </view>
        </view>

        <!-- 标题 + 状态 -->
        <view class="hero-title-row">
          <text class="hero-title">供应商工作台</text>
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

    <!-- ========== 询价单列表 ========== -->
    <view class="section">
      <view class="list-head">
        <view class="sec-title-wrap">
          <view class="sec-accent"></view>
          <text class="sec-title">询价单</text>
          <text v-if="stats.total > 0" class="sec-count">{{ stats.total }} 单</text>
        </view>
        <view class="filter-shell">
          <scroll-view class="filter-bar" scroll-x enhanced show-scrollbar="false">
            <view class="filter-inner">
              <view v-for="tab in statusTabs" :key="tab.value" class="filter-chip"
                :class="{ active: currentStatus === tab.value }" @tap="currentStatus = tab.value">
                {{ tab.label }}
              </view>
            </view>
          </scroll-view>
        </view>
      </view>

      <view class="order-list">
        <view
          v-for="(item, index) in list"
          :key="index"
          class="card"
          @tap="onCardTap(item)"
        >
          <!-- 标题 + 状态 -->
          <view class="card-head">
            <view class="head-main">
              <text class="card-title">{{ item.title }}</text>
              <text class="order-no">{{ item.orderNo }}</text>
            </view>
            <text class="tag" :class="'tag-' + getToneClass(item)">{{ item.displayStatus }}</text>
          </view>

          <!-- 需求信息 -->
          <view class="meta">
            <view class="meta-item" v-if="item.productSummary">
              <text class="meta-label">需求商品</text>
              <text class="meta-value">{{ item.productSummary }}</text>
            </view>
            <view class="meta-item" v-if="item.totalQuantity && item.inquiryMode !== '2'">
              <text class="meta-label">需求总量</text>
              <text class="meta-value">{{ item.totalQuantity }}</text>
            </view>
            <view class="meta-item" v-if="item.quotedPrice">
              <text class="meta-label">我的报价</text>
              <!-- 历史脏负价标注异常，避免被当成正常报价 -->
              <text class="meta-value price" :class="{ abnormal: isNegativePrice(item.quotedPrice) }">¥{{ item.quotedPrice }}<text v-if="isNegativePrice(item.quotedPrice)" class="abnormal-tag"> 异常</text></text>
            </view>
          </view>

          <!-- 底部操作 -->
          <view class="card-foot">
            <view class="deadline">
              <image class="deadline-ic" src="/static/icon/deadline.png" mode="aspectFit"></image>
              <text>{{ item.deadline }}</text>
              <text v-if="item.canQuote && item.countdown" class="countdown">{{ item.countdown }}</text>
            </view>
            <view v-if="item.canQuote" class="btn-primary" @tap.stop="goQuote(item.id)">立即报价</view>
            <view v-else-if="item.quoteSubmitTime" class="btn-line" @tap.stop="goQuoteDetail(item.id)">查看报价</view>
          </view>
        </view>

        <!-- 加载状态 -->
        <view v-if="loadingMore" class="load-tip">加载中...</view>
        <view v-else-if="!hasMore && list.length > 0 && !loading" class="load-tip">没有更多询价单了</view>

        <!-- 空态 -->
        <EmptyState v-if="list.length === 0 && !loading" title="暂无询价单" />
      </view>
    </view>

    <view class="bottom-space"></view>

    <!-- 自定义 TabBar -->
    <CustomTabBar ref="tabBarRef" />
  </view>
</template>

<script setup>
import { ref, computed, watch } from 'vue'
import { onShow, onPullDownRefresh, onReachBottom } from '@dcloudio/uni-app'
import CustomTabBar from '../../../components/CustomTabBar.vue'
import EmptyState from '../../../components/EmptyState.vue'
import { getSupplierInquiryList, getSupplierInquiryStats, getSupplierInfo } from '../../../utils/supplier-api'
import { applyStatusBar, getHeaderActionsStyle, getHeaderRowStyle, getStatusPadStyle } from '../../../utils/nav.js'

// hero 顶部主色：状态栏底色与之一致，避免系统色与页面色拼接
const HERO_TOP_COLOR = '#062832'

const tabBarRef = ref(null)
// 统计与列表筛选同源：total 含已过期/已关闭，四个分类只覆盖可筛选的四种状态
const stats = ref({ pending: 0, quoted: 0, won: 0, lost: 0, total: 0 })
// 列表筛选：与后端 status 参数口径一致
const currentStatus = ref('all')
const statusTabs = [
  { value: 'all', label: '全部' },
  { value: 'pending', label: '待报价' },
  { value: 'quoted', label: '已报价' },
  { value: 'won', label: '已中标' },
  { value: 'lost', label: '未中标' }
]
const list = ref([])
const loading = ref(false)
const loadingMore = ref(false)
const pageNum = ref(1)
const pageSize = ref(10)
const hasMore = ref(true)
const isRefreshing = ref(false)
const supplierName = ref('供应商')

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
  { label: '待报价', value: stats.value.pending },
  { label: '已报价', value: stats.value.quoted },
  { label: '已中标', value: stats.value.won },
  { label: '未中标', value: stats.value.lost }
])

// 历史脏报价（负价）识别，用于列表异常标注
function isNegativePrice(val) {
  const num = parseFloat(String(val).replace(/,/g, ''))
  return !isNaN(num) && num < 0
}

// 询价单状态映射
const INQUIRY_STATUS = {
  PENDING: '0',
  QUOTED: '1',
  EVALUATING: '2',
  COMPLETED: '3',
  CLOSED: '4',
  EXPIRED: '5'
}

// 报价状态映射
const QUOTE_STATUS = {
  PENDING: '0',
  QUOTED: '1',
  BIDDING: '2',
  WON: '3',
  LOST: '4',
  EXPIRED: '5',
  PARTIAL_WON: '6',
  CLOSED: '7'
}

// 判断是否可以报价
function canSubmitQuote(inquiryStatus, quoteStatus, quoteSubmitTime) {
  // 评标中（EVALUATING）已进入定标流程，再收新报价会导致评标结果与数据不一致
  const canQuoteStatus = [
    INQUIRY_STATUS.PENDING,
    INQUIRY_STATUS.QUOTED
  ].includes(inquiryStatus)
  const notQuoted = quoteStatus === QUOTE_STATUS.PENDING && !quoteSubmitTime
  return canQuoteStatus && notQuoted
}

// 获取显示状态文字
function getDisplayStatus(item) {
  const { inquiryStatus, quoteStatus, quoteSubmitTime } = item

  if (quoteSubmitTime) {
    switch (quoteStatus) {
      case QUOTE_STATUS.QUOTED:
        return '比价中'
      case QUOTE_STATUS.BIDDING:
        return '平台比价中'
      case QUOTE_STATUS.WON:
        return '已中标'
      case QUOTE_STATUS.LOST:
        return '未中标'
      case QUOTE_STATUS.EXPIRED:
        return '已过期'
      case QUOTE_STATUS.PARTIAL_WON:
        return '部分中标'
      case QUOTE_STATUS.CLOSED:
        return '已关闭'
      default:
        return '已报价'
    }
  }

  switch (inquiryStatus) {
    case INQUIRY_STATUS.PENDING:
      return '待报价'
    case INQUIRY_STATUS.QUOTED:
      return '询价中'
    case INQUIRY_STATUS.EVALUATING:
      return '评标中'
    case INQUIRY_STATUS.COMPLETED:
      return '已完成'
    case INQUIRY_STATUS.CLOSED:
      return '已关闭'
    case INQUIRY_STATUS.EXPIRED:
      return '已过期'
    default:
      return '未知'
  }
}

// 状态色调按报价状态码映射，不匹配中文文案（字典改词即错色）
function getToneClass(item) {
  if (item.canQuote) return 'blue'
  if (item.quoteStatus === QUOTE_STATUS.PARTIAL_WON) return 'purple'
  if (item.quoteStatus === QUOTE_STATUS.WON) return 'green'
  if (item.quoteStatus === QUOTE_STATUS.QUOTED || item.quoteStatus === QUOTE_STATUS.BIDDING) return 'orange'
  return 'gray'
}

// 整卡点击：可报价进报价页，已报价进详情页
function onCardTap(item) {
  if (item.canQuote) goQuote(item.id)
  else if (item.quoteSubmitTime) goQuoteDetail(item.id)
}

/**
 * 加载供应商信息
 */
async function loadSupplierInfo() {
  try {
    const res = await getSupplierInfo()
    if (res.code === 200 && res.data) {
      supplierName.value = res.data.supplierName || '供应商'
    }
  } catch (e) {
    console.error('加载供应商信息失败', e)
  }
}

/**
 * 加载统计数据
 */
async function loadStats() {
  try {
    const statsRes = await getSupplierInquiryStats()
    if (statsRes.code === 200) {
      stats.value = {
        pending: statsRes.data.pending || 0,
        quoted: statsRes.data.quoted || 0,
        won: statsRes.data.won || 0,
        lost: statsRes.data.lost || 0,
        total: statsRes.data.total || 0
      }
    }
  } catch (e) {
    console.error('加载统计数据失败', e)
  }
}

/**
 * 加载询价单列表
 */
// 请求序号：切换筛选时丢弃过期响应，避免旧列表覆盖新筛选结果
let listSeq = 0

async function loadList(isLoadMore = false) {
  if (isLoadMore) {
    if (loadingMore.value || !hasMore.value) return
    loadingMore.value = true
  } else {
    loading.value = true
    hasMore.value = true
  }

  const seq = ++listSeq
  const requestPage = isLoadMore ? pageNum.value + 1 : 1

  try {
    const params = {
      pageNum: requestPage,
      pageSize: pageSize.value
    }
    if (currentStatus.value !== 'all') {
      params.status = currentStatus.value
    }

    const res = await getSupplierInquiryList(params)

    if (seq !== listSeq) return

    if (res.code === 200) {
      const rawList = res.data.records || []
      const total = res.data.total || 0

      const formattedList = rawList.map(item => {
        const inquiryStatus = item.status?.toString() || ''
        const quoteStatus = item.quoteStatus?.toString() || ''
        const quoteSubmitTime = item.quoteSubmitTime
        const canQuote = canSubmitQuote(inquiryStatus, quoteStatus, quoteSubmitTime)

        return {
          ...item,
          inquiryStatus,
          quoteStatus,
          canQuote,
          displayStatus: getDisplayStatus({
            inquiryStatus,
            quoteStatus,
            quoteSubmitTime
          }),
          title: item.title || '采购询价单',
          productSummary: item.productSummary || '',
          totalQuantity: item.totalQuantity ? item.totalQuantity.toString() : '',
          deadline: item.deadlineText || item.deadline,
          countdown: item.countdown,
          quotedPrice: item.quotedPrice !== null && item.quotedPrice !== undefined && item.quotedPrice !== ''
            ? Number(item.quotedPrice).toLocaleString()
            : null
        }
      })

      if (isLoadMore) {
        list.value = [...list.value, ...formattedList]
      } else {
        list.value = formattedList
      }

      pageNum.value = requestPage
      hasMore.value = list.value.length < total
    }
  } catch (e) {
    if (seq !== listSeq) return
    console.error('加载询价数据失败', e)
    // request 层已弹后端 msg，这里只兜本地异常
    if (!e || !e.code) uni.showToast({ title: '加载失败', icon: 'none' })
  } finally {
    if (isLoadMore) {
      loadingMore.value = false
    } else if (seq === listSeq) {
      loading.value = false
    }
  }
}

// 筛选变化：回到第一页重新查询
watch(currentStatus, () => {
  loadList(false)
})

/**
 * 加载更多
 */
function loadMore() {
  if (hasMore.value && !loadingMore.value && !loading.value) {
    loadList(true)
  }
}

/**
 * 下拉刷新
 */
async function onRefresh() {
  isRefreshing.value = true
  await Promise.all([loadList(false), loadStats(), loadSupplierInfo()])
  isRefreshing.value = false
  uni.stopPullDownRefresh()
  uni.showToast({ title: '刷新成功', icon: 'success' })
}

// 页面级下拉刷新 / 触底加载
onPullDownRefresh(() => {
  onRefresh()
})

onReachBottom(() => {
  loadMore()
})

/**
 * 加载所有数据
 */
async function loadData() {
  await Promise.all([loadList(false), loadStats(), loadSupplierInfo()])
}

function goQuote(id) {
  uni.navigateTo({ url: '/pages/supplier/quote/index?id=' + id })
}

function goQuoteDetail(id) {
  uni.navigateTo({ url: '/pages/supplier/quote/detail?inquiryId=' + id })
}

// 页面显示时刷新
function onPageShow() {
  pageNum.value = 1
  hasMore.value = true
  // 状态栏底色与 hero 顶部同色，避免两种色调拼接
  applyStatusBar({ background: HERO_TOP_COLOR, light: true })
  loadData()
  if (tabBarRef.value) {
    tabBarRef.value.onPageShow()
  }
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
  background: #062832;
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
  background: linear-gradient(104deg, rgba(4, 34, 44, 0.93) 0%, rgba(10, 92, 112, 0.72) 46%, rgba(32, 172, 192, 0.30) 100%);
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
  gap: 12rpx;
  height: 68rpx;
  padding: 0 24rpx 0 20rpx;
  background: rgba(255, 255, 255, 0.08);
  border: 1rpx solid rgba(255, 255, 255, 0.14);
  border-radius: 34rpx;
  max-width: 62%;
}

.wh-pill:active {
  background: rgba(255, 255, 255, 0.16);
}

.wh-ic {
  width: 34rpx;
  height: 34rpx;
  flex-shrink: 0;
}

.wh-name {
  font-size: 26rpx;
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
  width: 68rpx;
  height: 68rpx;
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
  width: 36rpx;
  height: 36rpx;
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
  padding-bottom: 40rpx;
}

.hs {
  flex: 1;
}

.hs + .hs {
  border-left: 1rpx solid rgba(255, 255, 255, 0.14);
  /* 统计由 3 项扩为 4 项，收窄间距避免窄屏换行 */
  padding-left: 20rpx;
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
  font-size: 44rpx;
  font-weight: 600;
  color: #ffffff;
  line-height: 1.1;
  font-variant-numeric: tabular-nums;
}

.hs-unit {
  font-size: 22rpx;
  color: rgba(255, 255, 255, 0.45);
}

/* ========== 询价单列表 ========== */
.section {
  margin-top: 28rpx;
  padding: 0 24rpx;
}

.list-head {
  display: flex;
  flex-direction: column;
  background: #ffffff;
  border-radius: 20rpx;
  border: 1rpx solid #eef0f4;
  box-shadow: 0 4rpx 16rpx rgba(17, 24, 39, 0.04);
  padding: 24rpx;
  margin-bottom: 20rpx;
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

.filter-shell {
  margin-top: 18rpx;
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

.card {
  background: #ffffff;
  border-radius: 16rpx;
  padding: 26rpx;
  margin-bottom: 18rpx;
  border: 1rpx solid #edeff3;
}

.card:active {
  background: #fafbfc;
}

/* 标题行 */
.card-head {
  display: flex;
  align-items: flex-start;
  gap: 16rpx;
}

.head-main {
  flex: 1;
  min-width: 0;
}

.card-title {
  display: block;
  font-size: 30rpx;
  font-weight: 600;
  color: #111827;
  line-height: 1.4;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.order-no {
  display: block;
  margin-top: 6rpx;
  font-size: 22rpx;
  color: #a2a9b6;
}

/* 状态标签 */
.tag {
  padding: 6rpx 16rpx;
  border-radius: 8rpx;
  font-size: 22rpx;
  font-weight: 500;
  flex-shrink: 0;
  line-height: 1.5;
}

.tag-blue { background: #eef3ff; color: #3b5bdb; }
.tag-green { background: #e9f9f1; color: #0e9f6e; }
.tag-orange { background: #fff4e5; color: #d97706; }
.tag-purple { background: #f3efff; color: #7c4dff; }
.tag-gray { background: #f3f4f6; color: #8a94a6; }

/* 需求信息 */
.meta {
  padding: 20rpx 0 4rpx;
  display: flex;
  flex-wrap: wrap;
  gap: 12rpx 40rpx;
}

.meta-item {
  display: flex;
  align-items: baseline;
  gap: 12rpx;
  min-width: 0;
}

.meta-label {
  font-size: 22rpx;
  color: #98a2b3;
  flex-shrink: 0;
}

.meta-value {
  font-size: 26rpx;
  color: #374151;
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.meta-value.price {
  color: #0e9f6e;
  font-weight: 600;
}

/* 历史脏数据（负价）标注 */
.meta-value.abnormal {
  color: #d93025;
}

.abnormal-tag {
  margin-left: 6rpx;
  padding: 2rpx 8rpx;
  font-size: 20rpx;
  font-weight: normal;
  color: #d93025;
  background: #fdecea;
  border-radius: 6rpx;
}

/* 底部 */
.card-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
  margin-top: 24rpx;
  padding-top: 24rpx;
  border-top: 1rpx solid #f2f4f7;
}

.deadline {
  display: flex;
  align-items: center;
  gap: 8rpx;
  font-size: 22rpx;
  color: #98a2b3;
  flex: 1;
  min-width: 0;
}

.deadline-ic {
  width: 26rpx;
  height: 26rpx;
  opacity: 0.75;
  flex-shrink: 0;
}

.countdown {
  color: #d97706;
  font-weight: 600;
  margin-left: 4rpx;
  flex-shrink: 0;
}

.btn-primary {
  height: 60rpx;
  padding: 0 28rpx;
  border-radius: 12rpx;
  background: #3b5bdb;
  color: #ffffff;
  font-size: 24rpx;
  font-weight: 600;
  display: flex;
  align-items: center;
  flex-shrink: 0;
}

.btn-primary:active {
  opacity: 0.85;
}

.btn-line {
  height: 60rpx;
  padding: 0 28rpx;
  border-radius: 12rpx;
  border: 1rpx solid #dde1e8;
  color: #4b5563;
  font-size: 24rpx;
  font-weight: 500;
  display: flex;
  align-items: center;
  background: #ffffff;
  flex-shrink: 0;
}

.btn-line:active {
  background: #f7f8fa;
}

/* 加载提示 */
.load-tip {
  text-align: center;
  padding: 24rpx 0;
  font-size: 22rpx;
  color: #a2a9b6;
}

/* 底部导航占位 */
.bottom-space {
  height: calc(140rpx + env(safe-area-inset-bottom));
}
</style>
