<template>
  <view class="page">
    <!-- 浅色头部：门店主题插图 + 底部渐隐 -->
    <view class="head">
      <image class="head-bg" src="/static/images/mine-store.jpg" mode="aspectFill" />
      <view class="head-tint"></view>
      <view class="head-fade"></view>
      <view class="head-glow"></view>
      <view class="status-pad" :style="statusPadStyle"></view>

      <view class="head-bar" :style="headBarRowStyle">
        <text class="head-title">我的</text>
        <view class="gear" :style="gearStyle" hover-class="gear-hover" :hover-stay-time="60" @tap="goSettings">
          <image src="/static/icon/shezhi.png" mode="aspectFit" />
        </view>
      </view>

      <view class="profile">
        <view class="avatar" hover-class="avatar-hover" :hover-stay-time="60" @tap="goSettings">
          <image src="/static/icon/store.png" mode="aspectFit" />
        </view>
        <view class="pinfo">
          <view class="pname-row">
            <text class="pname">{{ storeInfo.storeName || '门店' }}</text>
            <text class="ptag ptag-store">门店</text>
          </view>
          <text class="psub">{{ storeInfo.storeAddress || '未设置地址' }}</text>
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
            <image class="cell-icon" :src="it.icon" mode="aspectFit" />
            <text class="cell-text">{{ it.label }}</text>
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
import { getStoreInfo, storeLogout } from '../../../utils/store-api'
import { applyStatusBar, getHeaderActionsStyle, getHeaderRowStyle, getStatusPadStyle } from '../../../utils/nav.js'

// 头部顶端实际渲染色（插图 + head-tint 叠加后的结果），
// 状态栏底色必须取这个值，直接取插图原色会重新出现一条浅色拼接带
const HEAD_TOP_COLOR = '#f0dabf'
// 右上角齿轮避让小程序胶囊
const gearStyle = ref(getHeaderActionsStyle())
// 状态栏占位用真实高度，避免固定 25px 把头部基准顶偏
const statusPadStyle = ref(getStatusPadStyle())
// 头部行高与胶囊一致，齿轮与胶囊同高
const headBarRowStyle = ref(getHeaderRowStyle())

const tabBarRef = ref(null)
const storeInfo = ref({
  storeName: '',
  storeAddress: '',
  phone: ''
})

const menuGroups = computed(() => [
  {
    title: '仓储',
    items: [
      { label: '库存管理', icon: '/static/icon/ms_shelf.png', action: goInventory },
      { label: '入库', icon: '/static/icon/ms_in.png', action: goInbound },
      { label: '出库', icon: '/static/icon/ms_out.png', action: goOutbound },
      { label: '销售', icon: '/static/icon/ms_bag.png', action: goSale },
      { label: '盘点', icon: '/static/icon/ms_pandian.png', action: goStocktake },
      { label: '调拨', icon: '/static/icon/ms_truck.png', action: goTransfer }
    ]
  },
  {
    title: '其他功能',
    items: [
      { label: '异常管理', icon: '/static/icon/ms_warn.png', action: goAbnormals },
      { label: '消息通知', icon: '/static/icon/ms_bell.png', action: goMessage },
      { label: '关于我们', icon: '/static/icon/ms_about.png', action: goAbout },
      { label: '隐私政策', icon: '/static/icon/ms_privacy.png', action: goPrivacy }
    ]
  }
])

function goInventory() {
  uni.navigateTo({ url: '/pages/store/inventory/index' })
}

function goInbound() {
  uni.navigateTo({ url: '/pages/store/inbound/index' })
}

function goOutbound() {
  uni.navigateTo({ url: '/pages/store/outbound/index' })
}

function goSale() {
  uni.navigateTo({ url: '/pages/store/sale/index' })
}

function goStocktake() {
  uni.navigateTo({ url: '/pages/store/stocktake/index' })
}

function goTransfer() {
  uni.navigateTo({ url: '/pages/store/transfer/index' })
}

function goMessage() {
  uni.navigateTo({ url: '/pages/store/inquiry/message' })
}

function goAbnormals() {
  uni.navigateTo({ url: '/pages/store/mine/my-abnormals' })
}

function goSettings() {
  uni.navigateTo({ url: '/pages/store/mine/settings' })
}

function goAbout() {
  uni.navigateTo({ url: '/pages/store/mine/about' })
}

function goPrivacy() {
  uni.navigateTo({ url: '/pages/store/mine/privacy' })
}

async function fetchStoreInfo() {
  try {
    const res = await getStoreInfo()
    if (res.code === 200 && res.data) {
      storeInfo.value = {
        storeName: res.data.storeName || '',
        storeAddress: res.data.address || '',
        phone: res.data.phone || ''
      }
    }
  } catch (e) {
    console.error('获取门店信息失败', e)
  }
}

function handleLogout() {
  uni.showModal({
    title: '提示',
    content: '确定要退出登录吗？',
    success: async (res) => {
      if (res.confirm) {
        try {
          await storeLogout()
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
  fetchStoreInfo()
})

// pages.json 已开启下拉刷新，缺少该回调会一直停在「刷新中」
onPullDownRefresh(async () => {
  await fetchStoreInfo()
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
  background: linear-gradient(180deg, #f6e6d0 0%, #f9f1e8 46%, #f5f6f8 100%);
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

/* 门店身份色薄雾：插图左上半部接近白，与页面底色明度几乎相同，
   头部边界会整个消失。叠一层极轻的暖橙把头部"立"起来，又不压过线稿。
   用垂直渐变（非斜向），保证状态栏整条横向颜色一致，App 端才能用一个色值对齐 */
.head-tint {
  position: absolute;
  left: 0;
  right: 0;
  top: 0;
  height: 100%;
  background: linear-gradient(180deg, rgba(196, 122, 40, 0.16) 0%, rgba(196, 122, 40, 0.06) 32%, rgba(196, 122, 40, 0) 62%);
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
  background: radial-gradient(circle, rgba(234, 138, 46, 0.22) 0%, rgba(234, 138, 46, 0) 68%);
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
  box-shadow: 0 2rpx 10rpx rgba(120, 72, 20, 0.08);
  transition: transform 0.12s ease;
}

.gear-hover {
  transform: scale(0.92);
}

.gear image {
  width: 34rpx;
  height: 34rpx;
  opacity: 0.7;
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
  /* 白色内环 + 暖色投影：纯白圆压在浅橙头部上边缘会发虚 */
  border: 4rpx solid rgba(255, 255, 255, 0.9);
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  overflow: hidden;
  /* 用 margin 代替 flex gap：旧版安卓 WebView 不支持 gap */
  margin-right: 24rpx;
  box-shadow: 0 8rpx 22rpx rgba(180, 83, 9, 0.16);
  transition: transform 0.12s ease;
}

.avatar-hover {
  transform: scale(0.95);
}

.avatar image {
  width: 60rpx;
  height: 60rpx;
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

/* 头部本身是浅橙，淡橙底胶囊会沉进背景，改用半透明白底 + 微弱投影 */
.ptag-store {
  background: rgba(255, 255, 255, 0.9);
  color: #b45309;
  box-shadow: 0 2rpx 8rpx rgba(180, 83, 9, 0.12);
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

.cell-icon {
  width: 64rpx;
  height: 64rpx;
  flex-shrink: 0;
  margin-right: 20rpx;
}

.cell-text {
  flex: 1;
  font-size: 28rpx;
  color: #1f2937;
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
