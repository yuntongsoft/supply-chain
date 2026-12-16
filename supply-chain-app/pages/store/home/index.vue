<template>
  <view class="page">
    <!-- ========== 深色 Hero ========== -->
    <view class="hero">
      <image class="hero-bg" src="/static/images/hero-store.jpg" mode="aspectFill" />
      <view class="hero-mask"></view>
      <view class="status-pad" :style="statusPadStyle"></view>

      <view class="hero-content">
        <view class="hero-top" :style="heroRowStyle">
          <view class="wh-pill">
            <ScIcon name="store" :size="26" color="#ffffff" :stroke="1.7" />
            <text class="wh-name">{{ currentStore }}</text>
          </view>
          <view class="hero-actions" :style="heroActionsStyle">
            <view class="round-btn" hover-class="round-btn-hover" :hover-stay-time="60" @tap="goMessage">
              <ScIcon name="bell" :size="34" color="#ffffff" :stroke="1.9" />
              <text v-if="unread > 0" class="bell-badge">{{ unread > 99 ? '99+' : unread }}</text>
            </view>
          </view>
        </view>

        <text class="hero-title">门店工作台</text>

        <text class="hero-greet">{{ greeting }} · {{ dateText }}</text>

        <view class="hero-stats">
          <view class="hs" v-for="s in heroStats" :key="s.label" @tap="openPage(s.page)">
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
      <view class="quick-cta" hover-class="quick-cta-hover" :hover-stay-time="60" @tap="goNewOrder">
        <view class="cta-left">
          <text class="cta-title">新建要货单</text>
          <text class="cta-sub">选商品、填数量，提交后跟踪审核与到货</text>
        </view>
        <view class="cta-action">
          <ScIcon name="plus" :size="30" color="#ffffff" :stroke="2.2" />
        </view>
      </view>
    </view>

    <!-- ========== 待办提醒 ========== -->
    <view class="section">
      <view class="sec-head">
        <text class="sec-title">待办提醒</text>
      </view>

      <view class="todo-card">
        <view v-for="t in todos" :key="t.label" class="todo-row" hover-class="row-hover" :hover-stay-time="60"
          @tap="openPage(t.page)">
          <ScIcon :name="t.icon" :tone="t.tone" :size="40" :tile="50" :radius="15" solid />
          <view class="todo-main">
            <text class="todo-label">{{ t.label }}</text>
            <text class="todo-sub">{{ t.sub }}</text>
          </view>
          <text class="todo-num">{{ t.count }}</text>
          <view class="go-caret"></view>
        </view>
        <view v-if="!todos.length" class="todo-empty">
          <text>没有待处理事项，可以去提交一张要货单</text>
        </view>
      </view>
    </view>

    <!-- ========== 门店业务 ========== -->
    <view class="section">
      <view class="sec-head">
        <text class="sec-title">门店业务</text>
      </view>
      <view class="grid-card">
        <view class="grid-item" v-for="g in gridItems" :key="g.label" hover-class="grid-item-hover"
          :hover-stay-time="60" @tap="openPage(g.page)">
          <view class="grid-icon">
            <ScIcon :name="g.icon" :tone="g.tone" :size="48" :tile="96" :radius="24" solid />
          </view>
          <text class="grid-label">{{ g.label }}</text>
        </view>
      </view>
    </view>

    <!-- ========== 未完结的要货：完整清单在「要货」tab，这里只留最近几张 ========== -->
    <view class="section" v-if="recentRequests.length">
      <view class="sec-head">
        <text class="sec-title">进行中的要货</text>
        <view class="sec-more" @tap="openPage('/pages/store/index/index')">
          <text>全部要货单</text>
          <view class="go-caret"></view>
        </view>
      </view>
      <view class="req-card">
        <view v-for="o in recentRequests" :key="o.id" class="req-row" hover-class="row-hover" :hover-stay-time="60"
          @tap="goRequest(o)">
          <view class="req-main">
            <text class="req-summary">{{ o.summary }}</text>
            <text class="req-meta">{{ o.orderNo }} · {{ o.dateText }}</text>
          </view>
          <text class="tag" :class="tagClassOf(o.status)">{{ o.statusLabel }}</text>
          <view class="go-caret"></view>
        </view>
      </view>
    </view>

    <view class="bottom-space"></view>

    <!-- 自定义 TabBar -->
    <CustomTabBar ref="tabBarRef" />
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onShow, onPullDownRefresh } from '@dcloudio/uni-app'
import CustomTabBar from '../../../components/CustomTabBar.vue'
import ScIcon from '../../../components/ScIcon.vue'
import {
  getPurchaseRequestList,
  getPurchaseOrderStatistics,
  getStoreAbnormalStats,
  getStoreStocktakeList,
  getStoreTransferList,
  getUnreadCount
} from '../../../utils/store-api'
import { getPendingReceivingList } from '../../../utils/store-receipt-api'
import { getDictLabel } from '../../../utils/dict'
import {
  STORE_TAB_PATHS,
  applyStatusBar,
  getHeaderActionsStyle,
  getHeaderRowStyle,
  getStatusPadStyle
} from '../../../utils/nav.js'

// hero 顶部主色：与「要货」tab 同色，切 tab 时状态栏不跳色
const HERO_TOP_COLOR = '#2a1408'

const tabBarRef = ref(null)
const stats = ref({ receipt: 0, inProgress: 0, abnormal: 0, transfer: 0, stocktake: 0, rejected: 0 })
const recentRequests = ref([])
// 铃铛角标：与消息列表的未读点同一口径（sys_notification.is_read = 0）
const unread = ref(0)

const heroActionsStyle = ref(getHeaderActionsStyle())
const statusPadStyle = ref(getStatusPadStyle())
const heroRowStyle = ref(getHeaderRowStyle())

// 门店名取登录时写入的 userInfo 快照，首页不再为它单独发一次 getStoreInfo
const currentStore = computed(() => {
  const u = uni.getStorageSync('userInfo') || {}
  return u.storeName || '门店'
})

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

// 概览指标：每一项都要与落点页面的列表同口径，所以落点一律带筛选参数
const heroStats = computed(() => [
  { label: '待收货', value: stats.value.receipt, page: '/pages/store/receipt/index?status=4' },
  { label: '采购进行中', value: stats.value.inProgress, page: '/pages/store/inquiry/index' },
  { label: '待处理异常', value: stats.value.abnormal, page: '/pages/store/mine/my-abnormals?status=0' }
])

// 待办只放门店动手就能清零的事，每行与落点列表的同一个筛选共用请求；
// 「待处理异常」不在这里：门店只能提报异常，处理与结案在总部，宫格里已有入口
const todos = computed(() => {
  const list = []
  if (stats.value.receipt > 0) {
    list.push({
      label: '待收货', sub: '总部已发货，等待门店验收', icon: 'truck', tone: 'teal',
      count: stats.value.receipt,
      page: '/pages/store/receipt/index?status=4'
    })
  }
  if (stats.value.transfer > 0) {
    list.push({
      label: '调拨待收货', sub: '调出或调入的调拨单等待确认收货', icon: 'transfer', tone: 'teal',
      count: stats.value.transfer,
      page: '/pages/store/transfer/index?status=1'
    })
  }
  if (stats.value.stocktake > 0) {
    list.push({
      label: '盘点未提交', sub: '明细还在草稿里，提交后总部才能审', icon: 'clipboard-check', tone: 'teal',
      count: stats.value.stocktake,
      page: '/pages/store/stocktake/index?status=4'
    })
  }
  if (stats.value.rejected > 0) {
    list.push({
      label: '要货被驳回', sub: '看过驳回原因后这条提醒就会消失', icon: 'clipboard-x', tone: 'amber',
      count: stats.value.rejected,
      page: '/pages/store/index/index?status=2'
    })
  }
  return list
})

// 宫格只放 tab 之外的业务面，且不带计数徽标：每个徽标都是一次额外请求，
// 概览数字已经在 hero 出过一次。色按业务域分：仓储流转 teal、订单 amber、异常 red
const gridItems = [
  { label: '库存管理', icon: 'layers', tone: 'teal', page: '/pages/store/inventory/index' },
  { label: '入库管理', icon: 'box-in', tone: 'teal', page: '/pages/store/inbound/index' },
  { label: '出库管理', icon: 'box-out', tone: 'teal', page: '/pages/store/outbound/index' },
  { label: '销售管理', icon: 'bag', tone: 'amber', page: '/pages/store/sale/index' },
  { label: '盘点管理', icon: 'clipboard-check', tone: 'teal', page: '/pages/store/stocktake/index' },
  { label: '调拨管理', icon: 'transfer', tone: 'teal', page: '/pages/store/transfer/index' },
  { label: '异常管理', icon: 'alert-triangle', tone: 'red', page: '/pages/store/mine/my-abnormals' }
]

function tagClassOf(status) {
  return { 0: 'tag-orange', 1: 'tag-green', 2: 'tag-red', 3: 'tag-gray' }[String(status)] || 'tag-blue'
}

// tab 页之间必须 reLaunch，否则页面栈里堆多个 tab 页，返回时会退回上一个 tab
function openPage(url) {
  const path = String(url).split('?')[0]
  if (STORE_TAB_PATHS.indexOf(path) >= 0) {
    uni.reLaunch({ url, fail: () => uni.navigateTo({ url }) })
    return
  }
  uni.navigateTo({ url })
}

function goMessage() {
  uni.navigateTo({ url: '/pages/store/inquiry/message' })
}

function goNewOrder() {
  uni.navigateTo({ url: '/pages/store/inquiry/new' })
}

function goRequest(order) {
  uni.navigateTo({
    url: `/pages/store/inquiry/detail?id=${order.id}&requestNo=${order.orderNo}`
  })
}

async function loadHomeData() {
  const [receiptRes, orderRes, abnormalRes, transferRes, stocktakeRes, rejectedRes, recentRes, unreadRes] = await Promise.all([
    // 每个计数都与落点列表共用同一组筛选参数，数字才和点进去看到的条数一致
    getPendingReceivingList({ pageNum: 1, pageSize: 1, status: '4' }).catch(() => null),
    getPurchaseOrderStatistics().catch(() => null),
    getStoreAbnormalStats().catch(() => null),
    getStoreTransferList({ pageNum: 1, pageSize: 1, status: '1' }).catch(() => null),
    getStoreStocktakeList({ pageNum: 1, pageSize: 1, status: '4' }).catch(() => null),
    // 驳回是终态：门店看过原因之后就不该再占着待办
    getPurchaseRequestList({ pageNum: 1, pageSize: 1, status: '2', rejectedUnread: 1 }).catch(() => null),
    // 取最近 12 条再筛「待审核/审核通过」：只按 3 条取时，开头几条恰是驳回或撤回单会让这块整个空掉
    getPurchaseRequestList({ pageNum: 1, pageSize: 12 }).catch(() => null),
    getUnreadCount().catch(() => null)
  ])

  const totalOf = (res) => (res && res.code === 200 && res.data ? res.data.total || 0 : 0)
  const orderStats = orderRes && orderRes.code === 200 ? orderRes.data || {} : {}
  const abnormalStats = abnormalRes && abnormalRes.code === 200 ? abnormalRes.data || {} : {}

  stats.value = {
    receipt: totalOf(receiptRes),
    inProgress: orderStats.inProgress || 0,
    abnormal: abnormalStats.pending || 0,
    transfer: totalOf(transferRes),
    stocktake: totalOf(stocktakeRes),
    rejected: totalOf(rejectedRes)
  }
  // 这个接口的 data 是标量计数，不是分页对象
  unread.value = unreadRes && unreadRes.code === 200 ? Number(unreadRes.data) || 0 : 0

  const records = recentRes && recentRes.code === 200 && recentRes.data
    ? recentRes.data.records || []
    : []
  // 待审核与审核通过都还没走完到货，已驳回/已撤回的单在待办里另有入口，不重复列
  recentRequests.value = records
    .filter((item) => String(item.status) === '0' || String(item.status) === '1')
    .slice(0, 3)
    .map((item) => {
      const items = item.items || []
      return {
        id: item.id,
        orderNo: item.requestNo,
        summary: items.length ? `${items[0].productName} 等 ${items.length} 项` : '查看详情',
        // 后端固定下发 yyyy-MM-dd HH:mm:ss，截 MM-DD 即可，不必过 Date 解析
        dateText: String(item.submitTime || item.createTime || '').slice(5, 10),
        status: item.status,
        statusLabel: getDictLabel('purchase_request_status', item.status, item.status)
      }
    })
}

onShow(() => {
  if (tabBarRef.value) {
    tabBarRef.value.onPageShow()
  }
  // 状态栏底色与 hero 同色，深色文字底配白字
  applyStatusBar({ background: HERO_TOP_COLOR, light: true })
  loadHomeData()
})

// pages.json 已开启下拉刷新，缺少该回调会一直停在「刷新中」
onPullDownRefresh(async () => {
  await loadHomeData()
  uni.stopPullDownRefresh()
})
</script>

<style scoped>
.page {
  min-height: 100vh;
  background: #f5f6f8;
  box-sizing: border-box;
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
/* 顶部行高由原生胶囊决定，去掉这里的上内边距，避免把整行压低 */
.hero-content {
  padding-top: 0;
}
/* #endif */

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
  position: relative;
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

.round-btn-hover {
  background: rgba(255, 255, 255, 0.18);
}

/* 角标压在按钮右上角：铃铛只有 34rpx，数字挤在按钮里会把图形顶歪 */
.bell-badge {
  position: absolute;
  top: -8rpx;
  right: -10rpx;
  min-width: 30rpx;
  height: 30rpx;
  padding: 0 7rpx;
  box-sizing: border-box;
  border-radius: 999rpx;
  background: #e5484d;
  color: #ffffff;
  font-size: 19rpx;
  line-height: 30rpx;
  text-align: center;
  font-variant-numeric: tabular-nums;
  box-shadow: 0 2rpx 8rpx rgba(10, 20, 46, 0.35);
}

.hero-title {
  display: block;
  margin-top: 40rpx;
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

.hero-stats {
  display: flex;
  margin-top: 40rpx;
  padding-bottom: 104rpx;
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
/* 只留一层卡：白卡里再套一条深色按钮，边框和圆角会互相咬，主操作看着像二级控件 */
.quick-card {
  position: relative;
  margin: -64rpx 24rpx 0;
}

.quick-cta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 30rpx 28rpx 30rpx 32rpx;
  border-radius: 24rpx;
  background: linear-gradient(135deg, #4f76f6, #3b5bdb);
  box-shadow: 0 12rpx 32rpx rgba(10, 20, 46, 0.18);
  transition: opacity 0.15s ease;
}

.quick-cta-hover {
  opacity: 0.92;
}

.cta-left {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.cta-title {
  font-size: 32rpx;
  font-weight: 600;
  color: #ffffff;
}

.cta-sub {
  margin-top: 8rpx;
  font-size: 22rpx;
  color: rgba(255, 255, 255, 0.72);
}

.cta-action {
  margin-left: 20rpx;
  width: 56rpx;
  height: 56rpx;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.2);
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

/* ========== 区块 ========== */
.section {
  margin-top: 28rpx;
  padding: 0 24rpx;
}

.sec-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  padding: 0 2rpx 18rpx;
}

.sec-title {
  font-size: 32rpx;
  font-weight: 600;
  color: #1f2937;
  letter-spacing: 0.5rpx;
}

/* 次级入口写成文字链而不是灰底胶囊：宫格与待办已经各有色块，标题行再压一层底就只剩噪声 */
.sec-more {
  display: flex;
  align-items: center;
  gap: 4rpx;
  flex-shrink: 0;
}

.sec-more text {
  font-size: 24rpx;
  color: #9aa3b2;
}

.go-caret {
  width: 10rpx;
  height: 10rpx;
  border-top: 2rpx solid #9aa3b2;
  border-right: 2rpx solid #9aa3b2;
  transform: rotate(45deg);
  flex-shrink: 0;
}

/* ========== 待办提醒 ========== */
.todo-card {
  background: #ffffff;
  border-radius: 24rpx;
  border: 1rpx solid #eef0f4;
  padding: 4rpx 24rpx;
}

.todo-row {
  display: flex;
  align-items: center;
  padding: 24rpx 0;
}

.todo-row + .todo-row {
  border-top: 1rpx solid #f2f4f8;
}

.row-hover {
  opacity: 0.85;
}

.todo-main {
  flex: 1;
  min-width: 0;
  margin-left: 20rpx;
  display: flex;
  flex-direction: column;
}

.todo-label {
  font-size: 28rpx;
  font-weight: 500;
  color: #1f2937;
}

.todo-sub {
  margin-top: 6rpx;
  font-size: 22rpx;
  color: #9aa3b2;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.todo-num {
  margin-left: 20rpx;
  font-size: 36rpx;
  font-weight: 600;
  color: #e8590c;
  font-variant-numeric: tabular-nums;
}

.todo-row .go-caret {
  margin-left: 20rpx;
}

.todo-empty {
  padding: 40rpx 0;
  text-align: center;
}

.todo-empty text {
  font-size: 24rpx;
  color: #9aa3b2;
}

/* ========== 门店业务宫格 ========== */
.grid-card {
  background: #ffffff;
  border-radius: 24rpx;
  padding: 12rpx 8rpx 14rpx;
  display: flex;
  flex-wrap: wrap;
  border: 1rpx solid #eef0f4;
}

.grid-item {
  width: 25%;
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 20rpx 0 22rpx;
}

.grid-item-hover .grid-icon {
  transform: scale(0.94);
}

.grid-icon {
  position: relative;
  width: 96rpx;
  height: 96rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: transform 0.15s ease;
}

.grid-label {
  font-size: 22rpx;
  color: #3f4756;
  margin-top: 12rpx;
  text-align: center;
}

/* ========== 进行中的要货 ========== */
.req-card {
  background: #ffffff;
  border-radius: 24rpx;
  border: 1rpx solid #eef0f4;
  padding: 4rpx 24rpx;
}

.req-row {
  display: flex;
  align-items: center;
  padding: 24rpx 0;
}

.req-row + .req-row {
  border-top: 1rpx solid #f2f4f8;
}

.req-main {
  flex: 1;
  min-width: 0;
  margin-right: 16rpx;
  display: flex;
  flex-direction: column;
}

.req-summary {
  font-size: 28rpx;
  font-weight: 500;
  color: #1f2937;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.req-meta {
  margin-top: 6rpx;
  font-size: 22rpx;
  color: #9aa3b2;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.req-row .tag {
  padding: 6rpx 16rpx;
  border-radius: 999rpx;
  font-size: 22rpx;
  font-weight: 500;
  flex-shrink: 0;
  line-height: 1.5;
}

.req-row .go-caret {
  margin-left: 18rpx;
}

.tag-blue { background: #e8edff; color: #3b5bdb; }
.tag-green { background: #e9f9f1; color: #0e9f6e; }
.tag-orange { background: #fff4e5; color: #b45309; }
.tag-red { background: #fdeceb; color: #e5484d; }
.tag-gray { background: #f3f4f6; color: #8a94a6; }

/* 底部导航占位 */
.bottom-space {
  height: calc(140rpx + env(safe-area-inset-bottom));
}
</style>
