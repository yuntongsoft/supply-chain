<template>
  <view class="page">
    <!-- 浅色头部：供应商主题插图 + 底部渐隐 -->
    <view class="head">
      <image class="head-bg" src="/static/images/mine-supplier.jpg" mode="aspectFill" />
      <view class="head-tint"></view>
      <view class="head-fade"></view>
      <view class="head-glow"></view>
      <view class="status-pad" :style="statusPadStyle"></view>

      <view class="head-bar" :style="headBarRowStyle">
        <text class="head-title">我的</text>
        <view class="gear" :style="gearStyle" hover-class="gear-hover" :hover-stay-time="60" @tap="goSettings">
          <ScIcon name="settings" :size="34" color="#5c6679" :stroke="1.8" />
        </view>
      </view>

      <view class="profile">
        <view class="avatar" hover-class="avatar-hover" :hover-stay-time="60" @tap="goSettings">
          <image src="/static/logo.png" mode="aspectFill" />
        </view>
        <view class="pinfo">
          <view class="pname-row">
            <text class="pname">{{ supplierInfo.supplierName || '供应商' }}</text>
            <text class="ptag ptag-supplier">{{ getLevelLabel(supplierInfo.level) }}</text>
          </view>
          <text class="psub">{{ supplierInfo.contactName || '未设置联系人' }}{{ supplierInfo.phone ? ' · ' + supplierInfo.phone : '' }}</text>
        </view>
      </view>
    </view>

    <!-- 菜单 -->
    <view class="body">
      <view class="group" v-for="g in menuGroups" :key="g.title">
        <view class="g-head">
          <view class="g-bar"></view>
          <text class="g-title">{{ g.title }}</text>
        </view>
        <view class="card">
          <view class="cell" v-for="it in g.items" :key="it.label"
            hover-class="cell-hover" :hover-stay-time="60" @tap="it.action">
            <ScIcon class="cell-icon" :name="it.icon" :size="40" :stroke="1.8" />
            <text class="cell-text">{{ it.label }}</text>
            <view class="cell-badge" v-if="it.badge && it.badge > 0">{{ it.badge }}</view>
            <view class="sc-arrow"></view>
          </view>
        </view>
      </view>

      <view class="logout" hover-class="logout-hover" :hover-stay-time="60" @tap="handleLogout">退出登录</view>
      <text class="version">供应链协同采购平台 v1.0.0</text>
    </view>

    <!-- 自定义 TabBar -->
    <CustomTabBar ref="tabBarRef" />
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onShow, onPullDownRefresh } from '@dcloudio/uni-app'
import CustomTabBar from '../../../components/CustomTabBar.vue'
import ScIcon from '../../../components/ScIcon.vue'
import { getSupplierInfo, getUnreadCount, supplierLogout } from '../../../utils/supplier-api'
import { applyStatusBar, getHeaderActionsStyle, getHeaderRowStyle, getStatusPadStyle } from '../../../utils/nav.js'

// 头部顶端实际渲染色（插图 + head-tint 叠加后的结果），
// 状态栏底色必须取这个值，直接取插图原色会重新出现一条浅色拼接带
const HEAD_TOP_COLOR = '#bfe0e1'
// 右上角齿轮避让小程序胶囊
const gearStyle = ref(getHeaderActionsStyle())
// 状态栏占位用真实高度，避免固定 25px 把头部基准顶偏
const statusPadStyle = ref(getStatusPadStyle())
// 头部行高与胶囊一致，齿轮与胶囊同高
const headBarRowStyle = ref(getHeaderRowStyle())

const tabBarRef = ref(null)

const supplierInfo = ref({
  supplierName: '',
  level: '',
  contactName: '',
  phone: ''
})

const unreadCount = ref(0)

const menuGroups = computed(() => [
  {
    title: '常用功能',
    items: [
      { label: '消息通知', icon: 'bell', badge: unreadCount.value, action: () => goPage('消息通知') },
      { label: '异常管理', icon: 'alert-triangle', action: goAbnormal }
    ]
  },
  {
    title: '通用设置',
    items: [
      { label: '关于我们', icon: 'info', action: goAbout },
      { label: '隐私政策', icon: 'shield-lock', action: goPrivacy }
    ]
  }
])

async function fetchSupplierInfo() {
  try {
    const res = await getSupplierInfo()
    if (res.code === 200 && res.data) {
      supplierInfo.value = {
        supplierName: res.data.supplierName || '',
        level: res.data.level || '',
        contactName: res.data.contactName || '',
        phone: res.data.phone || ''
      }
    }
  } catch (e) {
    console.error('获取供应商信息失败', e)
  }
}

function getLevelLabel(level) {
  const map = {
    'A': 'A级供应商',
    'B': 'B级供应商',
    'C': 'C级供应商'
  }
  return map[level] || '认证供应商'
}

async function fetchUnread() {
  try {
    const res = await getUnreadCount()
    // data 是标量计数；读失败留 0，不影响供应商看菜单
    unreadCount.value = res && res.code === 200 ? Number(res.data) || 0 : 0
  } catch (e) {
    console.error('获取未读消息数失败', e)
  }
}

function goSettings() {
  uni.navigateTo({ url: '/pages/supplier/profile/settings' })
}

function goAbout() {
  uni.navigateTo({ url: '/pages/supplier/profile/about' })
}

function goPrivacy() {
  uni.navigateTo({ url: '/pages/supplier/profile/privacy' })
}

function goPage(name) {
  if (name === '消息通知') {
    uni.navigateTo({ url: '/pages/supplier/notification/index' })
  }
}

function goAbnormal() {
  uni.navigateTo({ url: '/pages/supplier/fulfillment/abnormal' })
}

function handleLogout() {
  uni.showModal({
    title: '提示',
    content: '确定退出登录吗？',
    confirmColor: '#ef4444',
    success: async (res) => {
      if (res.confirm) {
        try {
          await supplierLogout()
        } catch (e) {
          console.error('退出登录失败', e)
        } finally {
          uni.clearStorageSync()
          uni.reLaunch({ url: '/pages/login/index' })
        }
      }
    }
  })
}

onShow(() => {
  if (tabBarRef.value) {
    tabBarRef.value.onPageShow()
  }
  // 状态栏底色与浅色头部同色，深色文字
  applyStatusBar({ background: HEAD_TOP_COLOR, light: false })
  fetchSupplierInfo()
  fetchUnread()
})

// pages.json 已开启下拉刷新，缺少该回调会一直停在「刷新中」
onPullDownRefresh(async () => {
  await Promise.all([fetchSupplierInfo(), fetchUnread()])
  uni.stopPullDownRefresh()
})
</script>
<style scoped>
.page {
  min-height: 100vh;
  background: #f5f6f8;
  display: flex;
  flex-direction: column;
  box-sizing: border-box;
  /* 底部为 tabbar 让位：108rpx 栏高 + 24rpx 呼吸 */
  padding-bottom: calc(132rpx + constant(safe-area-inset-bottom));
  padding-bottom: calc(132rpx + env(safe-area-inset-bottom));
}

/* ========== 头部 ========== */
.head {
  position: relative;
  flex-shrink: 0;
  overflow: hidden;
  /* 插图加载前/失败时的兜底渐变，与插图同色系 */
  background: linear-gradient(180deg, #d6ecef 0%, #e8f3f6 46%, #f5f6f8 100%);
}

/* 头部插图铺底：WXSS 不支持 background: url() 引本地图，必须用 image 图层 */
.head-bg {
  position: absolute;
  left: 0;
  top: 0;
  width: 100%;
  height: 100%;
  z-index: 0;
}

/* 供应商身份色薄雾：插图左上半部接近白，与页面底色明度几乎相同，
   头部边界会整个消失。叠一层极轻的青绿把头部"立"起来，又不压过线稿。
   用垂直渐变（非斜向），保证状态栏整条横向颜色一致，App 端才能用一个色值对齐 */
.head-tint {
  position: absolute;
  left: 0;
  right: 0;
  top: 0;
  height: 100%;
  background: linear-gradient(180deg, rgba(14, 148, 176, 0.14) 0%, rgba(14, 148, 176, 0.05) 32%, rgba(14, 148, 176, 0) 62%);
  pointer-events: none;
  z-index: 1;
}

/* 底部向页面底色 #f5f6f8 渐隐，与下方内容无缝衔接 */
.head-fade {
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  height: 160rpx;
  background: linear-gradient(180deg, rgba(245, 246, 248, 0) 0%, #f5f6f8 100%);
  pointer-events: none;
  z-index: 2;
}

.head-glow {
  position: absolute;
  top: -180rpx;
  right: -140rpx;
  width: 480rpx;
  height: 480rpx;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(14, 148, 176, 0.2) 0%, rgba(14, 148, 176, 0) 68%);
  pointer-events: none;
  z-index: 3;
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

.head-bar {
  position: relative;
  z-index: 4;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 20rpx 32rpx 0;
}

/* #ifdef MP-WEIXIN */
/* 头部行高由胶囊决定，去掉上内边距，齿轮与胶囊同高 */
.head-bar {
  padding-top: 0;
}
/* #endif */

.head-title {
  font-size: 40rpx;
  font-weight: 800;
  color: #111827;
  letter-spacing: 1rpx;
}

.gear {
  width: 64rpx;
  height: 64rpx;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.85);
  border: 1rpx solid rgba(17, 24, 39, 0.05);
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 2rpx 10rpx rgba(14, 116, 144, 0.08);
  transition: transform 0.12s ease;
}

.gear-hover {
  transform: scale(0.92);
}

.profile {
  position: relative;
  z-index: 4;
  display: flex;
  align-items: center;
  padding: 30rpx 32rpx 40rpx;
}

.avatar {
  width: 112rpx;
  height: 112rpx;
  border-radius: 50%;
  background: #ffffff;
  /* 白色内环 + 青色投影：纯白圆压在浅青头部上边缘会发虚 */
  border: 4rpx solid rgba(255, 255, 255, 0.9);
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  overflow: hidden;
  /* 用 margin 代替 flex gap：旧版安卓 WebView 不支持 gap */
  margin-right: 24rpx;
  box-shadow: 0 8rpx 22rpx rgba(14, 116, 144, 0.18);
  transition: transform 0.12s ease;
}

.avatar-hover {
  transform: scale(0.95);
}

.avatar image {
  width: 100%;
  height: 100%;
}

.pinfo {
  flex: 1;
  min-width: 0;
}

.pname-row {
  display: flex;
  align-items: center;
}

.pname {
  font-size: 38rpx;
  font-weight: 700;
  color: #111827;
  letter-spacing: 0.5rpx;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ptag {
  padding: 4rpx 14rpx;
  border-radius: 999rpx;
  font-size: 20rpx;
  font-weight: 600;
  line-height: 1.6;
  flex-shrink: 0;
  margin-left: 14rpx;
}

/* 头部本身是浅青，淡青底胶囊会沉进背景，改用半透明白底 + 微弱投影 */
.ptag-supplier {
  background: rgba(255, 255, 255, 0.9);
  color: #0e7490;
  box-shadow: 0 2rpx 8rpx rgba(14, 116, 144, 0.12);
}

.psub {
  display: block;
  margin-top: 10rpx;
  font-size: 24rpx;
  color: #7c879b;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* ========== 菜单区 ========== */
.body {
  flex: 1;
  display: flex;
  flex-direction: column;
  /* 与头部 32rpx 对齐，24rpx 会让卡片和标题的左边缘错开 */
  padding: 0 32rpx;
}

.group {
  margin-bottom: 4rpx;
}

/* 分组标题：竖条用真实元素承载，避免 background-position 硬算位置在换行时错位 */
.g-head {
  display: flex;
  align-items: center;
  padding: 26rpx 0 14rpx;
}

.g-bar {
  width: 6rpx;
  height: 24rpx;
  border-radius: 3rpx;
  background: linear-gradient(180deg, #4f76f6, #3b5bdb);
  margin-right: 12rpx;
  flex-shrink: 0;
}

.g-title {
  font-size: 26rpx;
  font-weight: 600;
  color: #5c6679;
  line-height: 1.3;
}

/* 菜单卡：24rpx 圆角 + 全站一级阴影 */
.card {
  background: #ffffff;
  border-radius: 24rpx;
  overflow: hidden;
  box-shadow: 0 4rpx 20rpx rgba(16, 24, 40, 0.05);
}

.cell {
  display: flex;
  align-items: center;
  padding: 26rpx 24rpx;
  /* #f2f4f7 在白底上对比度太低，多行菜单会糊成一块 */
  border-bottom: 1rpx solid #eef1f6;
}

.cell:last-child {
  border-bottom: none;
}

/* 小程序不支持 :active 伪类，改用 hover-class 才能三端都有按压反馈 */
.cell-hover {
  background: #f7f9fc;
}

/* 尺寸与线宽由 ScIcon 的行内 style 决定，这里只管与文字的距离 */
.cell-icon {
  flex-shrink: 0;
  margin-right: 20rpx;
}

.cell-text {
  flex: 1;
  font-size: 28rpx;
  color: #1f2937;
}

.cell-badge {
  min-width: 36rpx;
  height: 36rpx;
  padding: 0 10rpx;
  background: #e5484d;
  border-radius: 18rpx;
  color: #ffffff;
  font-size: 20rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 600;
  margin-right: 4rpx;
}

/* ========== 退出 ========== */
.logout {
  /* 与菜单组拉开距离，明确它是独立于列表之外的操作 */
  margin-top: 48rpx;
  height: 88rpx;
  background: #ffffff;
  border-radius: 24rpx;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 28rpx;
  font-weight: 600;
  color: #e04c4c;
  /* 不加阴影：低频操作，视觉层级要低于上方菜单卡 */
}

.logout-hover {
  background: #fdf3f3;
}

.version {
  /* 内容不足时把版本号压到页面底部，避免悬在半空 */
  margin-top: auto;
  padding: 40rpx 0 0;
  text-align: center;
  font-size: 22rpx;
  color: #aab3c2;
  letter-spacing: 0.5rpx;
}
</style>
